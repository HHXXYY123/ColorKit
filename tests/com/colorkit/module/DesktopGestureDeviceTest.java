package com.colorkit.module;

import android.content.Context;
import android.content.ContentResolver;
import android.content.ContextWrapper;
import android.content.SharedPreferences;
import android.content.res.Resources;
import android.graphics.Rect;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/** Real Android Views and preference notifications; no Xposed or privileged settings writes. */
public final class DesktopGestureDeviceTest {
    private static final String HOVER = "sidebar_hover_enabled";
    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
    private static void sync(Handler main, Runnable action) throws Exception {
        // Preserve posted exceptions, including AssertionError, rather than accepting a timeout as PASS.
        SidebarReplacementDeviceTest.sync(main, action);
    }
    private static void drain(Handler main) throws Exception {
        sync(main, () -> {});
        sync(main, () -> {});
    }
    private static List<Rect> request(int left) {
        return new ArrayList<>(List.of(new Rect(left, 20, left + 12, 240)));
    }
    private static void rects(View view, int left, String message) {
        List<Rect> actual = view.getSystemGestureExclusionRects();
        check(actual.size() == 1 && actual.get(0).equals(new Rect(left, 20, left + 12, 240)), message);
    }
    private static Context assistant(Context base) {
        return new ContextWrapper(base) {
            @Override public String getPackageName() { return "com.coloros.assistantscreen"; }
        };
    }
    @SuppressWarnings("deprecation") // Deliberately isolate the real predicate's system-resource fallback.
    private static Context navigationFallback(Context base, int mode, boolean present) {
        Resources original = base.getResources();
        Resources resources = new Resources(original.getAssets(), original.getDisplayMetrics(), original.getConfiguration()) {
            @Override public int getIdentifier(String name, String type, String pkg) {
                return "config_navBarInteractionMode".equals(name) && "integer".equals(type) && "android".equals(pkg)
                    ? (present ? 1234567 : 0) : super.getIdentifier(name, type, pkg);
            }
            @Override public int getInteger(int id) { return id == 1234567 ? mode : super.getInteger(id); }
        };
        return new ContextWrapper(base) {
            @Override public ContentResolver getContentResolver() { return null; }
            @Override public Resources getResources() { return resources; }
        };
    }
    private static final class GestureView extends View {
        DesktopGestureHook hook;
        int writes;
        int guardedWrites;
        GestureView(Context context) { super(context); }
        @Override public void setSystemGestureExclusionRects(List<Rect> requested) {
            check(Looper.myLooper() == Looper.getMainLooper(), "View setter ran outside its main owner");
            writes++;
            if (hook != null) {
                if (hook.applying(this)) guardedWrites++;
                requested = hook.rewrite(this, requested); // Simulates the before-hook, including re-entry.
            }
            super.setSystemGestureExclusionRects(requested);
        }
    }

