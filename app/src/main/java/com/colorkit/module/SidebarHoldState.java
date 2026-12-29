package com.colorkit.module;

/**
 * Replacement hold recognizer, derived from the observed AstraFlow o30/to4 sequence.
 * The OEM owns edge hit-testing and back eligibility. We only time a qualified MOVE.
 * All calls belong to one detector's gesture Looper; no static/global touch state.
 */
final class SidebarHoldState {
    private final float slop;
    private long downTime = Long.MIN_VALUE;
    private int device;
    private long delay;
    private boolean enabled;
    private boolean pending;
    private boolean owned;
    private float anchorX, anchorY;

    SidebarHoldState(float slop) { this.slop = slop; }

    void down(long time, int id, boolean active, long dwell) {
        downTime = time;
        device = id;
        enabled = active;
        delay = Math.max(100L, Math.min(3000L, dwell));
        pending = false;
        owned = false;
    }

    boolean matches(long time, int id) { return downTime == time && device == id; }

    /** -1 cancels a pending timer, 0 keeps it, positive values replace it. */
    long move(long time, int id, int pointers, boolean systemBackReady, float x, float y) {
        if (!matches(time, id) || owned) return 0;
        if (!enabled || pointers != 1 || !systemBackReady) {
            pending = false;
            if (pointers != 1) enabled = false;
            return -1;
        }
        if (!pending || Math.abs(x - anchorX) > slop || Math.abs(y - anchorY) > slop) {
            pending = true;
            anchorX = x;
            anchorY = y;
            return delay;
        }
        return 0;
    }

    boolean fire(boolean systemBackReady, boolean featureStillEnabled) {
        if (!enabled || !pending || owned || !systemBackReady || !featureStillEnabled) {
            pending = false;
            return false;
        }
        pending = false;
        owned = true;
        return true;
    }

    boolean consumes(long time, int id) { return owned && matches(time, id); }

    /** Retain ownership through terminal duplicates; only the next DOWN releases it. */
    void end(long time, int id) {
        if (!matches(time, id)) return;
        pending = false;
        enabled = false;
    }
}
