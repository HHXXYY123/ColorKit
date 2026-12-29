package com.colorkit.module;

import android.content.SharedPreferences;

/** Stable category keys shared by settings and hooks. */
public final class ShapeSettings {
    private ShapeSettings() {}
    public static final String[][] CATEGORIES = {
        {"wifi", "WLAN 卡片"}, {"mobile", "移动网络卡片"},
        {"tile", "普通小磁贴"}, {"wide", "其他大磁贴"},
        {"ring", "响铃 / 振动 / 静音卡片"},
        {"media", "媒体播放卡片"}, {"media_output", "媒体输出面板"},
        {"brightness", "亮度条"}, {"volume", "音量条"},
        {"device", "耳机及已连接设备卡片"}, {"device_space", "设备空间入口"},
        {"edit", "编辑控制中心按钮"}, {"settings", "控制中心设置按钮"},
        {"detail", "展开详情面板"}
    };
    /** Magic value: use the stock media panel radius instead of a dp number. */
    public static final int FOLLOW_MEDIA = -2;
    /** Magic value: use the stock notification card radius instead of a dp number. */
    public static final int FOLLOW_NOTIFICATION = -3;
    /** True for every sentinel that borrows a stock radius instead of a dp value. */
    public static boolean followsStock(int raw) {
        return raw == FOLLOW_MEDIA || raw == FOLLOW_NOTIFICATION;
    }
    public static int radius(SharedPreferences p, String key) {
        int value = p.getInt(key, -1);
        return Math.max(0, Math.min(80, value < 0 ? p.getInt("radius", 16) : value));
    }
    /** Raw stored value: -2 follow stock media, -1 follow unified, otherwise dp. */
    public static int stored(SharedPreferences p, String key) {
        return p.getInt(key, -1);
    }
    /** True when every category stores exactly this value. */
    public static boolean allFollow(SharedPreferences p, int value) {
        for (String[] category : CATEGORIES) {
            if (isCardCategory(category[0]) && p.getInt(category[0], -1) != value) return false;
        }
        return true;
    }
    /** Write one value to every category key. */
    public static void applyToAll(SharedPreferences.Editor editor, int value) {
        for (String[] category : CATEGORIES) {
            if (isCardCategory(category[0])) editor.putInt(category[0], value);
        }
    }
    /** Edit/settings are round icon buttons with their own size rule; bulk switches leave them alone. */
    public static boolean isCardCategory(String key) {
        return !"edit".equals(key) && !"settings".equals(key);
    }
}
