package com.colorkit.module;

final class CurvePolicy {
    private CurvePolicy() {}
    static int mediaCornerType(int curve) { return curve == 1 ? 2 : 1; }
    static float shaderWeight(int curve) { return curve == 1 ? 3f : 1f; }
    static Float pathWeight(int curve) { return curve == 1 ? Float.valueOf(3f) : null; }
    /** Slider blur drawables: null radius weight means plain arcs; 3 = G2 continuous curvature. */
    static float sliderWeight(int curve) { return curve == 1 ? 3f : 0f; }
}
