package com.colorkit.module;

import android.app.KeyguardManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.MotionEvent;
import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.Consumer;

/**
 * System-back MOVE -> stationary hold -> replay OEM CANCEL -> official sidebar service.
 * Replaces SideBarHook completely. See docs/SIDEBAR-PORT.md for shipped-donor evidence.
 * No private edge hit-test, back-icon mutation, custom dismiss or SmartSidebar-process hook.
 */
final class SidebarGestureHook {
    static final String KEY_ENABLED = "sidebar_hover_enabled";
    static final String KEY_DWELL = "sidebar_dwell_ms";
    private final SharedPreferences prefs;
    private final Consumer<String> log;
    private final Method onMotion;
    private final Field contextField, allowField, thresholdField, leftField;
    private final Map<Object, Session> sessions = Collections.synchronizedMap(new WeakHashMap<>());
    private final ThreadLocal<Session> current = new ThreadLocal<>();

    SidebarGestureHook(SharedPreferences prefs, Class<?> detector, Method onMotion, Consumer<String> log)
            throws NoSuchFieldException {
        this.prefs = prefs;
        this.onMotion = onMotion;
        this.onMotion.setAccessible(true);
        this.log = log;
        contextField = field(detector, "mContext");
        allowField = field(detector, "mAllowGesture");
        thresholdField = field(detector, "mThresholdCrossed");
        leftField = field(detector, "mIsOnLeftEdge");
    }

    Session session(Object detector) throws Exception {
        Session result = sessions.get(detector);
        if (result == null) {
            result = new Session(detector, (Context) contextField.get(detector));
            sessions.put(detector, result);
        }
        result.assertOwner();
        return result;
    }

    Session enter(Session session) {
        Session previous = current.get();
        current.set(session);
        return previous;
    }
    void leave(Session previous) {
        if (previous == null) current.remove(); else current.set(previous);
    }

    boolean suppressNativeHover() {
        Session session = current.get();
        return session != null && !session.replaying && session.featureEnabled;
    }

