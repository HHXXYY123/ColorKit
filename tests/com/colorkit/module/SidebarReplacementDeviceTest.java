package com.colorkit.module;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Rect;
import android.os.Binder;
import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.Parcel;
import android.os.SystemClock;
import android.util.DisplayMetrics;
import android.view.MotionEvent;
import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/** Real Android Loopers and Binder, isolated from SystemUI and the OEM panel. */
public final class SidebarReplacementDeviceTest {
    static void check(boolean ok, String message) { if (!ok) throw new AssertionError(message); }
    static void sync(Handler handler, Runnable task) throws Exception {
        Throwable[] failure = {null};
        CountDownLatch done = new CountDownLatch(1);
        handler.post(() -> { try { task.run(); } catch (Throwable error) { failure[0] = error; } finally { done.countDown(); } });
        check(done.await(5, TimeUnit.SECONDS), "gesture Looper stalled");
        if (failure[0] != null) throw new AssertionError("gesture-thread assertion", failure[0]);
    }
    public static final class Detector {
        public Context mContext;
        public boolean mAllowGesture, mThresholdCrossed, mIsOnLeftEdge;
        final Looper owner;
        final Map<String,Object> values;
        volatile int cancels;
        Detector(Context context, Looper owner, Map<String,Object> values) {
            mContext=context; this.owner=owner; this.values=values;
        }
        public void onMotionEventImpl(MotionEvent event, Map<?,?> extra) {
            check(Looper.myLooper()==owner, "OEM cancel ran on wrong Looper");
            if (event.getActionMasked()==MotionEvent.ACTION_DOWN) { mAllowGesture=true; mThresholdCrossed=false; }
            if (event.getActionMasked()==MotionEvent.ACTION_MOVE) mThresholdCrossed=true;
            if (event.getActionMasked()==MotionEvent.ACTION_CANCEL) {
                cancels++; mAllowGesture=false; mThresholdCrossed=false;
                // Prevent this isolated test from starting a real privileged OEM service.
                values.put(SidebarGestureHook.KEY_ENABLED,false);
            }
        }
    }
    public static final class Panel {
        boolean left;
        int changes;
        public boolean getMIsLeft() { return left; }
        public void updatePanelLeftOrRight(boolean value) { left=value; changes++; }
    }

    private static void checkPanelDirection(Bundle request, boolean left) throws Exception {
        Panel panel = new Panel();
        panel.left = !left;
        java.util.List<Boolean> notifiedSides = new java.util.ArrayList<>();
        SidebarPanelSideHook hook = new SidebarPanelSideHook(Panel.class.getMethod("getMIsLeft"),
            Panel.class.getMethod("updatePanelLeftOrRight", boolean.class),
            view -> notifiedSides.add(((Panel) view).left), System.out::println);
        Rect origin = request.getParcelable("showRect", Rect.class);
        Bundle stock = new Bundle(request);
        stock.remove(SidebarPanelSideHook.SIDE_KEY);
        hook.capture(stock);
        hook.apply(panel, origin);
        check(panel.left != left && panel.changes == 0, "unmarked OEM request changed panel side");

        Bundle close = new Bundle(request);
        close.putBoolean("showState", false);
        hook.capture(close);
        hook.apply(panel, origin);
        check(panel.changes == 0, "a close request was interpreted as an open");

        hook.capture(request);
        hook.apply(panel, new Rect(origin));
        check(panel.changes == 0, "an unrelated equal rectangle inherited the side");
        hook.apply(panel, request.getParcelable("showRect", Rect.class));
        check(panel.left == left && panel.changes == 1, "marked panel did not follow the gesture");
        Panel replacement = new Panel();
        hook.restore(replacement);
        check(replacement.changes == 0, "panel reset leaked into a replacement view");
        hook.restore(panel);
        check(panel.left != left && panel.changes == 2, "panel did not return to system side after closing");
        hook.apply(panel, origin);
        check(panel.changes == 2, "the same marked request was applied twice");

        hook.capture(request);
        hook.apply(panel, origin);
        panel.left = !left; // Model OEM updating position after this request.
        hook.restore(panel);
        check(panel.changes == 3, "restore overwrote an intervening OEM update");
        check(notifiedSides.equals(java.util.List.of(left, !left, left)),
            "side-change effects did not follow actual writes/restoration: " + notifiedSides);
    }

