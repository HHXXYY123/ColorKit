package com.colorkit.module;

import android.app.Instrumentation;
import android.os.Bundle;

/** Test APK only; no debug broadcast or restart bypass in the production app. */
public final class SideBarInstrumentation extends Instrumentation {
    private Bundle arguments;
    @Override public void onCreate(Bundle args) { arguments=args; super.onCreate(args); start(); }
    @Override public void onStart() {
        if (arguments != null && Boolean.parseBoolean(arguments.getString("capture_gestures"))) {
            captureGestures();
            return;
        }
        Bundle result = new Bundle();
        try {
            SidebarPanelBindingsTest.main(new String[0]);
            SidebarHoldStateTest.main(new String[0]);
            SidebarReplacementDeviceTest.run(getTargetContext());
            DesktopGestureDeviceTest.run(getTargetContext());
            result.putString("stream", "PASS: replacement OEM-first hold, owner-Looper CANCEL, both edges, consumed terminals, Binder protocols; desktop/Shelf exclusion restore");
            finishSafely(-1, result);
        } catch (Throwable error) {
            result.putString("stream", "FAIL: " + android.util.Log.getStackTraceString(error));
            finishSafely(0, result);
        }
    }
    private void captureGestures() {
        Bundle result = new Bundle();
        try {
            boolean home = Boolean.parseBoolean(arguments.getString("capture_home"));
            android.content.Intent page = new android.content.Intent(getTargetContext(), SettingsActivity.class);
            page.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
            getTargetContext().startActivity(page);
            android.os.SystemClock.sleep(1200);
            java.io.File directory = new java.io.File(getTargetContext().getExternalFilesDir(null), "gesture-capture/" + arguments.getString("capture_id", "default"));
            if (!directory.isDirectory() && !directory.mkdirs()) throw new java.io.IOException("capture directory");
            boolean verifySide = Boolean.parseBoolean(arguments.getString("verify_sidebar_side"));
            android.app.UiAutomation automation = getUiAutomation(verifySide ? 0 : android.app.UiAutomation.FLAG_DONT_USE_ACCESSIBILITY);
            android.util.Log.e("ColorKit", "automation=" + automation);
            if (automation == null) throw new IllegalStateException("UiAutomation unavailable");
            if (verifySide) {
                android.accessibilityservice.AccessibilityServiceInfo info = automation.getServiceInfo();
                info.flags |= android.accessibilityservice.AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS;
                automation.setServiceInfo(info);
            }
            if (home) {
                android.content.Intent launcher = new android.content.Intent(android.content.Intent.ACTION_MAIN)
                    .addCategory(android.content.Intent.CATEGORY_HOME).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
                getTargetContext().startActivity(launcher);
                android.os.SystemClock.sleep(1000);
            }
            boolean returnToEdge = Boolean.parseBoolean(arguments.getString("return_to_edge"));
            boolean left = Boolean.parseBoolean(arguments.getString("left"));
            android.util.DisplayMetrics metrics = getTargetContext().getResources().getDisplayMetrics();
            float startX = left ? 8 : metrics.widthPixels - 8;
            float stepX = (left ? 1 : -1) * metrics.widthPixels * 0.33f / 12f;
            float y = metrics.heightPixels * 0.61f;
            int hold = Integer.parseInt(arguments.getString("hold_ms", "750"));
            for (int round = 1; round <= 2; round++) {
                long down = android.os.SystemClock.uptimeMillis();
                inject(automation, down, android.view.MotionEvent.ACTION_DOWN, startX, y);
                for (int step = 1; step <= 12; step++) {
                    android.os.SystemClock.sleep(16);
                    inject(automation, down, android.view.MotionEvent.ACTION_MOVE, startX + step * stepX, y);
                }
                int early = Integer.parseInt(arguments.getString("early_ms", "0"));
                if (early > 0) {
                    android.os.SystemClock.sleep(early);
                    capture(automation, new java.io.File(directory, "round-" + round + "-early.png"));
                }
                android.os.SystemClock.sleep(Math.max(0, hold - early));
                capture(automation, new java.io.File(directory, "round-" + round + "-hold.png"));
                float endX = startX + 12 * stepX;
                if (returnToEdge) {
                    for (int step = 11; step >= 0; step--) {
                        android.os.SystemClock.sleep(16);
                        inject(automation, down, android.view.MotionEvent.ACTION_MOVE, startX + step * stepX, y);
                    }
                    android.os.SystemClock.sleep(300);
                    capture(automation, new java.io.File(directory, "round-" + round + "-returned.png"));
                    endX = startX;
                }
                inject(automation, down, android.view.MotionEvent.ACTION_UP, endX, y);
                android.os.SystemClock.sleep(700);
                if (verifySide) verifyPanelSide(automation, left, metrics.widthPixels);
                capture(automation, new java.io.File(directory, "round-" + round + "-released.png"));
                sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK);
                android.os.SystemClock.sleep(500);
            }
            result.putString("stream", "CAPTURE_COMPLETE: " + directory);
            finishSafely(-1, result);
        } catch (Throwable error) {
            result.putString("stream", "FAIL: " + android.util.Log.getStackTraceString(error));
            android.util.Log.e("ColorKit", "capture failed", error);
            finishSafely(0, result);
        }
    }
    private void verifyPanelSide(android.app.UiAutomation automation, boolean left, int width) {
        long until = android.os.SystemClock.uptimeMillis() + 2000;
        while (android.os.SystemClock.uptimeMillis() < until) {
            android.view.accessibility.AccessibilityNodeInfo root = automation.getRootInActiveWindow();
            if (root != null) {
                for (android.view.accessibility.AccessibilityNodeInfo node : root.findAccessibilityNodeInfosByViewId(
                        "com.coloros.smartsidebar:id/user_list")) {
                    android.graphics.Rect bounds = new android.graphics.Rect();
                    node.getBoundsInScreen(bounds);
                    if (node.isVisibleToUser() && !bounds.isEmpty()) {
                        if (left ? bounds.right > width / 2 : bounds.left < width / 2) {
                            throw new AssertionError("OEM panel wrong side, expected left=" + left + " bounds=" + bounds);
                        }
                        Bundle status = new Bundle();
                        status.putString("stream", "PANEL_SIDE_OK left=" + left + " bounds=" + bounds + "\n");
                        sendStatus(0, status);
                        return;
                    }
                }
            }
            android.os.SystemClock.sleep(125);
        }
        throw new AssertionError("OEM sidebar list not visible after release");
    }

    private void finishSafely(int code, Bundle result) {
        long deadline = android.os.SystemClock.uptimeMillis() + 15000;
        while (true) {
            try {
                finish(code, result);
                return;
            } catch (IllegalStateException error) {
                String message = String.valueOf(error.getMessage());
                if (!message.contains("Cannot call disconnect() while connecting")) throw error;
                if (android.os.SystemClock.uptimeMillis() >= deadline) throw error;
                android.os.SystemClock.sleep(250);
            }
        }
    }
    private static void inject(android.app.UiAutomation automation, long down, int action, float x, float y) {
        android.view.MotionEvent event = android.view.MotionEvent.obtain(down, android.os.SystemClock.uptimeMillis(), action, x, y, 0);
        event.setSource(android.view.InputDevice.SOURCE_TOUCHSCREEN);
        try {
            if (!automation.injectInputEvent(event, true)) throw new AssertionError("input injection failed");
        } finally { event.recycle(); }
    }
    private static void capture(android.app.UiAutomation automation, java.io.File file) throws java.io.IOException {
        android.graphics.Bitmap image = automation.takeScreenshot();
        if (image == null) throw new java.io.IOException("screenshot unavailable");
        try (java.io.FileOutputStream output = new java.io.FileOutputStream(file)) {
            if (!image.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, output)) throw new java.io.IOException("PNG compression failed");
        } finally { image.recycle(); }
    }
}
