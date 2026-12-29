package com.colorkit.module;

import android.app.KeyguardManager;
import android.content.BroadcastReceiver;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.res.Resources;
import android.database.ContentObserver;
import android.graphics.Rect;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.View;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/**
 * OplusX's desktop/shelf exclusion adapter, independent of the SystemUI gesture recognizer.
 * The caller hooks the original View setter before execution and attach/detach after dispatch.
 * No Secure writes, shared donor preferences, polling, or sidebar receiver patches.
 */
final class DesktopGestureHook {
    static final String KEY_ENABLED = "sidebar_desktop_enabled";
    private static final String KEY_HOVER = "sidebar_hover_enabled";
    private static final String LAUNCHER_ROOT = "com.android.launcher3.OplusLauncherRootView";
    private static final String ASSISTANT = "com.coloros.assistantscreen";
    private final SharedPreferences prefs;
    private final boolean launcher;
    private final Consumer<String> log;
    private final BooleanSupplier effectiveOverride;
    // Values must never hold their weak keys (including through Context or callbacks).
    private final Map<View, State> states = new WeakHashMap<>();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final PreferenceListener preferenceListener;
    private final NavigationObserver navigationObserver;
    private final LockReceiver lockReceiver;
    private final LifecycleTask lifecycleTask;
    private WeakReference<Context> receiverContext = new WeakReference<>(null);
    private WeakReference<ContentResolver> observedResolver = new WeakReference<>(null);
    private volatile boolean disposed;
    private volatile boolean screenOff;
    private boolean preferencesRegistered;
    private boolean preferencesUnsupported;
    private boolean navigationAttempted;
    private boolean receiverAttempted;
    private boolean lifecycleQueued;
    private Boolean lastEffective;

    DesktopGestureHook(SharedPreferences prefs, boolean launcher, Consumer<String> log) {
        this(prefs, launcher, log, null);
    }

    /** Test-only environment seam; production always uses the real preferences/navigation/keyguard predicate. */
    DesktopGestureHook(SharedPreferences prefs, boolean launcher, Consumer<String> log, BooleanSupplier effective) {
        this.prefs = prefs;
        this.launcher = launcher;
        this.log = log;
        effectiveOverride = effective;
        preferenceListener = new PreferenceListener(this);
        navigationObserver = new NavigationObserver(this, main);
        lockReceiver = new LockReceiver(this);
        lifecycleTask = new LifecycleTask(this);
        message("desktop: installed " + (launcher ? "launcher-root" : "assistant"));
    }

    boolean accepts(View view) {
        if (view == null) return false;
        if (launcher) {
            for (Class<?> type = view.getClass(); type != null; type = type.getSuperclass()) {
                if (LAUNCHER_ROOT.equals(type.getName())) return true;
            }
            return false;
        }
        try { return ASSISTANT.equals(view.getContext().getPackageName()); }
        catch (RuntimeException unavailable) { return false; }
    }

    boolean applying(View view) {
        State state = find(view);
        if (state == null) return false;
        synchronized (state) { return state.applying; }
    }

    List<Rect> rewrite(View view, List<Rect> requested) {
        if (disposed || requested == null || !accepts(view)) return requested;
        State state = find(view);
        // An empty request without an original needs neither a state nor process-wide subscriptions.
        if (state == null && requested.isEmpty()) return requested;
        if (state == null) state = track(view, requested);
        synchronized (state) {
            if (state.applying || state.closing || disposed) return requested;
            // Every genuine OEM setter supersedes the saved original, even during suppression.
            // Helper-originated empty/restore calls return above and cannot overwrite it.
            state.original = copy(requested);
            boolean enabled = effective(view.getContext());
            report(enabled);
            state.suppressed = enabled;
            return enabled ? Collections.emptyList() : requested;
        }
    }

    void attached(View view) {
        if (disposed || !accepts(view)) return;
        State state = find(view);
        if (state == null) {
            List<Rect> original = view.getSystemGestureExclusionRects();
            if (original.isEmpty()) return; // Shelf has many irrelevant Views: do not track them.
            state = track(view, original);
        }
        refresh(state);
    }

