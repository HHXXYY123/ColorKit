package com.colorkit.module;

import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Bundle;
import androidx.activity.ComponentActivity;
import io.github.libxposed.service.XposedService;
import io.github.libxposed.service.XposedServiceHelper;
import java.util.*;
import static com.colorkit.module.Features.*;

/** 主题切换只在 Compose 内重组，不重新订阅服务或写入远程设置。 */
public final class HomeActivity extends ComponentActivity implements XposedServiceHelper.OnServiceListener {
    private XposedService service;
    private SharedPreferences prefs;
    private boolean uncertain;
    private final Dashboard dashboard = new Dashboard();
    private static final List<String> hosts = List.of(SYSTEM, PANEL, LAUNCHER, SHELF, FILES, IME);
    private static final List<String> labels = List.of("系统界面", "智能侧边栏", "系统桌面", "速览", "文件管理", "搜狗输入法");

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        uncertain = state != null && state.getBoolean("uncertain");
        dashboard.attach(this);
        ServiceHub.subscribe(this);
        getWindow().getDecorView().postDelayed(() -> {
            if (!isDestroyed() && service == null) offline();
        },3500);
    }
    @Override protected void onSaveInstanceState(Bundle state) {
        state.putBoolean("uncertain", uncertain);
        super.onSaveInstanceState(state);
    }
    @Override protected void onResume() { super.onResume(); refresh(); }
    @Override protected void onDestroy() { ServiceHub.remove(this); super.onDestroy(); }
    @Override public void onServiceBind(XposedService s) { service = s; refresh(); }
    @Override public void onServiceDied(XposedService s) { if (service == s) { service = null; offline(); } }
    void openSystem() { startActivity(new Intent(this,SettingsActivity.class)); }
    void openSync() { startActivity(new Intent(this,local.kwikpaste.sogou.MainActivity.class)); }

    private boolean checkHost(String pkg, String supported, String tip) {
        String version = "未读取到版本";
        boolean ok = false;
        try {
            var info = getPackageManager().getPackageInfo(pkg, android.content.pm.PackageManager.PackageInfoFlags.of(0));
            version = "当前版本 " + info.versionName;
            ok = compatible(pkg,Build.VERSION.SDK_INT,Build.MODEL,info.getLongVersionCode());
        } catch (android.content.pm.PackageManager.NameNotFoundException | SecurityException ignored) { }
        dashboard.host(pkg,ok,ok ? version + " · " + tip : version + "，暂不可用。仅适配 Android 17 的" + supported + "。");
        return ok;
    }
    private void offline() {
        prefs = null;
        dashboard.clear(uncertain ? "保存未确认" : "LSPosed 未连接",
            getString(uncertain ? R.string.module_reopen : R.string.module_offline,getString(R.string.app_name)));
    }
    private void refresh() {
        boolean desktopOk = checkHost(LAUNCHER,"PLK110 桌面 17.6.3","重启桌面后生效。");
        boolean filesOk = checkHost(FILES,"文件管理 17.14.2 或 17.17.0","重启文件管理后生效，仍受文件系统长度限制。");
        if (uncertain) { offline(); return; }
        if (service == null) return;
        try {
            prefs = service.getRemotePreferences(GROUP);
            var values = prefs.getAll();
            var scope = service.getScope();
            List<String> missing = new ArrayList<>();
            for (int i=0;i<hosts.size();i++) if (!scope.contains(hosts.get(i))) missing.add(labels.get(i));
            dashboard.update("LSPosed 已连接  ·  作用域 " + (hosts.size()-missing.size()) + "/" + hosts.size(),
                missing.isEmpty() ? "已勾选全部作用域，实际生效需重启对应应用。" : "按需勾选：" + String.join("、",missing),
                desktopOk && scope.contains(LAUNCHER),filesOk && scope.contains(FILES),
                enabled(values,PAGES),enabled(values,MOTION),enabled(values,LONG_NAME));
        } catch (RuntimeException e) { offline(); }
    }
    void save(String key, boolean value) {
        if (uncertain || prefs == null || service == null || !dashboard.canChange(key)) return;
        try {
            if (prefs.edit().putBoolean(key,value).commit() && prefs.getBoolean(key,!value) == value) {
                refresh();
                android.widget.Toast.makeText(this,LONG_NAME.equals(key) ? "重启文件管理后生效" : "重启系统桌面后生效",android.widget.Toast.LENGTH_SHORT).show();
                return;
            }
        } catch (RuntimeException ignored) { }
        uncertain = true; offline();
    }
}
