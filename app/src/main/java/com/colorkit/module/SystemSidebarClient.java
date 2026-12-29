package com.colorkit.module;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.pm.ResolveInfo;
import android.graphics.Rect;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Parcel;
import android.os.UserHandle;
import android.util.DisplayMetrics;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** One-shot official service binding; no cached binder, queue or alternate IPC service. */
final class SystemSidebarClient {
    private static final String PACKAGE = "com.coloros.smartsidebar";
    private static final String ACTION = "oplus.intent.action.EDGE_PANEL_UI_SERVICE";
    private static final AtomicLong IDS = new AtomicLong();
    private final Context context;
    private final BooleanSupplier enabled;
    private final Consumer<String> log;
    private final Handler main = new Handler(Looper.getMainLooper());

    SystemSidebarClient(Context context, BooleanSupplier enabled, Consumer<String> log) {
        this.context = context;
        this.enabled = enabled;
        this.log = log;
    }

    void show(boolean left, float y) throws Exception {
        if (Looper.myLooper() != Looper.getMainLooper()) throw new IllegalStateException("Sidebar bind off main Looper");
        if (!enabled.getAsBoolean()) return;
        Intent intent = new Intent(ACTION).setPackage(PACKAGE);
        ResolveInfo resolved = context.getPackageManager().resolveService(intent, 0);
        if (resolved == null || resolved.serviceInfo == null || !PACKAGE.equals(resolved.serviceInfo.packageName)) {
            throw new IllegalStateException("Official sidebar service not found");
        }
        intent.setComponent(new ComponentName(resolved.serviceInfo.packageName, resolved.serviceInfo.name));
        // Donor uses a distinct Intent per side/request, not a long-lived stale connection.
        intent.setIdentifier("colorkit-sidebar:" + (left ? "left:" : "right:") + IDS.incrementAndGet());
        UserHandle user = (UserHandle) UserHandle.class.getField("CURRENT").get(null);
        Object started = Context.class.getMethod("startServiceAsUser", Intent.class, UserHandle.class)
            .invoke(context, intent, user);
        if (started == null) throw new IllegalStateException("Official sidebar service not started");
        Request request = new Request(left, y);
        Object result = Context.class.getMethod("bindServiceAsUser", Intent.class, ServiceConnection.class,
            int.class, UserHandle.class).invoke(context, intent, request, Context.BIND_AUTO_CREATE, user);
        request.bound = Boolean.TRUE.equals(result);
        if (!request.bound) throw new IllegalStateException("Official sidebar service not bound");
        main.postDelayed(request.timeout, 4000L);
    }

    static Bundle showBundle(DisplayMetrics metrics, boolean left, float y) {
        int width = Math.max(1, (int) (metrics.density * 8f));
        int height = Math.max(1, (int) (metrics.density * 48f));
        int x = left ? 0 : metrics.widthPixels - width;
        int top = Math.max(0, Math.min((int) (y - height / 2f), Math.max(0, metrics.heightPixels - height)));
        Bundle bundle = new Bundle();
        bundle.putParcelable("showRect", new Rect(x, top, x + width, top + height));
        bundle.putBoolean("showState", true);
        bundle.putInt(SidebarPanelSideHook.SIDE_KEY, left ? SidebarPanelSideHook.LEFT : SidebarPanelSideHook.RIGHT);
        bundle.putInt("backgroundColor", 0x00ffffff);
        bundle.putFloat("cornerRadius", 30f);
        bundle.putInt("strokeColor", 0x00ffffff);
        bundle.putFloat("strokeWidth", 0f);
        bundle.putFloat("velocityX", 0f);
        bundle.putLong("gestureIconDismissTime", 0L);
        return bundle;
    }

    static String transactShow(IBinder binder, Bundle bundle) throws Exception {
        String descriptor = binder.getInterfaceDescriptor();
        if (descriptor == null || descriptor.isEmpty()) throw new IllegalStateException("Official sidebar interface has no descriptor");
        Parcel data = Parcel.obtain(), reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(descriptor);
            int code;
            if ("com.oplus.smartsidebar.aidl.ISideBarUiServiceHandler".equals(descriptor)) {
                data.writeTypedObject(bundle, 0);
                code = 2;
            } else if ("com.oplus.smartsidebar.aidl.IUiProcessHandler".equals(descriptor)) {
                data.writeFloat(0f);
                data.writeInt(1);
                data.writeString("PANEL_SHOW_STATE");
                code = 5;
            } else throw new IllegalStateException("Unsupported official sidebar interface: " + descriptor);
            if (!binder.transact(code, data, reply, 0)) throw new IllegalStateException("Official sidebar transaction rejected");
            reply.readException();
            return descriptor;
        } finally { reply.recycle(); data.recycle(); }
    }

    private final class Request implements ServiceConnection {
        final boolean left;
        final float y;
        boolean bound, closed;
        final Runnable timeout = () -> {
            log.accept("sb2: sidebar bind timed out");
            close();
        };
        Request(boolean left, float y) { this.left = left; this.y = y; }
        @Override public void onServiceConnected(ComponentName name, IBinder binder) {
            if (closed) return;
            try {
                if (enabled.getAsBoolean()) {
                    String descriptor = transactShow(binder, showBundle(context.getResources().getDisplayMetrics(), left, y));
                    log.accept("sb2: official display delivered interface=" + descriptor + " left=" + left);
                }
            } catch (Throwable error) { log.accept("sb2: official display failed " + error); }
            finally { close(); }
        }
        @Override public void onServiceDisconnected(ComponentName name) { close(); }
        @Override public void onNullBinding(ComponentName name) { close(); }
        @Override public void onBindingDied(ComponentName name) { close(); }
        void close() {
            if (closed) return;
            closed = true;
            main.removeCallbacks(timeout);
            if (bound) {
                bound = false;
                try { context.unbindService(this); }
                catch (IllegalArgumentException error) { log.accept("sb2: unbind failed " + error); }
            }
        }
    }
}
