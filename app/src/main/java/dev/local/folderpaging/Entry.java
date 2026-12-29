package dev.local.folderpaging;

import android.app.Application;
import android.content.Context;
import android.os.Build;
import android.os.UserHandle;
import android.util.Log;
import android.view.MotionEvent;
import android.view.View;
import io.github.libxposed.api.XposedModule;
import io.github.libxposed.api.XposedInterface.ExceptionMode;
import io.github.libxposed.api.XposedModuleInterface.PackageReadyParam;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.concurrent.atomic.AtomicBoolean;

public final class Entry {
    private final XposedModule module;
    private final boolean pages, motion;
    public Entry(XposedModule module, boolean pages, boolean motion) {
        this.module = module; this.pages = pages; this.motion = motion;
    }
    private static final String TARGET = "com.android.launcher";
    private final AtomicBoolean installed = new AtomicBoolean();

    private void info(String text) { module.log(Log.INFO, "FolderPaging", text); }
    public void installFor(PackageReadyParam p) {
        if (Build.VERSION.SDK_INT != 37 || !"PLK110".equals(Build.MODEL) || !TARGET.equals(p.getPackageName())) return;
        try {
            ClassLoader cl = p.getClassLoader();
            module.hook(Application.class.getDeclaredMethod("attach", Context.class))
                .setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
                    Object result = chain.proceed();
                    try {
                        Context context = (Context) chain.getArg(0);
                        if (TARGET.equals(context.getPackageName()) && installed.compareAndSet(false,true)) {
                            long v = context.getPackageManager().getPackageInfo(TARGET, 0).getLongVersionCode();
                            if (v == com.colorkit.module.Features.DESKTOP_VERSION) install(cl);
                            else info("skipped version=" + v);
                        }
                    } catch (Exception | LinkageError e) { info("skipped " + e); }
                    return result;
                });
        } catch (Exception | LinkageError e) { info("attach unavailable " + e); }
    }
    private void install(ClassLoader cl) throws ReflectiveOperationException {
        Class<?> item = cl.loadClass(Paging.DATA + "ItemInfo");
        Class<?> folder = cl.loadClass(Paging.DATA + "FolderInfo");
        Field sx = field(item,"spanX"), sy = field(item,"spanY");
        if (pages) {
            try { installPages(cl, item, folder, cl.loadClass(Paging.ICON), sx, sy); }
            catch (ReflectiveOperationException | RuntimeException | LinkageError e) { info("paging unavailable " + e); }
        }
        if (!motion) return;
        try { installMotion(cl,sx,sy); }
        catch (Exception | LinkageError e) { info("motion unavailable " + e); }
        try { installReturnTarget(cl, sx, sy); }
        catch (Exception | LinkageError e) { info("return target unavailable " + e); }
    }

    private void installPages(ClassLoader cl, Class<?> item, Class<?> folder, Class<?> icon,
            Field sx, Field sy) throws ReflectiveOperationException {
        Method grid = item.getDeclaredMethod("hasGrid2x2");
        if (grid.getReturnType() != boolean.class || folder.getSuperclass()!=item ||
            sx.getType()!=int.class || sy.getType()!=int.class) return;
        Method[] paths = {
            cl.loadClass(Paging.TOUCH).getDeclaredMethod("onTouchEvent",MotionEvent.class),
            icon.getDeclaredMethod("onScrollPageStart"), icon.getDeclaredMethod("updateIndicator"),
            icon.getDeclaredMethod("o",icon), icon.getDeclaredMethod("exposureForWorkspace",boolean.class),
            icon.getDeclaredMethod("snapDesPageForDrag"), cl.loadClass(Paging.HOME).getDeclaredMethod(
                "getFirstMatchForAppClose",int.class,UserHandle.class,String.class)
        };
        // 仅在目标方法保留直接调用；不篡改 FolderInfo、页数、触摸事件或桌面数据库。
        for (Method path:paths) if (!module.deoptimize(path)) info("deopt unavailable " + path.getName());
        module.hook(grid).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
            Object stock = chain.proceed();
            Object model = chain.getThisObject();
            if (!Boolean.FALSE.equals(stock) || !folder.isInstance(model)) return stock;
            int x = sx.getInt(model), y = sy.getInt(model);
            if (!Paging.extended(x,y)) return stock;
            return Paging.accept(false,x,y,Thread.currentThread().getStackTrace());
        });
        info("paging installed 170060003");
    }

    private void installReturnTarget(ClassLoader cl, Field sx, Field sy) throws ReflectiveOperationException {
        String prefix = "com.android.launcher3.";
        Class<?> panelType = cl.loadClass(Paging.FOLDER+"OplusFolder");
        Class<?> bubble = cl.loadClass(prefix+"OplusBubbleTextView");
        Class<?> layer = cl.loadClass(prefix+"OplusDragLayer");
        Class<?> base = cl.loadClass(Paging.FOLDER+"Folder");
        Field open = field(cl.loadClass(prefix+"AbstractFloatingView"),"mIsOpen");
        Field model = field(base,"mInfo"), content = field(base,"mContent");
        Method bounds = cl.loadClass(prefix+"views.FloatingIconView").getDeclaredMethod(
                "getLocationBoundsForView", cl.loadClass(prefix+"Launcher"), View.class,
                boolean.class, android.graphics.RectF.class, android.graphics.Rect.class);
        module.hook(bounds).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
            Object result = chain.proceed();
            if (!Boolean.FALSE.equals(chain.getArg(2)) || !bubble.isInstance(chain.getArg(1)) ||
                    !(chain.getArg(3) instanceof android.graphics.RectF target) || target.isEmpty() ||
                    !(chain.getArg(4) instanceof android.graphics.Rect local) || local.isEmpty()) return result;
            View icon = (View)chain.getArg(1);
            if (!icon.isAttachedToWindow()) return result;
            // 与 Utilities 的忽略矩阵路径对照，还原局部图标到 DragLayer 的布局坐标。
            // 只修正已展开文件夹的内容图标，不修改 View、拖动坐标或桌面预览。
            View node = icon, panel = null, page = null;
            int top = local.top;
            while (!layer.isInstance(node)) {
                if (node.getClass()==panelType) panel=node;
                if (node.getClass().getName().equals(Paging.FOLDER+"OplusFolderPagedView")) page=node;
                top += node.getTop();
                if (!(node.getParent() instanceof View parent)) return result;
                node = parent;
                if (!layer.isInstance(node)) top -= node.getScrollY();
            }
            if (panel==null || page==null || content.get(panel)!=page || page.getTranslationY()!=0f) return result;
            Object f = model.get(panel);
            if (f==null || !Motion.applies(sx.getInt(f),sy.getInt(f))) return result;
            float shift = Motion.returnOffset(false,open.getBoolean(panel),panel.getTranslationY(),
                    panel.getHeight(),top,target.top);
            if (shift!=0f) target.offset(0f,shift);
            return result;
        });
        info("return target installed 1.0.2");
    }
    private static Field field(Class<?> type,String name) throws NoSuchFieldException {
        Field f=type.getDeclaredField(name); f.setAccessible(true); return f;
    }
    private void installMotion(ClassLoader cl, Field sx, Field sy) throws ReflectiveOperationException {
        Class<?> manager = cl.loadClass(Paging.FOLDER+"OplusFolderAnimationManager");
        Class<?> base = cl.loadClass(Paging.FOLDER+"Folder");
        Field root=field(manager,"mColorFolder"), content=field(base,"mContent"), model=field(base,"mInfo");
        Method opening=manager.getDeclaredMethod("isOpening");
        module.hook(manager.getDeclaredMethod("getAnimator")).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
            Object result=chain.proceed();
            try {
                Object animator=chain.getThisObject();
                View panel=(View)root.get(animator);
                Object f=model.get(panel);
                if (result instanceof android.animation.Animator animation &&
                    result.getClass().getName().equals(Paging.FOLDER+"RtSpringAnimatorSet") &&
                    panel.getClass().getName().equals(Paging.FOLDER+"OplusFolder") &&
                    f!=null && Motion.applies(sx.getInt(f),sy.getInt(f)) && panel.isAttachedToWindow()) {
                    animation.addListener(new PreviewShift(panel,(View)content.get(panel),
                        Boolean.TRUE.equals(opening.invoke(animator))));
                }
            } catch (Exception | LinkageError e) { info("motion skipped " + e); }
            return result;
        });
        info("motion installed 1.0.2");
    }
}