    boolean beforeMotion(Session session, MotionEvent event) {
        session.assertOwner();
        if (session.replaying) return false;
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
            session.clearPending();
            session.featureEnabled = enabled(session.context);
            session.state.down(event.getDownTime(), event.getDeviceId(), session.featureEnabled,
                prefs.getInt(KEY_DWELL, 400));
            return false; // The OEM must always initialize the new back gesture.
        }
        if (session.state.consumes(event.getDownTime(), event.getDeviceId())) {
            if (terminal(event)) {
                session.clearPending();
                session.state.end(event.getDownTime(), event.getDeviceId());
            }
            return true; // Includes duplicate UP/CANCEL after cleanup.
        }
        return false;
    }

    void afterMotion(Session session, MotionEvent event, Object[] args) throws Exception {
        session.assertOwner();
        if (session.replaying || !session.state.matches(event.getDownTime(), event.getDeviceId())) return;
        if (terminal(event) || event.getActionMasked() == MotionEvent.ACTION_POINTER_DOWN) {
            session.clearPending();
            session.state.end(event.getDownTime(), event.getDeviceId());
            return;
        }
        if (event.getActionMasked() != MotionEvent.ACTION_MOVE) return;
        long delay = session.state.move(event.getDownTime(), event.getDeviceId(),
            event.getPointerCount(), systemBackReady(session), event.getRawX(), event.getRawY());
        if (delay < 0) {
            session.clearPending();
            return;
        }
        if (!session.featureEnabled) return;
        if (session.latest != null) session.latest.recycle();
        session.latest = MotionEvent.obtain(event);
        session.extraArgs = Arrays.copyOfRange(args, 1, args.length);
        if (delay > 0) {
            session.clearTimer();
            final long token = session.generation;
            session.timer = () -> {
                if (token != session.generation) return;
                session.timer = null;
                try {
                    if (session.latest != null && session.state.fire(systemBackReady(session), enabled(session.context))) {
                        handoff(session);
                    } else session.clearPending();
                } catch (Throwable error) {
                    // Keep ownership on a failed handoff: never leak an orphan UP into OEM back.
                    session.clearPending();
                    log.accept("sb2: handoff failed " + error);
                }
            };
            session.owner.postDelayed(session.timer, delay);
        }
    }

    private void handoff(Session session) throws Exception {
        session.assertOwner();
        Object detector = session.detector.get();
        if (detector == null) { session.clearPending(); return; }
        final boolean left = leftField.getBoolean(detector);
        final float y = session.latest.getRawY();
        MotionEvent cancel = MotionEvent.obtain(session.latest);
        cancel.setAction(MotionEvent.ACTION_CANCEL);
        Object[] arguments = new Object[session.extraArgs.length + 1];
        arguments[0] = cancel;
        System.arraycopy(session.extraArgs, 0, arguments, 1, session.extraArgs.length);
        session.replaying = true;
        try {
            // Exact donor handoff: run the whole original CANCEL branch on its own Looper.
            // It finishes predictive-back input and the OEM view; no manual spring/bitmap reset.
            onMotion.invoke(detector, arguments);
        } finally {
            session.replaying = false;
            cancel.recycle();
            session.clearPending();
        }
        log.accept("sb2: OEM cancel complete left=" + left + " y=" + y);
        session.main.post(() -> {
            try {
                if (enabled(session.context)) session.client.show(left, y);
            } catch (Throwable error) { log.accept("sb2: official sidebar failed " + error); }
        });
    }

    private boolean systemBackReady(Session session) throws IllegalAccessException {
        Object detector = session.detector.get();
        return detector != null && allowField.getBoolean(detector) && thresholdField.getBoolean(detector);
    }

    private boolean enabled(Context context) {
        if (!prefs.getBoolean(KEY_ENABLED, false)) return false;
        KeyguardManager keyguard = context.getSystemService(KeyguardManager.class);
        return (keyguard == null || !keyguard.isKeyguardLocked())
            && Settings.Secure.getInt(context.getContentResolver(), "edge_panel_toggle", -1) != 0;
    }

    private static boolean terminal(MotionEvent event) {
        int action = event.getActionMasked();
        return action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL;
    }
    static Field field(Class<?> type, String name) throws NoSuchFieldException {
        for (Class<?> cursor = type; cursor != null; cursor = cursor.getSuperclass()) {
            try {
                Field value = cursor.getDeclaredField(name);
                value.setAccessible(true);
                return value;
            } catch (NoSuchFieldException ignored) { }
        }
        throw new NoSuchFieldException(type.getName() + "." + name);
    }

    final class Session {
        final WeakReference<Object> detector;
        final Context context;
        final Handler owner;
        final Handler main = new Handler(Looper.getMainLooper());
        final SidebarHoldState state;
        final SystemSidebarClient client;
        boolean featureEnabled;
        boolean replaying;
        MotionEvent latest;
        Object[] extraArgs = new Object[0];
        Runnable timer;
        long generation;
        Session(Object detector, Context context) {
            Looper looper = Looper.myLooper();
            if (looper == null) throw new IllegalStateException("System gesture thread has no Looper");
            this.detector = new WeakReference<>(detector);
            this.context = context;
            owner = new Handler(looper);
            state = new SidebarHoldState(context.getResources().getDisplayMetrics().density * 30f);
            client = new SystemSidebarClient(context, () -> enabled(context), log);
        }
        void assertOwner() {
            if (Looper.myLooper() != owner.getLooper()) throw new IllegalStateException("Wrong gesture Looper");
        }
        void clearTimer() {
            generation++;
            if (timer != null) owner.removeCallbacks(timer);
            timer = null;
        }
        void clearPending() {
            clearTimer();
            if (latest != null) latest.recycle();
            latest = null;
            extraArgs = new Object[0];
        }
    }
}
