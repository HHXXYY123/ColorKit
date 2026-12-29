package com.colorkit.module;

import android.graphics.Rect;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

/** Complete, non-mixed OEM panel signatures. Never guess obfuscated methods by type alone. */
record SidebarPanelBindings(Method layout, Method change, Method getSide, Method setSide, boolean renamed) {
    // PLK110 ColorOS 17.0.2.301, built-in SmartSideBar 17.13.0 (170013000).
    private static final String VERIFIED_OTA = "B.194f021_de6958_de6956";

    static SidebarPanelBindings resolve(Class<?> panel, Class<?> state, String incremental)
            throws NoSuchMethodException {
        Method getSide = member(panel, "getMIsLeft", boolean.class);
        Class<?>[] sourceArgs = {Rect.class, Integer.class, Float.class, Integer.class, Float.class};
        try {
            return new SidebarPanelBindings(member(panel, "updateFloatBarRect", void.class, sourceArgs),
                member(panel, "changeState", void.class, state), getSide,
                member(panel, "updatePanelLeftOrRight", void.class, boolean.class), false);
        } catch (NoSuchMethodException legacy) {
            if (!VERIFIED_OTA.equals(incremental)) throw legacy;
            return new SidebarPanelBindings(member(panel, "l0", void.class, sourceArgs),
                member(panel, "S", void.class, state), getSide,
                member(panel, "setMIsLeft", void.class, boolean.class), true);
        }
    }

    private static Method member(Class<?> owner, String name, Class<?> result, Class<?>... args)
            throws NoSuchMethodException {
        Method method = owner.getDeclaredMethod(name, args);
        if (method.getReturnType() != result || Modifier.isStatic(method.getModifiers())
                || !Modifier.isPublic(method.getModifiers())) {
            throw new NoSuchMethodException("Unexpected panel member: " + method);
        }
        return method;
    }
}
