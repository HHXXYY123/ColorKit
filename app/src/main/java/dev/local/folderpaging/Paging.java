package dev.local.folderpaging;

final class Paging {
    static final String DATA = "com.android.launcher3.model.data.";
    static final String FOLDER = "com.android.launcher3.folder.";
    static final String ICON = FOLDER + "FlexibleFolderIcon";
    static final String TOUCH = FOLDER + "big.BigFolderTouchController";
    static final String HOME = "com.android.launcher.Launcher";
    static boolean extended(int x, int y) {
        return x >= 2 && y >= 2 && (x > 2 || y > 2);
    }
    // 只放行直接调用分页判断的宿主方法。嵌套的布局、样式、尺寸转换仍看真实尺寸。
    static boolean accept(boolean stock, int x, int y, StackTraceElement[] frames) {
        if (stock || !extended(x,y)) return stock;
        for (StackTraceElement frame : frames) {
            String c = frame.getClassName(), method = frame.getMethodName();
            if (c.equals(DATA + "ItemInfo") && method.equals("hasGrid2x2")) continue;
            if (!c.startsWith("com.android.launcher3.") && !c.startsWith("com.android.launcher.")) continue;
            if (c.equals(TOUCH)) return method.equals("onTouchEvent");
            if (c.equals(HOME)) return method.equals("getFirstMatchForAppClose");
            if (!c.equals(ICON)) return false;
            return switch (method) {
                case "o", "onScrollPageStart", "updateIndicator", "exposureForWorkspace", "snapDesPageForDrag" -> true;
                default -> false;
            };
        }
        return false;
    }
}
