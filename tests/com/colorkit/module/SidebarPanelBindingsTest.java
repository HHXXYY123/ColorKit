package com.colorkit.module;

import android.graphics.Rect;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;

/** Same reflection signatures as the inspected sidebar APKs; no OEM code executes here. */
public final class SidebarPanelBindingsTest {
    private static final String OTA = "B.194f021_de6958_de6956";
    public enum State { FLOAT_BAR_SHOWING }

    public static final class Legacy {
        private boolean left;
        public void updateFloatBarRect(Rect a, Integer b, Float c, Integer d, Float e) {}
        public void changeState(State state) {}
        public boolean getMIsLeft() { return left; }
        public void updatePanelLeftOrRight(boolean left) { this.left = left; }
    }

    public static class Renamed {
        private boolean left;
        public void l0(Rect a, Integer b, Float c, Integer d, Float e) {}
        public void S(State state) {}
        public boolean getMIsLeft() { return left; }
        public void setMIsLeft(boolean left) { this.left = left; }
    }

    public static final class WrongSignature {
        public void l0(Rect a, int b, Float c, Integer d, Float e) {}
        public void S(State state) {}
        public boolean getMIsLeft() { return false; }
        public void setMIsLeft(boolean left) {}
    }

    public static void main(String[] ignored) throws Exception {
        Object legacy = resolve(Legacy.class, "older-build");
        check(legacy, "layout", "updateFloatBarRect");
        check(legacy, "change", "changeState");
        check(legacy, "setSide", "updatePanelLeftOrRight");

        Object renamed = resolve(Renamed.class, OTA);
        check(renamed, "layout", "l0");
        check(renamed, "change", "S");
        check(renamed, "setSide", "setMIsLeft");
        reject(Renamed.class, "unknown-build");
        reject(WrongSignature.class, OTA);
        System.out.println("PASS: legacy and verified OTA signatures; unknown and incomplete builds rejected");
    }

    private static Object resolve(Class<?> panel, String build) throws Exception {
        try {
            Class<?> bindings = Class.forName("com.colorkit.module.SidebarPanelBindings");
            return bindings.getDeclaredMethod("resolve", Class.class, Class.class, String.class)
                .invoke(null, panel, State.class, build);
        } catch (ClassNotFoundException missing) {
            throw new AssertionError("No compatible panel binding for SmartSideBar 17.13.0", missing);
        } catch (InvocationTargetException invoked) {
            if (invoked.getCause() instanceof Exception cause) throw cause;
            throw invoked;
        }
    }

    private static void check(Object bindings, String slot, String expected) throws Exception {
        Method method = (Method) bindings.getClass().getDeclaredMethod(slot).invoke(bindings);
        if (!expected.equals(method.getName())) throw new AssertionError(slot + ": " + method);
    }

    private static void reject(Class<?> panel, String build) throws Exception {
        try {
            resolve(panel, build);
        } catch (NoSuchMethodException expected) {
            return;
        }
        throw new AssertionError("Resolved unsupported panel: " + panel.getName() + "/" + build);
    }
}
