package com.strenthphone.render;

/** Clamping with Minecraft's rules; its own float version is gone in 26.4. */
public final class Num {
    private Num() {
    }

    public static float clamp(float value, float min, float max) {
        return value < min ? min : Math.min(value, max);
    }

    public static double clamp(double value, double min, double max) {
        return value < min ? min : Math.min(value, max);
    }

    public static int clamp(int value, int min, int max) {
        return Math.min(Math.max(value, min), max);
    }
}
