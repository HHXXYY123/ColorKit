package com.colorkit.module;

/** Host-side behavior tests for the replacement hold recognizer (no Android runtime). */
public final class SidebarHoldStateTest {
    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }
    public static void main(String[] args) {
        SidebarHoldState state = new SidebarHoldState(30f);
        state.down(10,1,true,400);
        check(!state.fire(true,true),"DOWN alone never fires");
        state.down(10,1,true,400);
        check(state.move(10,1,1,false,100,200)==-1,"OEM threshold required");
        check(!state.fire(false,true),"unqualified hold does not fire");
        check(state.move(10,1,1,true,100,200)==400,"qualified MOVE starts configured hold");
        check(state.move(10,1,1,true,115,220)==0,"jitter keeps timer");
        check(state.move(10,1,1,true,131,200)==400,"movement restarts timer");
        check(state.move(99,1,1,true,400,200)==0,"foreign stream preserves timer");
        check(state.fire(true,true),"stationary hold fires");
        check(!state.fire(true,true),"fires once");
        check(state.consumes(10,1),"owned tail consumed");
        check(!state.consumes(99,1),"foreign UP unowned");
        state.end(99,1);
        check(state.consumes(10,1),"foreign end preserves ownership");
        state.end(10,1);
        check(state.consumes(10,1),"duplicate terminal consumed");
        state.down(11,1,true,1);
        check(!state.consumes(11,1),"new DOWN releases ownership");
        check(state.move(11,1,1,true,100,200)==100,"lower clamp");
        state.end(11,1);
        check(!state.fire(true,true),"UP cancels hold");
        state.down(12,1,true,9999);
        check(state.move(12,1,1,true,100,200)==3000,"upper clamp");
        check(!state.fire(true,false),"live disable cancels hold");
        state.down(13,1,true,400);
        check(state.move(13,1,2,true,100,200)==-1,"multitouch cancels");
        check(state.move(13,1,1,true,100,200)==-1,"multitouch cannot rearm");
        state.down(14,1,false,400);
        check(state.move(14,1,1,true,100,200)==-1,"disabled never arms");
        check(!state.fire(true,true),"disabled never fires");
        check(!state.matches(14,2),"device identity bound");
        System.out.println("PASS: replacement hold recognizer behavior matrix");
    }
}
