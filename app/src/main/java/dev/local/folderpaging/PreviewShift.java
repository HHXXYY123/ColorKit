package dev.local.folderpaging;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewTreeObserver;

// 只跟随本次原生开合，不改面板、标题、拖动坐标或单个图标的弹簧参数。
final class PreviewShift extends AnimatorListenerAdapter implements ViewTreeObserver.OnPreDrawListener,
        View.OnAttachStateChangeListener, Runnable {
    private final View panel, page;
    private final boolean opening;
    private ViewTreeObserver observer;
    private float last;
    private long start;
    PreviewShift(View panel, View page, boolean opening) {
        this.panel=panel; this.page=page; this.opening=opening;
    }
    @Override public void onAnimationStart(Animator a) {
        if (observer!=null || !panel.isAttachedToWindow() || page.getTranslationY()!=0f) return;
        ViewTreeObserver o=panel.getViewTreeObserver();
        if (!o.isAlive()) return;
        observer=o;
        panel.addOnAttachStateChangeListener(this);
        o.addOnPreDrawListener(this);
        panel.postDelayed(this,1800);
    }
    @Override public boolean onPreDraw() {
        if (observer==null) return true;
        if (page.getTranslationY()!=last || !panel.isAttachedToWindow()) { run(); return true; }
        long now=SystemClock.uptimeMillis();
        if (start==0) start=now;
        float dy=panel.getTranslationY();
        float scale=ValueAnimator.getDurationScale();
        if (!Float.isFinite(dy) || Math.abs(dy)>panel.getHeight()/2f || scale<=0f) { run(); return true; }
        float t=(now-start)/((opening?325f:215f)*scale);
        float shift=Motion.offset(dy,opening,t);
        if (shift!=last) {
            page.setTranslationY(shift); last=shift;
        }
        if (t<1 && (dy!=0 || now-start<70)) panel.postInvalidateOnAnimation();
        if ((opening && t>=1) || (now-start>90 && dy==0)) run();
        return true;
    }
    @Override public void onViewAttachedToWindow(View v) {}
    @Override public void onViewDetachedFromWindow(View v) { run(); }
    @Override public void onAnimationEnd(Animator a) { run(); }
    @Override public void onAnimationCancel(Animator a) { run(); }
    @Override public void run() {
        if (observer==null) return;
        ViewTreeObserver o=observer; observer=null;
        if (o.isAlive()) o.removeOnPreDrawListener(this);
        panel.removeOnAttachStateChangeListener(this); panel.removeCallbacks(this);
        if (last!=0f && page.getTranslationY()==last) page.setTranslationY(0f);
    }
}
