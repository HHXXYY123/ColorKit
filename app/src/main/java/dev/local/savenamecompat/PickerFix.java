package dev.local.savenamecompat;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

/** 仅在 Entry 核验文件管理版本和保存控件后生效。没有共享输入框状态，也不保存文件名。 */
final class PickerFix {
    private final Field inner, limit, watcher;
    private final Method getMax, setMax;

    PickerFix(Class<?> picker, Class<?> counter, Class<?> listener) throws ReflectiveOperationException {
        inner = field(picker, "b", counter);
        limit = field(picker, "g", byte.class);
        watcher = field(picker, "j", listener);
        getMax = counter.getMethod("getMaxCount");
        setMax = counter.getMethod("setMaxCount", int.class);
        if (getMax.getReturnType() != int.class || setMax.getReturnType() != void.class
                || Modifier.isStatic(getMax.getModifiers()) || Modifier.isStatic(setMax.getModifiers()))
            throw new NoSuchMethodException("unexpected counter");
    }

    private static Field field(Class<?> owner, String name, Class<?> type) throws NoSuchFieldException {
        Field f = owner.getDeclaredField(name);
        if (Modifier.isStatic(f.getModifiers()) || f.getType() != type) throw new NoSuchFieldException(name);
        f.setAccessible(true);
        return f;
    }

    private static boolean known(int n) { return n == 50 || n == Byte.MAX_VALUE; }

    boolean enable(Object picker) throws ReflectiveOperationException {
        if (!known(limit.getByte(picker))) return false;
        Object view = inner.get(picker);
        if (view == null) return false;
        int n = (Integer)getMax.invoke(view);
        // COUI 的 max<=0 表示不计数；外层 g=0 反而会拒绝全部输入，不能跟着改。
        if (known(n)) setMax.invoke(view, 0);
        return (Integer)getMax.invoke(view) == 0;
    }

    boolean forward(Object picker, CharSequence text, int inserted) throws ReflectiveOperationException {
        if (inserted <= 0 || text == null) return false;
        int n = limit.getByte(picker);
        return known(n) && text.length() > n && (Integer)getMax.invoke(inner.get(picker)) == 0;
    }

    Object watcher(Object picker) throws IllegalAccessException { return watcher.get(picker); }

    // 原方法已经识别 MIME、显示独立后缀。仅当当前值精确等于被截断的前缀时补全。
    String restore(Object picker, String raw, String suffix, String current) throws ReflectiveOperationException {
        if (raw == null || current == null || !forward(picker, raw, 1)) return null;
        int n = limit.getByte(picker);
        if (current.length() != n) return null;
        String full = raw.replace("\n", "").strip();
        if (suffix != null && !suffix.isEmpty()) {
            if (!suffix.startsWith(".")) return null;
            int end = full.length() - suffix.length();
            if (end <= 0 || !full.regionMatches(true, end, suffix, 0, suffix.length()))
                end = full.lastIndexOf('.');
            if (end > 0) full = full.substring(0, end);
        }
        return full.length() > n && full.startsWith(current) ? full : null;
    }
}
