package com.colorkit.module;

import android.content.SharedPreferences;
import java.util.Map;
import java.util.Set;

/** Import an explicitly staged, app-private snapshot into a fresh namespace only.
 * No cross-app reads, root requests or exported migration component. */
final class ConfigMigration {
    private static final String PENDING = "__roundui_pending_v1";
    private ConfigMigration() {}

    static boolean applyIfEmpty(SharedPreferences staged, SharedPreferences remote) {
        if (!staged.getBoolean(PENDING, false) || !remote.getAll().isEmpty()) return false;
        Map<String, ?> snapshot = staged.getAll();
        for (Map.Entry<String, ?> entry : snapshot.entrySet()) {
            Object v = entry.getValue();
            if (!(v instanceof Boolean || v instanceof Integer || v instanceof Long
                    || v instanceof Float || v instanceof String || v instanceof Set<?>)) return false;
            if (v instanceof Set<?> set && set.stream().anyMatch(x -> !(x instanceof String))) return false;
        }
        SharedPreferences.Editor editor = remote.edit();
        for (Map.Entry<String, ?> entry : snapshot.entrySet()) {
            String key = entry.getKey();
            if (PENDING.equals(key)) continue;
            Object v = entry.getValue();
            if (v instanceof Boolean b) editor.putBoolean(key, b);
            else if (v instanceof Integer i) editor.putInt(key, i);
            else if (v instanceof Long l) editor.putLong(key, l);
            else if (v instanceof Float f) editor.putFloat(key, f);
            else if (v instanceof String s) editor.putString(key, s);
            else if (v instanceof Set<?> set) {
                Set<String> strings = new java.util.HashSet<>();
                for (Object item : set) strings.add((String) item);
                editor.putStringSet(key, strings);
            }
        }
        if (!editor.commit()) return false;
        staged.edit().clear().commit();
        return true;
    }
}
