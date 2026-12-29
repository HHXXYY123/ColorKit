package com.colorkit.module;

import android.content.SharedPreferences;
import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

public final class ShapeSettingsTest {
    public static void main(String[] args) {
        Map<String,Integer> values = new HashMap<>();
        SharedPreferences prefs = (SharedPreferences) Proxy.newProxyInstance(
            ShapeSettingsTest.class.getClassLoader(), new Class<?>[]{SharedPreferences.class},
            (proxy, method, params) -> {
                if (method.getName().equals("getInt")) return values.getOrDefault((String)params[0], (Integer)params[1]);
                throw new UnsupportedOperationException(method.getName());
            });
        check(ShapeSettings.radius(prefs,"wifi") == 16,"unset defaults to 16dp");
        values.put("radius",24); values.put("tile",7);
        check(ShapeSettings.radius(prefs,"wifi") == 24,"WiFi inheritance must not use small-tile override");
        check(ShapeSettings.radius(prefs,"tile") == 7,"small tile override");
        values.put("wifi",0); values.put("mobile",41);
        check(ShapeSettings.radius(prefs,"wifi") == 0,"zero preserved");
        check(ShapeSettings.radius(prefs,"mobile") == 41,"mobile independent");
        values.put("wifi",-1);
        check(ShapeSettings.radius(prefs,"wifi") == 24,"-1 inherits unified");
        values.put("wifi",1000);
        check(ShapeSettings.radius(prefs,"wifi") == 80,"upper clamp");
        values.put("wifi",-10); values.put("radius",-3);
        check(ShapeSettings.radius(prefs,"wifi") == 0,"lower clamp");
        values.put("brightness",4); values.put("volume",27);
        check(ShapeSettings.radius(prefs,"brightness") == 4 && ShapeSettings.radius(prefs,"volume") == 27,"independent sliders");
        Set<String> keys = new HashSet<>();
        for (String[] category : ShapeSettings.CATEGORIES) check(keys.add(category[0]),"duplicate category");
        check(keys.size()==14,"14 distinct categories");
        check(ShapeSettings.FOLLOW_MEDIA == -2, "follow-media sentinel must not collide with inherit (-1) or dp values");
        check(ShapeSettings.FOLLOW_NOTIFICATION == -3, "follow-notification sentinel must not collide with inherit or follow-media");
        check(ShapeSettings.followsStock(ShapeSettings.FOLLOW_MEDIA) && ShapeSettings.followsStock(ShapeSettings.FOLLOW_NOTIFICATION),
            "both stock sentinels count as follow modes");
        check(!ShapeSettings.followsStock(-1) && !ShapeSettings.followsStock(0) && !ShapeSettings.followsStock(16),
            "inherit and dp values are not follow modes");
        values.put("wifi", ShapeSettings.FOLLOW_MEDIA); values.put("radius", 16);
        check(ShapeSettings.stored(prefs,"wifi") == ShapeSettings.FOLLOW_MEDIA, "raw sentinel kept for the hook");
        check(ShapeSettings.radius(prefs,"wifi") == 16, "sentinel must never resolve to a negative dp");
        values.put("wifi", ShapeSettings.FOLLOW_NOTIFICATION);
        check(ShapeSettings.stored(prefs,"wifi") == ShapeSettings.FOLLOW_NOTIFICATION, "raw notification sentinel kept");
        check(ShapeSettings.radius(prefs,"wifi") == 16, "notification sentinel must never resolve to a negative dp");
        values.clear();
        check(!ShapeSettings.allFollow(prefs, ShapeSettings.FOLLOW_MEDIA), "fresh settings must not claim follow-media");
        check(!ShapeSettings.allFollow(prefs, ShapeSettings.FOLLOW_NOTIFICATION), "fresh settings must not claim follow-notification");
        for (String[] category : ShapeSettings.CATEGORIES) values.put(category[0], ShapeSettings.FOLLOW_MEDIA);
        check(ShapeSettings.allFollow(prefs, ShapeSettings.FOLLOW_MEDIA), "all categories follow media after apply");
        values.put("wifi", -1);
        check(!ShapeSettings.allFollow(prefs, ShapeSettings.FOLLOW_MEDIA), "one leftover breaks the all-follow state");
        for (String[] category : ShapeSettings.CATEGORIES) values.put(category[0], ShapeSettings.FOLLOW_NOTIFICATION);
        check(ShapeSettings.allFollow(prefs, ShapeSettings.FOLLOW_NOTIFICATION), "all categories follow notifications after apply");
        System.out.println("PASS: defaults, inheritance, zero, bounds, independent categories and sliders; 14 unique keys; follow-media + follow-notification sentinels and all-follow states");
    }
    static void check(boolean condition,String message) { if(!condition) throw new AssertionError(message); }
}