    private static boolean event(SidebarGestureHook hook, Detector detector, long down, int action, float x)
            throws Exception {
        MotionEvent event=MotionEvent.obtain(down,SystemClock.uptimeMillis(),action,x,1600,0);
        try {
            SidebarGestureHook.Session session=hook.session(detector);
            SidebarGestureHook.Session previous=hook.enter(session);
            try {
                boolean consumed=hook.beforeMotion(session,event);
                if (!consumed) {
                    detector.onMotionEventImpl(event,Map.of());
                    hook.afterMotion(session,event,new Object[]{event,Map.of()});
                }
                return consumed;
            } finally { hook.leave(previous); }
        } finally { event.recycle(); }
    }
    public static void run(Context context) throws Exception {
        HandlerThread thread=new HandlerThread("ReplacementGestureOwner"); thread.start();
        Handler handler=new Handler(thread.getLooper());
        try {
            Map<String,Object> values=new ConcurrentHashMap<>();
            values.put(SidebarGestureHook.KEY_ENABLED,true); values.put(SidebarGestureHook.KEY_DWELL,100);
            SharedPreferences prefs=(SharedPreferences)Proxy.newProxyInstance(SidebarReplacementDeviceTest.class.getClassLoader(),
                new Class<?>[]{SharedPreferences.class},(o,m,a)->values.getOrDefault(a[0],a[1]));
            SidebarGestureHook hook=new SidebarGestureHook(prefs,Detector.class,
                Detector.class.getMethod("onMotionEventImpl",MotionEvent.class,Map.class),System.out::println);
            Detector detector=new Detector(context,thread.getLooper(),values);
            for (boolean left:new boolean[]{true,false}) {
                values.put(SidebarGestureHook.KEY_ENABLED,true); detector.mIsOnLeftEdge=left;
                long down=SystemClock.uptimeMillis(); int before=detector.cancels;
                sync(handler,()->{try { check(!event(hook,detector,down,0,left?5:1260),"DOWN swallowed"); }
                    catch(Exception e){throw new RuntimeException(e);} });
                Thread.sleep(160);
                check(detector.cancels==before,"DOWN-only touch fired without a system back MOVE");
                sync(handler,()->{try { event(hook,detector,down,2,left?350:900); }
                    catch(Exception e){throw new RuntimeException(e);} });
                Thread.sleep(200);
                check(detector.cancels==before+1,"qualified hold did not cancel OEM exactly once on side="+left);
                sync(handler,()->{try {
                    check(event(hook,detector,down,1,800),"owned UP leaked");
                    check(event(hook,detector,down,1,800),"duplicate owned UP leaked");
                    values.put(SidebarGestureHook.KEY_ENABLED,true);
                    check(!event(hook,detector,down+1,0,left?5:1260),"replacement DOWN swallowed");
                    event(hook,detector,down+1,2,700);
                    event(hook,detector,down+1,3,700);
                } catch(Exception e){throw new RuntimeException(e);} });
                Thread.sleep(160);
                check(detector.cancels==before+2,"cancelled pending timer fired late");
            }
            values.put(SidebarGestureHook.KEY_ENABLED,true);
            int beforeFast=detector.cancels;
            long fast=SystemClock.uptimeMillis();
            sync(handler,()->{try {
                event(hook,detector,fast,0,5);
                event(hook,detector,fast,2,350);
                check(!event(hook,detector,fast,1,350),"fast normal back was swallowed");
            } catch(Exception e){throw new RuntimeException(e);} });
            Thread.sleep(160);
            check(detector.cancels==beforeFast,"fast back left a live hold timer");
            // Binder payloads are real Parcels, not source-string assertions.
            DisplayMetrics metrics=new DisplayMetrics(); metrics.widthPixels=1272; metrics.heightPixels=2772; metrics.density=3f;
            for (boolean left:new boolean[]{true,false}) {
                Bundle bundle=SystemSidebarClient.showBundle(metrics,left,1600);
                Rect rect=bundle.getParcelable("showRect",Rect.class);
                check(left?rect.left==0:rect.right==1272,"wrong origin side");
                check(rect.width()==24 && rect.height()==144,"donor origin geometry changed");
                String descriptor="com.oplus.smartsidebar.aidl.ISideBarUiServiceHandler";
                Binder service=new Binder(){
                    {attachInterface(null,descriptor);}
                    @Override protected boolean onTransact(int code,Parcel data,Parcel reply,int flags) {
                        check(code==2,"wrong service transaction"); data.enforceInterface(descriptor);
                        Bundle got=data.readTypedObject(Bundle.CREATOR);
                        check(got.getBoolean("showState"),"not a show request");
                        check(rect.equals(got.getParcelable("showRect",Rect.class)),"origin lost in Parcel");
                        check(got.getInt("com.colorkit.module.PANEL_SIDE_V1", 0)==(left ? 1 : 2),
                            "ColorKit request lost explicit panel side in Parcel");
                        try { checkPanelDirection(got, left); }
                        catch (Exception error) { throw new AssertionError("panel direction policy", error); }
                        reply.writeNoException(); return true;
                    }
                };
                SystemSidebarClient.transactShow(service,bundle);
            }
            Binder oldService=new Binder(){
                {attachInterface(null,"com.oplus.smartsidebar.aidl.IUiProcessHandler");}
                @Override protected boolean onTransact(int code,Parcel data,Parcel reply,int flags) {
                    check(code==5,"wrong older service transaction");
                    data.enforceInterface("com.oplus.smartsidebar.aidl.IUiProcessHandler");
                    check(data.readFloat()==0f && data.readInt()==1 && "PANEL_SHOW_STATE".equals(data.readString()),"wrong legacy protocol");
                    reply.writeNoException(); return true;
                }
            };
            SystemSidebarClient.transactShow(oldService,new Bundle());
            boolean rejected=false;
            try { SystemSidebarClient.transactShow(new Binder(),new Bundle()); }
            catch(Exception unsupported) { rejected=true; }
            check(rejected,"unknown Binder descriptor accepted");
        } finally { thread.quitSafely(); thread.join(2000); }
        System.out.println("PASS: replacement OEM-first hold, owner-Looper CANCEL, both edges, consumed terminals, Binder protocols");
    }
}