    void detached(View view) {
        State state = find(view);
        if (state == null) return;
        close(state);
    }

    void dispose() {
        if (disposed) return;
        disposed = true;
        for (State state : snapshot()) close(state);
        subscriptionsChanged();
    }

    /** Only known platform modes are eligible; missing/unknown mode and keyguard fail closed. */
    static boolean eligible(boolean desktop, boolean hover, int navigationMode, boolean locked) {
        return desktop && hover && (navigationMode == 1 || navigationMode == 2) && !locked;
    }

    static int navigationMode(Context context) {
        if (context == null) return -1;
        try {
            ContentResolver resolver = context.getContentResolver();
            if (resolver != null) {
                int mode = Settings.Secure.getInt(resolver, "navigation_mode", -1);
                if (mode != -1) return mode >= 0 && mode <= 2 ? mode : -1;
            }
        } catch (RuntimeException unavailable) { /* Read denied/missing: try the platform resource. */ }
        try {
            Resources resources = context.getResources();
            int id = resources.getIdentifier("config_navBarInteractionMode", "integer", "android");
            if (id != 0) {
                int mode = resources.getInteger(id);
                return mode >= 0 && mode <= 2 ? mode : -1;
            }
        } catch (RuntimeException unavailable) { /* Unknown is not permission to clear exclusions. */ }
        return -1;
    }

    private boolean effective(Context context) {
        try {
            if (effectiveOverride != null) return effectiveOverride.getAsBoolean();
            boolean desktop = prefs.getBoolean(KEY_ENABLED, false);
            boolean hover = prefs.getBoolean(KEY_HOVER, false);
            if (!desktop || !hover || context == null || screenOff) return false;
            KeyguardManager keyguard = context.getSystemService(KeyguardManager.class);
            return keyguard != null && eligible(desktop, hover, navigationMode(context), keyguard.isKeyguardLocked());
        } catch (RuntimeException unavailable) { return false; }
    }

    private State find(View view) {
        synchronized (states) { return states.get(view); }
    }

    private State track(View view, List<Rect> original) {
        State state;
        synchronized (states) {
            state = states.get(view);
            if (state == null) {
                Handler handler = view.getHandler();
                Looper owner = handler != null ? handler.getLooper() : Looper.myLooper();
                if (owner == null) owner = Looper.getMainLooper();
                state = new State(view, new Handler(owner), copy(original));
                states.put(view, state);
            }
        }
        subscriptionsChanged();
        return state;
    }

    private List<State> snapshot() {
        synchronized (states) { return new ArrayList<>(states.values()); }
    }

    private void refreshAll() {
        if (disposed) return;
        for (State state : snapshot()) refresh(state);
        subscriptionsChanged(); // Also releases subscriptions after weak-key collection.
    }

    private void refresh(State state) {
        synchronized (state) {
            if (state.closing || disposed) return;
            if (Looper.myLooper() == state.owner.getLooper()) {
                cancel(state);
                refreshOnOwner(state);
            } else if (state.pending == null) {
                state.pending = new StateTask(this, state, false);
                if (!state.owner.post(state.pending)) state.pending = null;
            }
        }
    }

    private void refreshOnOwner(State state) {
        synchronized (state) {
            state.pending = null;
            View view = state.view.get();
            if (disposed || state.closing || view == null || find(view) != state) return;
            boolean enabled = effective(view.getContext());
            report(enabled);
            if (enabled == state.suppressed) return;
            if (apply(state, view, enabled ? Collections.emptyList() : copy(state.original))) {
                state.suppressed = enabled;
            }
        }
    }

    private boolean apply(State state, View view, List<Rect> rectangles) {
        state.applying = true;
        try {
            view.setSystemGestureExclusionRects(rectangles);
            return true;
        } catch (RuntimeException unavailable) {
            // Keep the last applied state so a later event can retry. Never log on every frame.
            return false;
        } finally { state.applying = false; }
    }

