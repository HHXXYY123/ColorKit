package com.colorkit.module;

public final class CurvePolicyTest {
    public static void main(String[] args) {
        check(CurvePolicy.mediaCornerType(0) == 1, "standard media shader must use RBox, not G2");
        check(CurvePolicy.mediaCornerType(1) == 2, "smooth media shader must use G2");
        // Material corner-type override was removed; only the live curve-policy APIs are tested.
        check(CurvePolicy.shaderWeight(0) == 1f, "standard shader weight");
        check(CurvePolicy.shaderWeight(1) == 3f, "smooth shader weight");
        check(CurvePolicy.pathWeight(0) == null, "standard path is addRoundRect");
        check(CurvePolicy.pathWeight(1) == 3f, "smooth path agrees with shader");
        check(CurvePolicy.sliderWeight(0) == 0f, "standard slider must fall back to plain arcs");
        check(CurvePolicy.sliderWeight(1) == 3f, "smooth slider must request G2, not arcs");
        System.out.println("PASS: standard/smooth path, material shader, media shader and slider weight agree");
    }
    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
