package com.colorkit.module;

import android.content.SharedPreferences;
import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

public final class ConfigMigrationTest {
    static final String PENDING = "__roundui_pending_v1";
    static final class Memory {
        final Map<String,Object> values = new HashMap<>();
        boolean commits = true;
        SharedPreferences prefs() {
            return (SharedPreferences) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[]{SharedPreferences.class}, (p,m,a) -> switch (m.getName()) {
                    case "getAll" -> new HashMap<>(values);
                    case "getBoolean" -> values.getOrDefault(a[0], a[1]);
                    case "edit" -> editor();
                    default -> throw new UnsupportedOperationException(m.getName());
                });
        }
        SharedPreferences.Editor editor() {
            Map<String,Object> next = new HashMap<>(values);
            return (SharedPreferences.Editor) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[]{SharedPreferences.Editor.class}, (p,m,a) -> {
                    if (m.getName().equals("clear")) { next.clear(); return p; }
                    if (m.getName().startsWith("put")) { next.put((String)a[0], a[1]); return p; }
                    if (m.getName().equals("commit")) {
                        if (commits) { values.clear(); values.putAll(next); }
                        return commits;
                    }
                    throw new UnsupportedOperationException(m.getName());
                });
        }
    }
    static void check(boolean v,String why) { if (!v) throw new AssertionError(why); }
    public static void main(String[] args) {
        Memory source = new Memory(), remote = new Memory();
        source.values.put(PENDING,true);
        source.values.put("enabled",true); source.values.put("curve",1);
        source.values.put("wifi",-3); source.values.put("edit",77);
        source.values.put("name","test"); source.values.put("long",12L);
        source.values.put("ratio",1.25f); source.values.put("set",Set.of("a","b"));
        Map<String,Object> expected = new HashMap<>(source.values); expected.remove(PENDING);
        check(ConfigMigration.applyIfEmpty(source.prefs(),remote.prefs()),"staged settings imported");
        check(remote.values.equals(expected),"types, sentinels and all settings preserved");
        check(source.values.isEmpty(),"staging consumed after commit");
        check(!ConfigMigration.applyIfEmpty(source.prefs(),remote.prefs()),"not repeated");
        source.values.put(PENDING,true); source.values.put("wifi",12);
        check(!ConfigMigration.applyIfEmpty(source.prefs(),remote.prefs()),"never overwrite an existing namespace");
        check(remote.values.equals(expected),"existing user configuration unchanged");
        remote.values.clear(); remote.commits=false;
        check(!ConfigMigration.applyIfEmpty(source.prefs(),remote.prefs()),"commit failure reported");
        check(Boolean.TRUE.equals(source.values.get(PENDING)),"failed import retains staging for retry");
        remote.commits=true; source.values.put("bad",Set.of(1));
        check(!ConfigMigration.applyIfEmpty(source.prefs(),remote.prefs()),"invalid data rejected before writing");
        check(remote.values.isEmpty(),"malformed snapshot does not partially import");
        source.values.clear(); source.values.put("wifi",22);
        check(!ConfigMigration.applyIfEmpty(source.prefs(),remote.prefs()),"unmarked local data is not imported");
        System.out.println("PASS: staged import, all types, sentinels, consume once, no overwrite, commit failure, malformed data and no implicit migration");
    }
}