    private static void cancel(State state) {
        if (state.pending != null) state.owner.removeCallbacks(state.pending);
        state.pending = null;
    }

    private void close(State state) {
        synchronized (state) {
            if (state.closing) return;
            state.closing = true;
            cancel(state);
            if (Looper.myLooper() == state.owner.getLooper()) closeOnOwner(state);
            else {
                state.pending = new StateTask(this, state, true);
                if (!state.owner.post(state.pending)) forget(state);
            }
        }
    }

    private void closeOnOwner(State state) {
        synchronized (state) {
            cancel(state);
            View view = state.view.get();
            // Restore before removing the map entry, so a hooked setter can still see applying=true.
            if (view != null && state.suppressed) apply(state, view, copy(state.original));
            forget(state);
        }
    }

    private void forget(State state) {
        synchronized (states) {
            View view = state.view.get();
            if (view != null && states.get(view) == state) states.remove(view);
            else states.size(); // Expunge collected weak keys.
        }
        state.original = Collections.emptyList();
        state.view.clear();
        state.pending = null;
        state.suppressed = false;
        subscriptionsChanged();
    }

    private void subscriptionsChanged() {
        if (Looper.myLooper() == main.getLooper()) {
            main.removeCallbacks(lifecycleTask);
            synchronized (this) { lifecycleQueued = false; }
            syncSubscriptions();
        } else {
            synchronized (this) {
                if (lifecycleQueued) return;
                lifecycleQueued = true;
            }
            if (!main.post(lifecycleTask)) synchronized (this) { lifecycleQueued = false; }
        }
    }

