package com.strenthphone.render;

/** NativeImage stores ABGR in 1.21.1, while Java images use ARGB. */
public final class Pixels {
    private Pixels() {
    }

    /** Converts ARGB to ABGR and back again. */
    public static int swapRedBlue(int color) {
        return (color & 0xFF00FF00) | ((color & 0x00FF0000) >>> 16) | ((color & 0x000000FF) << 16);
    }
}
