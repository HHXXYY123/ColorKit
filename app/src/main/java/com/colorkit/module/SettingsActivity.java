package com.colorkit.module;

import androidx.activity.ComponentActivity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.Toast;
import java.util.List;
import java.util.Map;
import io.github.libxposed.service.XposedService;
import io.github.libxposed.service.XposedServiceHelper;

public final class SettingsActivity extends ComponentActivity {
    private XposedService service;
    private SharedPreferences prefs;
    /** 上次连上时同步下来的配置副本：冷启动先按它渲染一页只读，binder 到了再换成实时值。 */
    private SharedPreferences mirror;
    private static final String MIRROR_STORE = "mirror";
    private static final String BACKUP_PREFIX = "follow_backup_";
    private final SystemPage page = new SystemPage();
    private String status = "正在连接 LSPosed…";
    private boolean retry;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean connected;
    private final Runnable timeout = () -> { if (!connected && !isDestroyed()) showRetry(); };
    private void startBinding() {
        handler.postDelayed(timeout, 3500);
        ServiceHub.subscribe(listener);
    }

    private void showRetry() {
        retry = true;
        status = "未连接 LSPosed · 点这里重新连接";
        publish();
    }

    /** 仅用户主动点重连时换进程；不申请闹钟权限，也不先关闭当前页面。 */
    void restartSelf() {
        if (connected || !retry) return;
        if (restarting) return;
        restarting = true;
        toast("正在重启以重新连接");
        new Thread(() -> {
            try {
                java.lang.Process root = new ProcessBuilder("su", "-c",
                    "am force-stop com.colorkit.module; sleep 0.4; "
                        + "am start -n com.colorkit.module/.HomeActivity").start();
                if (root.waitFor(8, java.util.concurrent.TimeUnit.SECONDS) && root.exitValue() == 0) return;
                root.destroy();
                android.util.Log.w("RadiusSettings", "Manual reconnect command failed");
            } catch (Exception error) {
                android.util.Log.w("RadiusSettings", "Manual reconnect failed", error);
            }
            runOnUiThread(() -> {
                restarting = false;
                toast("重连失败，请关闭后重新打开模块");
            });
        }, "radius-reconnect").start();
    }

    private boolean restarting;

