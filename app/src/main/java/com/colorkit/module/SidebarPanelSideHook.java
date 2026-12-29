package com.colorkit.module;

import android.graphics.Rect;
import android.os.Bundle;
import java.lang.ref.WeakReference;
import java.lang.reflect.Method;
import java.util.ArrayDeque;
import java.util.Iterator;
import java.util.function.Consumer;

/** Bridges one marked Binder request to the OEM panel's UI-thread layout. */
final class SidebarPanelSideHook {
    static final String PACKAGE = "com.coloros.smartsidebar";
    static final String SIDE_KEY = "com.colorkit.module.PANEL_SIDE_V1";
    static final int LEFT = 1, RIGHT = 2;
    private static final int MAX_PENDING = 8;
    private record Mark(WeakReference<Rect> rect, boolean left) {}

    private final ArrayDeque<Mark> pending = new ArrayDeque<>();
    private final Method getSide, setSide;
    private final Consumer<Object> afterUpdate;
    private final Consumer<String> log;
    // Panel state is UI-thread only. Do not retain a view across OEM rebuilds.
    private WeakReference<Object> activePanel;
    private boolean stockLeft, forcedLeft;

    SidebarPanelSideHook(Method getSide, Method setSide, Consumer<Object> afterUpdate, Consumer<String> log) {
        this.getSide = getSide;
        this.setSide = setSide;
        this.afterUpdate = afterUpdate;
        this.log = log;
    }

    void capture(Bundle request) {
        if (request == null || !request.getBoolean("showState", false)) return;
        int side = request.getInt(SIDE_KEY, 0);
        if (side != LEFT && side != RIGHT) return;
        Rect origin = request.getParcelable("showRect", Rect.class);
        if (origin == null || origin.isEmpty()) return;
        synchronized (pending) {
            pending.removeIf(mark -> {
                Rect rect = mark.rect().get();
                return rect == null || rect == origin;
            });
            if (pending.size() == MAX_PENDING) pending.removeFirst();
            pending.addLast(new Mark(new WeakReference<>(origin), side == LEFT));
        }
    }

    private Boolean take(Rect origin) {
        if (origin == null) return null;
        synchronized (pending) {
            for (Iterator<Mark> it = pending.iterator(); it.hasNext();) {
                Mark mark = it.next();
                Rect rect = mark.rect().get();
                if (rect == null || rect == origin) it.remove();
                if (rect == origin) return mark.left();
            }
            return null;
        }
    }

    void apply(Object panel, Rect origin) throws ReflectiveOperationException {
        Boolean requested = take(origin);
        if (requested == null) return;
        boolean current = (boolean) getSide.invoke(panel);
        boolean baseline = activePanel != null && activePanel.get() == panel && current == forcedLeft
            ? stockLeft : current;
        if (current != requested) setSide.invoke(panel, requested);
        activePanel = baseline == requested ? null : new WeakReference<>(panel);
        stockLeft = baseline;
        forcedLeft = requested;
        if (current != requested && afterUpdate != null) afterUpdate.accept(panel);
        log.accept("sb-side: applied left=" + requested + " stockLeft=" + baseline);
    }

    void restore(Object panel) throws ReflectiveOperationException {
        if (activePanel == null || activePanel.get() != panel) return;
        // If OEM moved the panel in the meantime, do not undo that change.
        if ((boolean) getSide.invoke(panel) == forcedLeft) {
            setSide.invoke(panel, stockLeft);
            activePanel = null;
            if (afterUpdate != null) afterUpdate.accept(panel);
            log.accept("sb-side: restored stockLeft=" + stockLeft);
        }
        activePanel = null;
    }
}