    /** Main-owned, one listener/observer/receiver per helper, only while there are live states. */
    private void syncSubscriptions() {
        List<State> live = snapshot();
        if (disposed || live.isEmpty()) {
            stopSubscriptions();
            return;
        }
        if (!preferencesRegistered && !preferencesUnsupported) {
            try {
                prefs.registerOnSharedPreferenceChangeListener(preferenceListener);
                preferencesRegistered = true;
            } catch (RuntimeException unsupported) {
                // Some RemotePreferences implementations do not support the standard API.
                // Do not invent a private adapter; the next original setter revalidates all gates.
                preferencesUnsupported = true;
                message("desktop: preference listener unavailable; revalidate on OEM setter");
            }
        }
        Context context = null;
        for (State state : live) {
            View view = state.view.get();
            if (view != null) {
                Context candidate = view.getContext();
                Context application = candidate.getApplicationContext();
                context = application != null ? application : candidate;
                break;
            }
        }
        if (context == null) { stopSubscriptions(); return; }
        if (!navigationAttempted) {
            navigationAttempted = true;
            try {
                ContentResolver resolver = context.getContentResolver();
                resolver.registerContentObserver(Settings.Secure.getUriFor("navigation_mode"), false, navigationObserver);
                observedResolver = new WeakReference<>(resolver);
            } catch (RuntimeException unavailable) { /* Revalidate navigation on the next original setter. */ }
        }
        if (!receiverAttempted) {
            receiverAttempted = true;
            try {
                IntentFilter filter = new IntentFilter();
                filter.addAction(Intent.ACTION_SCREEN_OFF);
                filter.addAction(Intent.ACTION_SCREEN_ON);
                filter.addAction(Intent.ACTION_USER_PRESENT);
                context.registerReceiver(lockReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
                receiverContext = new WeakReference<>(context);
            } catch (RuntimeException unavailable) { /* Revalidate keyguard on the next original setter. */ }
        }
    }

    private void stopSubscriptions() {
        if (preferencesRegistered) {
            try { prefs.unregisterOnSharedPreferenceChangeListener(preferenceListener); }
            catch (RuntimeException unsupported) { /* Listener itself holds only a weak helper. */ }
            preferencesRegistered = false;
        }
        ContentResolver resolver = observedResolver.get();
        if (resolver != null) {
            try { resolver.unregisterContentObserver(navigationObserver); }
            catch (RuntimeException unavailable) { /* Observer itself holds only a weak helper. */ }
        }
        observedResolver.clear();
        Context context = receiverContext.get();
        if (context != null) {
            try { context.unregisterReceiver(lockReceiver); }
            catch (RuntimeException unavailable) { /* Receiver itself holds only a weak helper. */ }
        }
        receiverContext.clear();
        navigationAttempted = false;
        receiverAttempted = false;
        screenOff = false;
    }

    private synchronized void report(boolean enabled) {
        if (lastEffective == null || lastEffective != enabled) {
            lastEffective = enabled;
            message("desktop: effective=" + enabled);
        }
    }

    private void message(String message) {
        if (log == null) return;
        try { log.accept(message); }
        catch (RuntimeException unavailable) { /* Logging must not break a target View. */ }
    }

    private static List<Rect> copy(List<Rect> source) {
        List<Rect> result = new ArrayList<>(source.size());
        for (Rect rect : source) result.add(rect == null ? null : new Rect(rect));
        return result;
    }

    private static final class State {
        final WeakReference<View> view;
        final Handler owner;
        List<Rect> original;
        boolean suppressed;
        boolean applying;
        boolean closing;
        Runnable pending;
        State(View view, Handler owner, List<Rect> original) {
            this.view = new WeakReference<>(view);
            this.owner = owner;
            this.original = original;
        }
    }

    private static final class StateTask implements Runnable {
        private final WeakReference<DesktopGestureHook> helper;
        private final WeakReference<State> state;
        private final boolean close;
        StateTask(DesktopGestureHook helper, State state, boolean close) {
            this.helper = new WeakReference<>(helper);
            this.state = new WeakReference<>(state);
            this.close = close;
        }
        @Override public void run() {
            DesktopGestureHook hook = helper.get();
            State target = state.get();
            if (hook == null || target == null) return;
            if (close) hook.closeOnOwner(target); else hook.refreshOnOwner(target);
        }
    }

    private static final class LifecycleTask implements Runnable {
        private final WeakReference<DesktopGestureHook> helper;
        LifecycleTask(DesktopGestureHook helper) { this.helper = new WeakReference<>(helper); }
        @Override public void run() {
            DesktopGestureHook hook = helper.get();
            if (hook == null) return;
            synchronized (hook) { hook.lifecycleQueued = false; }
            hook.syncSubscriptions();
        }
    }

    private static final class PreferenceListener implements SharedPreferences.OnSharedPreferenceChangeListener {
        private final WeakReference<DesktopGestureHook> helper;
        PreferenceListener(DesktopGestureHook helper) { this.helper = new WeakReference<>(helper); }
        @Override public void onSharedPreferenceChanged(SharedPreferences preferences, String key) {
            if (key != null && !KEY_ENABLED.equals(key) && !KEY_HOVER.equals(key)) return;
            DesktopGestureHook hook = helper.get();
            if (hook != null) hook.refreshAll();
        }
    }

    private static final class NavigationObserver extends ContentObserver {
        private final WeakReference<DesktopGestureHook> helper;
        NavigationObserver(DesktopGestureHook helper, Handler handler) {
            super(handler);
            this.helper = new WeakReference<>(helper);
        }
        @Override public void onChange(boolean selfChange) {
            DesktopGestureHook hook = helper.get();
            if (hook != null) hook.refreshAll();
        }
    }

    private static final class LockReceiver extends BroadcastReceiver {
        private final WeakReference<DesktopGestureHook> helper;
        LockReceiver(DesktopGestureHook helper) { this.helper = new WeakReference<>(helper); }
        @Override public void onReceive(Context context, Intent intent) {
            DesktopGestureHook hook = helper.get();
            if (hook == null || hook.disposed) return;
            String action = intent.getAction();
            if (Intent.ACTION_SCREEN_OFF.equals(action)) hook.screenOff = true;
            else if (Intent.ACTION_USER_PRESENT.equals(action) || Intent.ACTION_SCREEN_ON.equals(action)) hook.screenOff = false;
            else return;
            hook.refreshAll();
        }
    }
}
