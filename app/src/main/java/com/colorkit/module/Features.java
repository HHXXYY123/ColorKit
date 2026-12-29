package com.colorkit.module;

/** 新功能默认关闭；radius 及 sync-runtime-v1 不参与本组的重置。 */
public final class Features {
    private Features() {}
    public static final String GROUP = "compat-v1";
    public static final String PAGES = "folder_pages", MOTION = "folder_motion", LONG_NAME = "long_name";
    public static final String LAUNCHER = "com.android.launcher", FILES = "com.coloros.filemanager",
            IME = "com.sohu.inputmethod.sogou", SYSTEM = "com.android.systemui",
            SHELF = "com.coloros.assistantscreen", PANEL = "com.coloros.smartsidebar";
    public static final long DESKTOP_VERSION = 170060003L, FILE_17_14_2 = 17014002L, FILE_17_17_0 = 17017000L;
    public static boolean compatible(String host, int api, String model, long version) {
        if (api != 37) return false;
        return FILES.equals(host) ? (version == FILE_17_14_2 || version == FILE_17_17_0) :
                LAUNCHER.equals(host) && "PLK110".equals(model) && version == DESKTOP_VERSION;
    }
    public static boolean main(String host, String process) { return host != null && host.equals(process); }
    public static boolean enabled(java.util.Map<String, ?> values, String key) {
        return Boolean.TRUE.equals(values.get(key));
    }
}