    public static void run(Context context) throws Exception {
        check(Looper.myLooper() != Looper.getMainLooper(), "run(Context) requires Instrumentation's worker thread");
        Handler main = new Handler(Looper.getMainLooper());
        SharedPreferences prefs = context.getSharedPreferences("desktop-gesture-test-" + System.nanoTime(), Context.MODE_PRIVATE);
        AtomicBoolean environment = new AtomicBoolean(true);
        DesktopGestureHook[] helper = {null};
        GestureView[] views = new GestureView[2];
        GestureView[] empty = {null};
        try {
            sync(main, () -> {
                // Test the production predicate's fail-closed boundaries separately from the injected environment.
                check(!DesktopGestureHook.eligible(false, true, 2, false), "desktop default is not off");
                check(!DesktopGestureHook.eligible(true, false, 2, false), "hover dependency is missing");
                check(!DesktopGestureHook.eligible(true, true, 0, false), "three-button navigation was accepted");
                check(!DesktopGestureHook.eligible(true, true, -1, false), "unknown navigation was accepted");
                check(!DesktopGestureHook.eligible(true, true, 2, true), "locked screen was accepted");
                check(DesktopGestureHook.eligible(true, true, 1, false), "known non-three-button mode rejected");
                check(DesktopGestureHook.eligible(true, true, 2, false), "gesture navigation rejected");
                check(DesktopGestureHook.navigationMode(null) == -1, "missing navigation context did not fail closed");
                check(DesktopGestureHook.navigationMode(navigationFallback(context, 2, true)) == 2, "system resource fallback was not read");
                check(DesktopGestureHook.navigationMode(navigationFallback(context, 0, true)) == 0, "three-button resource fallback was changed");
                check(DesktopGestureHook.navigationMode(navigationFallback(context, 2, false)) == -1, "missing system resource did not fail closed");
                DesktopGestureHook production = new DesktopGestureHook(prefs, false, System.out::println);
                GestureView plain = new GestureView(context);
                GestureView shelf = new GestureView(assistant(context));
                List<Rect> original = request(1);
                check(!production.accepts(plain), "assistant hook accepted a foreign package context");
                check(production.accepts(shelf), "assistant package context was rejected");
                check(production.rewrite(shelf, original) == original, "production default-off changed request identity");
                prefs.edit().putBoolean(DesktopGestureHook.KEY_ENABLED, true).apply();
                check(production.rewrite(shelf, original) == original, "production ignored default-off hover dependency");
                prefs.edit().putBoolean(HOVER, true).apply();
                check(production.rewrite(new GestureView(assistant(navigationFallback(context, 0, true))), original) == original,
                    "real production predicate accepted three-button navigation");
                check(production.rewrite(new GestureView(assistant(navigationFallback(context, 2, false))), original) == original,
                    "real production predicate accepted unavailable navigation state");
                production.dispose();
                prefs.edit().clear().apply();
                DesktopGestureHook launcher = new DesktopGestureHook(prefs, true, System.out::println);
                check(!launcher.accepts(plain) && !launcher.accepts(shelf), "launcher accepted a non-OplusLauncherRootView ancestry");
                launcher.dispose();

                helper[0] = new DesktopGestureHook(prefs, false, System.out::println,
                    () -> prefs.getBoolean(DesktopGestureHook.KEY_ENABLED, false)
                        && prefs.getBoolean(HOVER, false) && environment.get());
                empty[0] = new GestureView(assistant(context));
                empty[0].hook = helper[0];
                helper[0].attached(empty[0]);
                for (int i = 0; i < views.length; i++) {
                    views[i] = new GestureView(assistant(context));
                    views[i].hook = helper[0];
                    views[i].setSystemGestureExclusionRects(request(i == 0 ? 10 : 100));
                    helper[0].attached(views[i]);
                }
                List<Rect> untouched = request(10);
                check(helper[0].rewrite(views[0], untouched) == untouched, "disabled rewrite did not preserve original request");
                rects(views[0], 10, "default off unexpectedly cleared rectangles");
                prefs.edit().putBoolean(DesktopGestureHook.KEY_ENABLED, true).apply();
            });
            drain(main);
            sync(main, () -> {
                rects(views[0], 10, "desktop-only toggle ignored hover dependency");
                prefs.edit().putBoolean(HOVER, true).apply();
            });
            drain(main);
            sync(main, () -> {
                check(views[0].getSystemGestureExclusionRects().isEmpty(), "main-thread preference enable did not clear first View");
                check(views[1].getSystemGestureExclusionRects().isEmpty(), "main-thread preference enable did not clear second View");
                check(empty[0].writes == 0, "empty assistant attachment created a tracked state");
                check(views[0].guardedWrites > 0, "helper setter never exercised the re-entry guard");
                // Repeated attachment/refresh must not capture the helper's own empty list as the OEM original.
                helper[0].attached(views[0]);
                helper[0].attached(views[0]);
                prefs.edit().putBoolean(DesktopGestureHook.KEY_ENABLED, false).apply();
            });
            drain(main);
            sync(main, () -> {
                rects(views[0], 10, "disable failed to restore after repeated enable/attach");
                rects(views[1], 100, "second View original was overwritten by first View");
                prefs.edit().putBoolean(DesktopGestureHook.KEY_ENABLED, true).apply();
            });
            drain(main);
            sync(main, () -> {
                List<Rect> first = request(30);
                views[0].setSystemGestureExclusionRects(first);
                first.get(0).offset(900, 900);
                first.clear();
                // The latest OEM request wins even while suppression is active, with both Rect and List copied.
                List<Rect> latest = request(50);
                views[0].setSystemGestureExclusionRects(latest);
                latest.get(0).right = 9999;
                latest.add(new Rect(1, 2, 3, 4));
                check(views[0].getSystemGestureExclusionRects().isEmpty(), "OEM update escaped active suppression");
                prefs.edit().putBoolean(HOVER, false).apply();
            });
            drain(main);
            sync(main, () -> {
                rects(views[0], 50, "latest original was not independently deep-copied");
                rects(views[1], 100, "OEM update corrupted another View's state");
                // Mutation of a restored list must not corrupt the next restore either.
                views[0].getSystemGestureExclusionRects().get(0).offset(300, 300);
                prefs.edit().putBoolean(HOVER, true).apply();
            });
            drain(main);
            // Real SharedPreferences dispatches background writes onto main; helper refresh must follow the View owner.
            prefs.edit().putBoolean(DesktopGestureHook.KEY_ENABLED, false).commit();
            drain(main);
            sync(main, () -> {
                rects(views[0], 50, "background preference write did not restore on the View owner");
                prefs.edit().putBoolean(DesktopGestureHook.KEY_ENABLED, true).apply();
            });
            drain(main);
            sync(main, () -> {
                environment.set(false); // Represents navigation/keyguard invalidation without changing Android settings.
                prefs.edit().putBoolean(HOVER, false).apply();
            });
            drain(main);
            sync(main, () -> {
                rects(views[0], 50, "effective-state invalidation did not restore");
                environment.set(true);
                prefs.edit().putBoolean(HOVER, true).apply();
            });
            drain(main);
            int[] detachedWrites = {0};
            sync(main, () -> {
                helper[0].detached(views[0]);
                rects(views[0], 50, "detach failed to restore original exclusions");
                check(!helper[0].applying(views[0]), "detach left applying guard active");
                detachedWrites[0] = views[0].writes;
                prefs.edit().putBoolean(DesktopGestureHook.KEY_ENABLED, false).apply();
            });
            drain(main);
            sync(main, () -> {
                check(views[0].writes == detachedWrites[0], "detached View still receives preference refreshes");
                rects(views[1], 100, "detach disabled another View's restoration");
                helper[0].attached(views[0]);
                prefs.edit().putBoolean(DesktopGestureHook.KEY_ENABLED, true).apply();
            });
            drain(main);
            int[] noStatesWrites = new int[2];
            sync(main, () -> {
                helper[0].detached(views[0]);
                helper[0].detached(views[1]);
                for (int i = 0; i < views.length; i++) noStatesWrites[i] = views[i].writes;
                prefs.edit().putBoolean(DesktopGestureHook.KEY_ENABLED, false).apply();
            });
            drain(main);
            sync(main, () -> {
                for (int i = 0; i < views.length; i++)
                    check(views[i].writes == noStatesWrites[i], "last detach left a View subscription active");
                // An original setter after the last detach must recreate both state and live subscriptions.
                views[0].setSystemGestureExclusionRects(request(50));
                helper[0].attached(views[1]);
                prefs.edit().putBoolean(DesktopGestureHook.KEY_ENABLED, true).apply();
            });
            drain(main);
            int[] disposedWrites = new int[2];
            sync(main, () -> {
                check(views[0].getSystemGestureExclusionRects().isEmpty(), "reattach did not register a fresh active state");
                check(views[1].getSystemGestureExclusionRects().isEmpty(), "subscriptions were not reinstalled after last detach");
                // Keep main occupied until a worker has queued both preference notification and owner cleanup.
                // Every worker exception is propagated through the existing sync assertion bridge.
                CountDownLatch done = new CountDownLatch(1);
                Throwable[] failure = {null};
                Thread disposer = new Thread(() -> {
                    try {
                        check(prefs.edit().putBoolean(HOVER, false).commit(), "test preference commit failed");
                        helper[0].dispose();
                    } catch (Throwable error) { failure[0] = error; }
                    finally { done.countDown(); }
                }, "DesktopGestureDispose");
                disposer.start();
                try { check(done.await(3, TimeUnit.SECONDS), "background dispose stalled"); }
                catch (InterruptedException error) { Thread.currentThread().interrupt(); throw new AssertionError(error); }
                if (failure[0] != null) throw new AssertionError("background dispose failed", failure[0]);
            });
            drain(main);
            sync(main, () -> {
                rects(views[0], 50, "dispose did not restore first View");
                rects(views[1], 100, "dispose did not restore second View");
                for (int i = 0; i < views.length; i++) disposedWrites[i] = views[i].writes;
                prefs.edit().putBoolean(HOVER, true).apply();
            });
            drain(main);
            sync(main, () -> {
                for (int i = 0; i < views.length; i++) {
                    check(views[i].writes == disposedWrites[i], "disposed helper retained pending refresh/listener");
                    List<Rect> request = request(70 + i);
                    check(helper[0].rewrite(views[i], request) == request, "disposed helper changed a new OEM request");
                }
            });
        } finally {
            sync(main, () -> {
                if (helper[0] != null) helper[0].dispose();
                for (GestureView view : views) if (view != null) view.hook = null;
                if (empty[0] != null) empty[0].hook = null;
                prefs.edit().clear().apply();
            });
        }
        System.out.println("PASS: desktop exclusions default-off, dependency gates, live toggles, deep copy, re-entry, View isolation, owner-thread refresh, detach and dispose");
    }
}