    private final XposedServiceHelper.OnServiceListener listener = new XposedServiceHelper.OnServiceListener() {
        @Override public void onServiceBind(XposedService value) {
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                service = value;
                android.util.Log.d("RadiusSettings", "Settings bound instance=" + System.identityHashCode(this));
                SharedPreferences remote = value.getRemotePreferences("radius");
                // 仅导入管理员显式放入本应用私有目录的迁移快照，不读取旧应用、不申请 Root。
                if (ConfigMigration.applyIfEmpty(getSharedPreferences("brand_migration", Context.MODE_PRIVATE), remote)) {
                    android.util.Log.i("RadiusSettings", "ColorKit legacy configuration imported");
                }
                mirrorInto(remote);
                prefs = remote;
                connected = true;
                handler.removeCallbacks(timeout);
                boolean scoped = value.getScope().contains("com.android.systemui");
                status = value.getFrameworkName() + " " + value.getFrameworkVersion()
                    + " · API " + value.getApiVersion()
                    + (scoped ? " · 作用域已勾选" : " · 请在 LSPosed 勾选系统界面");
                retry=false;
                publish();
            });
        }
        @Override public void onServiceDied(XposedService value) {
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                if (service != value) return;
                service = null;
                prefs = mirror;
                connected = false;
                handler.removeCallbacks(timeout);
                status="LSPosed 连接已断开 · 点此重连";
                retry=true;
                publish();
            });
        }
    };


    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        mirror = getSharedPreferences(MIRROR_STORE, Context.MODE_PRIVATE);
        prefs = mirror;
        publish();
        page.attach(this);
        startBinding();
    }
    @Override protected void onResume() {
        super.onResume();
        if (connected) publish();
    }
    private void publish() {
        boolean granted = service != null && service.getScope().containsAll(
            List.of("com.android.launcher", "com.coloros.assistantscreen"));
        page.update(prefs, connected, granted, retry, status);
    }

    /** 把远端配置整份抄到本地，供下次冷启动先渲染一页只读。 */
    private void mirrorInto(SharedPreferences remote) {
        if (mirror == null || remote == null) return;
        SharedPreferences.Editor editor = mirror.edit();
        editor.clear();
        for (Map.Entry<String, ?> entry : remote.getAll().entrySet()) {
            String key = entry.getKey();
            Object value = entry.getValue();
            if (value instanceof Boolean b) editor.putBoolean(key, b);
            else if (value instanceof Integer i) editor.putInt(key, i);
            else if (value instanceof Long l) editor.putLong(key, l);
            else if (value instanceof Float f) editor.putFloat(key, f);
            else if (value instanceof String s) editor.putString(key, s);
        }
        editor.commit();
    }

    @Override protected void onDestroy() {
        ServiceHub.remove(listener);
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    void requestDesktop() {
        if (!connected || service == null) return;
        toast("请在通知栏的 LSPosed 作用域请求中选择允许");
        service.requestScope(List.of("com.android.launcher", "com.coloros.assistantscreen"),
            new XposedService.OnScopeEventListener() {
                @Override public void onScopeRequestApproved(List<String> packages) {
                    handler.post(() -> {
                        if (isFinishing() || isDestroyed()) return;
                        publish();
                        toast("作用域已授权，首次使用请重新启动桌面和速览");
                    });
                }
                @Override public void onScopeRequestFailed(String message) {
                    handler.post(() -> toast("未完成作用域授权，请在 LSPosed 中勾选桌面和速览"));
                }
            });
    }
    private boolean writable() {
        return connected && prefs!=null && prefs!=mirror && service!=null && !isDestroyed() && !isFinishing();
    }
    void toggle(String key) {
        if (!writable()) return;
        if (DesktopGestureHook.KEY_ENABLED.equals(key) && !prefs.getBoolean(SidebarGestureHook.KEY_ENABLED,false)) return;
        prefs.edit().putBoolean(key,!prefs.getBoolean(key,false)).commit();
        publish();
    }
    void number(String key,int value) {
        if (!writable()) return;
        if (SidebarGestureHook.KEY_DWELL.equals(key) && !prefs.getBoolean(SidebarGestureHook.KEY_ENABLED,false)) return;
        prefs.edit().putInt(key,value).commit();
        publish();
    }
    void follow(int sentinel) {
        if (!writable()) return;
        boolean next = !ShapeSettings.allFollow(prefs, sentinel);
        SharedPreferences.Editor editor = prefs.edit();
        if (next) {
            // 先记下每一项原来的值，关掉时原样还回去，而不是写「跟随统一」——
            // 统一值可能是 0，那样关一次开关就等于把所有卡片变直角。
            StringBuilder backup = new StringBuilder();
            for (String[] category : ShapeSettings.CATEGORIES) {
                if (!ShapeSettings.isCardCategory(category[0])) continue;
                backup.append(category[0]).append('=').append(prefs.getInt(category[0], -1)).append(',');
            }
            editor.putString(BACKUP_PREFIX + sentinel, backup.toString());
            ShapeSettings.applyToAll(editor, sentinel);
        } else {
            String backup = prefs.getString(BACKUP_PREFIX + sentinel, "");
            if (backup.isEmpty()) {
                ShapeSettings.applyToAll(editor, -1);
            } else {
                for (String pair : backup.split(",")) {
                    int eq = pair.indexOf('=');
                    if (eq <= 0) continue;
                    try { editor.putInt(pair.substring(0, eq), Integer.parseInt(pair.substring(eq + 1))); }
                    catch (NumberFormatException ignored) { }
                }
            }
        }
        editor.commit();
        publish();
    }
    void resetSettings() {
        if (!writable()) return;
        prefs.edit().clear().commit();
        publish();
        toast("已恢复默认，重启界面后生效");
    }
    void step(String key,boolean allowSpecial,int delta) {
        if (!writable()) return;
        int raw = prefs.getInt(key, allowSpecial ? -1 : 16);
        int next;
        if (!allowSpecial) {
            next = Math.max(0, Math.min(80, raw + delta));
        } else if (delta > 0) {
            if (raw == -1) next = ShapeSettings.FOLLOW_MEDIA;
            else if (raw == ShapeSettings.FOLLOW_MEDIA) next = ShapeSettings.FOLLOW_NOTIFICATION;
            else if (raw == ShapeSettings.FOLLOW_NOTIFICATION) next = 0;
            else next = Math.min(80, raw + 1);
        } else {
            if (raw > 0) next = raw - 1;
            else if (raw == 0) next = ShapeSettings.FOLLOW_NOTIFICATION;
            else if (raw == ShapeSettings.FOLLOW_NOTIFICATION) next = ShapeSettings.FOLLOW_MEDIA;
            else next = -1;
        }
        prefs.edit().putInt(key, next).commit();
        publish();
    }
    private static final int ICON_CIRCLE_DP = 18;
    private static int circleFrom(String key) {
        return ("edit".equals(key) || "settings".equals(key)) ? ICON_CIRCLE_DP : 0;
    }
    /**
     * 编辑/设置两个圆形按钮的半径一旦超过半个短边就被夹成圆，再往上写数字是假的，
     * 所以到阈值就直接显示「圆形」，不假装还能调。
     */
    String valueText(int raw, String key) {
        int circleFrom = circleFrom(key);
        if (raw == ShapeSettings.FOLLOW_MEDIA) return "跟随媒体";
        if (raw == ShapeSettings.FOLLOW_NOTIFICATION) return "跟随通知";
        if (raw < 0) return "跟随统一";
        if (circleFrom > 0 && raw >= circleFrom) return "圆形";
        return raw + " dp";
    }

    /**
     * Miniature of the real panel. Virtual plane is 1272 x 1908 px taken from the device's own
     * layout (y offset 139), so every shape keeps its true aspect ratio and the radius drawn is
     * the same px value the module applies, including the clamp and the icon ratio rule.
     */
    final class Preview extends View {
        private int fill, alt;
        void refresh(int fill,int alt,int revision) { this.fill=fill; this.alt=alt; invalidate(); }
        private static final float VW = 1272f, VH = 1908f;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        Preview(Context context) {
            super(context);
            setContentDescription("控制中心示意图");
        }

        private float radiusPx(String key, float w, float h, boolean icon) {
            if (prefs == null) return dp(16);
            int raw = prefs.getInt(key, -1);
            float shortEdge = Math.min(w, h);
            // Notification follow is a corner ratio: a 58dp-tall row with a 16dp corner.
            if (raw == ShapeSettings.FOLLOW_NOTIFICATION) return Math.min(Math.min(shortEdge * 0.47f, 120f), shortEdge / 2f);
            float dpValue;
            if (raw == ShapeSettings.FOLLOW_MEDIA) dpValue = 28f;
            else if (raw < 0) dpValue = prefs.getInt("radius", 16);
            else dpValue = raw;
            float px = dpValue * getResources().getDisplayMetrics().density;
            if (icon && ShapeSettings.followsStock(raw)) return Math.min(px, shortEdge * 0.42f);
            return Math.min(px, shortEdge / 2f);
        }

        private void shape(Canvas c, float l, float t, float r, float b, float radius, int color) {
            paint.setColor(color);
            c.drawRoundRect(new RectF(l, t, r, b), radius, radius, paint);
        }

        @Override protected void onDraw(Canvas canvas) {
            // Fit the 1272 x 1080 plane into the view, keeping proportions.
            float scaleW = (getWidth() - dp(4)) / VW;
            float scaleH = (getHeight() - dp(4)) / VH;
            float scale = Math.min(scaleW, scaleH);
            float offsetX = (getWidth() - VW * scale) / 2f;
            float offsetY = (getHeight() - VH * scale) / 2f;

            canvas.save();
            canvas.translate(offsetX, offsetY);
            canvas.scale(scale, scale);

            int card = fill;
            int cardAlt = alt;

            shape(canvas, 143, 0, 262, 119, radiusPx("edit", 119, 119, true), cardAlt);
            shape(canvas, 1010, 0, 1129, 119, radiusPx("settings", 119, 119, true), cardAlt);
            shape(canvas, 128, 329, 611, 546, radiusPx("wifi", 483, 217, false), card);
            shape(canvas, 660, 329, 1143, 546, radiusPx("mobile", 483, 217, false), card);
            shape(canvas, 128, 595, 611, 1078, radiusPx("media", 483, 483, false), card);
            shape(canvas, 660, 595, 877, 1078, radiusPx("brightness", 217, 483, false), cardAlt);
            shape(canvas, 926, 595, 1143, 1078, radiusPx("volume", 217, 483, false), cardAlt);

            // device card + device space + wide ring tile
            shape(canvas, 128, 1127, 345, 1344, radiusPx("device", 217, 217, false), cardAlt);
            shape(canvas, 394, 1127, 611, 1344, radiusPx("device_space", 217, 217, false), cardAlt);
            shape(canvas, 660, 1127, 1143, 1344, radiusPx("ring", 483, 217, false), card);

            // two rows of small tiles
            float[] cols = {128, 394, 660, 926};
            float[] rows = {1414, 1680};
            for (float rowTop : rows) {
                for (float colLeft : cols) {
                    shape(canvas, colLeft, rowTop, colLeft + 217, rowTop + 217,
                        radiusPx("tile", 217, 217, false), card);
                }
            }

            canvas.restore();
        }
    }
    Preview makePreview() { return new Preview(this); }
    // 按进程防重复，Activity 因主题 overlay 重建也不能同时发起两次重启。
    private static final java.util.concurrent.atomic.AtomicBoolean systemUiRestarting =
        new java.util.concurrent.atomic.AtomicBoolean();

    void restartSystemUi() {
        if (!connected) return;
        if (!systemUiRestarting.compareAndSet(false, true)) {
            toast("正在请求 Root 或重启，请稍候");
            return;
        }
        final Context app = getApplicationContext();
        new Thread(() -> {
            RootSystemUiRestarter.Result result;
            try {
                result = new RootSystemUiRestarter().restart();
            } finally {
                systemUiRestarting.set(false);
            }
            android.util.Log.i("RadiusSettings", "SystemUI root restart=" + result.status()
                + " " + result.detail());
            String message = switch (result.status()) {
                case SUCCESS -> "系统界面已重启";
                case ROOT_REQUIRED -> "未获得 Root 权限，请在 KSU / Magisk / APatch 中授权后重试";
                case AUTH_TIMEOUT -> "Root 授权超时，未执行重启，请授权后重试";
                case RESTART_FAILED -> "重启失败，请检查 Root 权限及超级用户配置";
                case RESTART_TIMEOUT -> "系统界面恢复超时，请检查系统状态";
            };
            // 不依赖旧 Activity：SystemUI 重启刷新主题后页面可能已被重建。
            new Handler(Looper.getMainLooper()).post(() ->
                Toast.makeText(app, message, Toast.LENGTH_LONG).show());
        }, "radius-apply").start();
    }
    private void toast(String message) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

}
