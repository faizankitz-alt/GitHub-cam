package com.kezmo.home;

import android.graphics.Typeface;

/** A theme is only data, so adding one never touches the home screen code. */
final class Theme {
    static final int FLAT = 0, GLASS = 1, SOFT = 2, NEON = 3, DOTS = 4, PIXEL = 5, DEPTH = 6;
    static final int SQUIRCLE = 0, CIRCLE = 1, ROUNDED = 2, SQUARE = 3, ORIGINAL = 4;
    static final String[] SHAPES = {"Squircle", "Gol", "Rounded", "Chaukor", "Original"};
    static final int NO_TINT = 0, MONO = 1, DUO = 2;
    static final String[] FONTS = {"sans-serif", "sans-serif-light", "sans-serif-medium",
            "sans-serif-condensed", "serif", "monospace", "casual", "cursive"};
    static final String[] FONT_NAMES = {"Normal", "Patla", "Mota", "Tang", "Serif", "Mono", "Casual", "Handwriting"};

    String id, name, note, font;
    int bg1, bg2, bg3, panel, stroke, accent, text, radius, material, shape, tint, art;

    private static Theme make(int art, String id, String name, String note, int bg1, int bg2, int bg3, int panel,
                              int stroke, int accent, int text, int radius, int material, int shape, int tint,
                              String font) {
        Theme t = new Theme();
        t.art = art;
        t.id = id;
        t.name = name;
        t.note = note;
        t.bg1 = bg1;
        t.bg2 = bg2;
        t.bg3 = bg3;
        t.panel = panel;
        t.stroke = stroke;
        t.accent = accent;
        t.text = text;
        t.radius = radius;
        t.material = material;
        t.shape = shape;
        t.tint = tint;
        t.font = font;
        return t;
    }

    /** Fresh objects every call, so per-theme edits never change the originals. */
    static Theme[] all() {
        return new Theme[]{
                make(0, "glass", "Fluid Glass", "Liquid glass jaisa look", 0xFF1B2A6B, 0xFF6C2A8F, 0xFF22C1C3,
                        0x38FFFFFF, 0x80FFFFFF, 0xFF7FE7FF, 0xFFFFFFFF, 28, GLASS, SQUIRCLE, NO_TINT, "sans-serif"),
                make(1, "dots", "Dot Matrix", "Kaala-safed, dots wala", 0xFF000000, 0xFF101010, 0xFF3A3A3A,
                        0xF0161616, 0xFF5A5A5A, 0xFFFF3B30, 0xFFF2F2F2, 24, DOTS, CIRCLE, MONO, "monospace"),
                make(2, "soft", "Material Soft", "Saaf, halke rang", 0xFFDCE7FF, 0xFFF6E9FF, 0xFF9DB8F5,
                        0xF2FFFFFF, 0x22000000, 0xFF3F6FD9, 0xFF1B1F2A, 26, SOFT, CIRCLE, NO_TINT, "sans-serif"),
                make(3, "comfort", "Large Comfort", "Bade icon, padhne me aasan", 0xFF0F2027, 0xFF2C5364,
                        0xFF3A7BA5, 0xD010161C, 0x33FFFFFF, 0xFF4DA3FF, 0xFFFFFFFF, 30, FLAT, SQUIRCLE, NO_TINT,
                        "sans-serif-medium"),
                make(4, "neon", "Neon Grid", "Cyberpunk neon", 0xFF07001A, 0xFF25003D, 0xFFFF2BD6, 0xCC0B0620,
                        0xFF00F0FF, 0xFF00F0FF, 0xFFE8FBFF, 10, NEON, ROUNDED, DUO, "sans-serif-condensed"),
                make(5, "retro", "Retro Terminal", "Purana computer", 0xFF030C06, 0xFF08200F, 0xFF1F6B35,
                        0xE6061509, 0xFF39FF6A, 0xFF39FF6A, 0xFFB6FFC6, 0, PIXEL, SQUARE, DUO, "monospace"),
                make(6, "pastel", "Pastel Paper", "Narm pastel rang", 0xFFFFF1E6, 0xFFE8F6F0, 0xFFFFB5C8,
                        0xF0FFFDF8, 0x30E8719A, 0xFFD9578A, 0xFF4A3F55, 22, SOFT, ROUNDED, NO_TINT, "casual"),
                make(7, "depth", "Depth Glass", "3D glass, gehrai wala", 0xFF0B1020, 0xFF1F2A4D, 0xFF5B7CFF,
                        0x4DFFFFFF, 0x99FFFFFF, 0xFF9DB4FF, 0xFFFFFFFF, 24, DEPTH, SQUIRCLE, NO_TINT, "sans-serif"),
                make(8, "black", "Pure Black", "Sabse halka, battery bachaye", 0xFF000000, 0xFF000000, 0xFF000000,
                        0xFF121212, 0xFF2A2A2A, 0xFFFFFFFF, 0xFFEDEDED, 18, FLAT, ROUNDED, NO_TINT,
                        "sans-serif-light")
        };
    }

    static Theme byId(String id) {
        Theme[] list = all();
        for (Theme t : list) if (t.id.equals(id)) return t;
        return list[0];
    }

    boolean lightLook() {
        return U.light(bg1);
    }

    Typeface face() {
        return Typeface.create(font, Typeface.NORMAL);
    }

    Typeface bold() {
        return Typeface.create(font, Typeface.BOLD);
    }
}
