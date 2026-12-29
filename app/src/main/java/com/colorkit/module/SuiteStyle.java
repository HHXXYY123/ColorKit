package com.colorkit.module;

import android.content.Context;

/** 只保存界面风格。色彩由实际组件库生成。 */
public final class SuiteStyle {
    private SuiteStyle() {}

    public enum Mode {
        COUI("COUI"), OS4("澎湃 OS 4"), MIUIX("Miuix"), MD3E("MD3E");
        public final String label;
        Mode(String label) { this.label = label; }
    }
    public static final String STORE = "colorkit_appearance";
    public static Mode read(Context context) {
        Object id = context.getSharedPreferences(STORE,Context.MODE_PRIVATE).getAll().get("mode");
        for (Mode mode : Mode.values()) if (mode.name().equals(id)) return mode;
        return Mode.COUI;
    }
    public static void select(Context context, Mode mode) {
        context.getSharedPreferences(STORE,Context.MODE_PRIVATE).edit().putString("mode",mode.name()).apply();
    }
}
