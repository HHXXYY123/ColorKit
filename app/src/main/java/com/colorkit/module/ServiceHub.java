package com.colorkit.module;

import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import io.github.libxposed.service.XposedService;
import io.github.libxposed.service.XposedServiceHelper;
import io.github.libxposed.service.XposedServiceHelper.OnServiceListener;
import java.util.LinkedHashSet;
import java.util.List;

/** 全应用仅注册一次。所有订阅变更和投递都在主线程，Activity 销毁时取消订阅。 */
public final class ServiceHub implements OnServiceListener {
    private static final ServiceHub HUB = new ServiceHub();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final LinkedHashSet<OnServiceListener> listeners = new LinkedHashSet<>();
    private XposedService current;
    private boolean registered;

    public static void subscribe(OnServiceListener listener) {
        if (!HUB.listeners.add(listener)) return;
        if (!HUB.registered) {
            HUB.registered = true;
            XposedServiceHelper.registerListener(HUB);
        }
        if (HUB.current != null) deliver(listener, HUB.current, true);
    }
    public static void remove(OnServiceListener listener) { HUB.listeners.remove(listener); }
    private static void deliver(OnServiceListener listener, XposedService service, boolean bind) {
        try {
            if (bind) listener.onServiceBind(service); else listener.onServiceDied(service);
        } catch (RuntimeException | LinkageError e) {
            Log.w("ColorKit", "页面连接失败：" + e.getClass().getSimpleName());
            if (bind) deliver(listener, service, false);
        }
    }
    @Override public void onServiceBind(XposedService value) {
        main.post(() -> {
            if (current == value) return;
            if (current != null) disconnect(current);
            current = value;
            for (var listener : List.copyOf(listeners)) deliver(listener, value, true);
        });
    }
    private void disconnect(XposedService value) {
        if (current != value) return;
        current = null;
        for (var listener : List.copyOf(listeners)) deliver(listener, value, false);
    }
    @Override public void onServiceDied(XposedService value) { main.post(() -> disconnect(value)); }
}
