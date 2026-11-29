package com.kezmo.home;

import android.content.Context;
import android.widget.Toast;

/** Small helpers. */
final class U {
    static int dp(Context c, float v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }

    static float sp(Context c, float v) {
        return v * c.getResources().getDisplayMetrics().scaledDensity;
    }

    static int alpha(int color, int a) {
        return (color & 0x00FFFFFF) | (a << 24);
    }

    /** Paints colour "top" (with its alpha) over an opaque colour. */
    static int over(int top, int bottom) {
        int a = top >>> 24;
        int r = (((top >> 16) & 255) * a + ((bottom >> 16) & 255) * (255 - a)) / 255;
        int g = (((top >> 8) & 255) * a + ((bottom >> 8) & 255) * (255 - a)) / 255;
        int b = ((top & 255) * a + (bottom & 255) * (255 - a)) / 255;
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    static boolean light(int color) {
        return ((color >> 16) & 255) * 0.299f + ((color >> 8) & 255) * 0.587f + (color & 255) * 0.114f > 160;
    }

    /** True when a theme's panels are light, so white-on-panel text would not be readable. */
    static boolean lightPanel(Theme t) {
        return light(over(t.panel, t.bg1));
    }

    static float clamp(float v, float min, float max) {
        return Math.max(min, Math.min(max, v));
    }

    static int clamp(int v, int min, int max) {
        return Math.max(min, Math.min(max, v));
    }

    static void toast(Context c, String text) {
        Toast.makeText(c, text, Toast.LENGTH_SHORT).show();
    }
}
