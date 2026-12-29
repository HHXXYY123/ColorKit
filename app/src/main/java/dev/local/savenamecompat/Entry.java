package dev.local.savenamecompat;

import android.content.Context;
import com.colorkit.module.Features;
import java.lang.reflect.Modifier;
import android.os.Build;
import android.text.TextWatcher;
import android.util.AttributeSet;
import android.util.Log;
import android.view.View;
import android.widget.EditText;
import io.github.libxposed.api.XposedModule;
import io.github.libxposed.api.XposedInterface.ExceptionMode;
import io.github.libxposed.api.XposedModuleInterface.PackageReadyParam;
import java.lang.reflect.Method;
import java.util.concurrent.atomic.AtomicBoolean;

public final class Entry {
    private final XposedModule module;
    public Entry(XposedModule module) { this.module = module; }
    private static final String TARGET = Features.FILES;
    private final AtomicBoolean installed = new AtomicBoolean();
    private final AtomicBoolean reported = new AtomicBoolean();
    private final AtomicBoolean warned = new AtomicBoolean();
    private void info(String msg) { module.log(Log.INFO, "SaveNameCompat", msg); }
    private void warn(Throwable e) {
        if (warned.compareAndSet(false, true)) module.log(Log.WARN, "SaveNameCompat", e.getClass().getName());
    }
    // 不信任设置端缓存：宿主更新后即使开关仍为开，也必须按实际版本和输入框重新核对。
    private boolean supported(Object instance, Method edit) throws ReflectiveOperationException {
        if (!(instance instanceof View view)) return false;
        Context c = view.getContext();
        if (!TARGET.equals(c.getPackageName())) return false;
        long version;
        try {
            version = c.getPackageManager().getPackageInfo(TARGET,0).getLongVersionCode();
        } catch (android.content.pm.PackageManager.NameNotFoundException e) {warn(e);return false;}
        if (!Features.compatible(TARGET,Build.VERSION.SDK_INT,Build.MODEL,version)) return false;
        if (version == Features.FILE_17_17_0) {
            if (!(edit.invoke(instance) instanceof EditText input) || input.getId()==View.NO_ID) return false;
            if (!"file_name".equals(input.getResources().getResourceEntryName(input.getId()))) return false;
        }
        return true;
    }
    public void installFor(PackageReadyParam p) {
        if (Build.VERSION.SDK_INT != 37 || !TARGET.equals(p.getPackageName()) || !installed.compareAndSet(false,true)) return;
        try {
            ClassLoader loader=p.getClassLoader();
            Class<?> picker=loader.loadClass("com.filemanager.common.view.picker.PickerInputView");
            Class<?> inner=loader.loadClass("com.coui.appcompat.edittext.COUIInputView");
            PickerFix fix=new PickerFix(picker,inner,TextWatcher.class);
            Method changed=picker.getDeclaredMethod("onTextChanged",CharSequence.class,int.class,int.class,int.class);
            Method fill=picker.getDeclaredMethod("a",String.class,String.class);
            Method edit=picker.getDeclaredMethod("getEditText");
            Method suffix=picker.getDeclaredMethod("getFileSuffix");
            var ctor=picker.getDeclaredConstructor(Context.class,AttributeSet.class,int.class);
            if (!View.class.isAssignableFrom(picker) || !TextWatcher.class.isAssignableFrom(picker)
                    || Modifier.isStatic(changed.getModifiers()) || Modifier.isStatic(fill.getModifiers())
                    || Modifier.isStatic(edit.getModifiers()) || Modifier.isStatic(suffix.getModifiers())
                    || !EditText.class.isAssignableFrom(edit.getReturnType()) || suffix.getReturnType()!=String.class
                    || fill.getReturnType()!=void.class || changed.getReturnType()!=void.class)
                throw new NoSuchMethodException("incompatible picker");
            // 构造完成时才启用；不接管其他 COUI 控件，不修改全局字符串工具。
            java.util.Set<Object> ready=java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>());
            module.hook(changed).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
                Object view=chain.getThisObject();
                CharSequence text=(CharSequence)chain.getArg(0);
                int count=(Integer)chain.getArg(3);
                TextWatcher listener=null;
                boolean forward=false;
                try {
                    if (ready.contains(view) && fix.forward(view,text,count)) {
                        listener=(TextWatcher)fix.watcher(view);
                        forward=listener!=view;
                    }
                } catch (ReflectiveOperationException | RuntimeException e) {warn(e);}
                if (!forward) return chain.proceed();
                if (listener!=null) listener.onTextChanged(text,(Integer)chain.getArg(1),(Integer)chain.getArg(2),count);
                return null;
            });
            module.hook(fill).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
                Object view=chain.getThisObject();
                Object result=chain.proceed();
                if (ready.contains(view)) {
                    try {
                        EditText field=(EditText)edit.invoke(view);
                        String originalSuffix=(String)suffix.invoke(view);
                        String full=fix.restore(view,(String)chain.getArg(0),originalSuffix,field.getText().toString());
                        if (full!=null) {
                            field.setText(full);
                            field.setSelection(field.length());
                            info("prefill intact="+full.contentEquals(field.getText())+" suffix intact="+java.util.Objects.equals(originalSuffix,suffix.invoke(view)));
                        }
                    } catch (ReflectiveOperationException | RuntimeException e) {warn(e);}
                }
                return result;
            });
            module.hook(ctor).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
                Object result=chain.proceed();
                Object view=chain.getThisObject();
                try {
                    if (supported(view,edit) && fix.enable(view)) {
                        ready.add(view);
                        if (reported.compareAndSet(false,true)) info("picker enabled; counter disabled");
                    }
                } catch (ReflectiveOperationException | RuntimeException e) {warn(e);}
                return result;
            });
            info("hooks installed");
        } catch (NoSuchFieldException | NoSuchMethodException e) {
            // 只记录声明缺失，不记录文件名、输入内容或路径。
            module.log(Log.WARN,"SaveNameCompat","picker contract mismatch: "+e.getMessage());
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {warn(e);}
    }
}
