package com.kezmo.home;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.widget.FrameLayout;

/** How panels (widgets, dock, folders) look in each theme. */
final class Draw {
    /** What the panels need to know about the current appearance. */
    static final class Look {
        Theme t = Theme.byId("glass");
        boolean blur, reflect, glow;
        Bitmap blurred;
        int screenW = 1, screenH = 1;
        float light;
    }

    static final class Panel extends FrameLayout {
        private final Look look;
        int style;
        private final int[] at = new int[2];

        Panel(Context c, Look look, int style) {
            super(c);
            this.look = look;
            this.style = style;
            setWillNotDraw(false);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            getLocationInWindow(at);
            panel(canvas, 0, 0, getWidth(), getHeight(), look, style, at[0], at[1],
                    getResources().getDisplayMetrics().density);
        }
    }

    /**
     * Draws one panel. "winX/winY" is where the canvas origin sits on screen, so blurred glass lines up
     * with the wallpaper behind it. Style 0 follows the theme, 1 is solid, 2 is invisible.
     */
    static void panel(Canvas c, float left, float top, float right, float bottom, Look l, int style,
                      float winX, float winY, float d) {
        if (style == 2) return;
        Theme t = l.t;
        float pad = (t.material == Theme.SOFT || t.material == Theme.DEPTH || t.material == Theme.NEON)
                ? 4 * d : d;
        RectF r = new RectF(left + pad, top + pad, right - pad, bottom - pad);
        if (r.width() <= 0 || r.height() <= 0) return;
        float rad = Math.min(t.radius * d, Math.min(r.width(), r.height()) / 2);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        if (style == 1) {
            p.setColor(U.over(t.panel, t.bg2));
            c.drawRoundRect(r, rad, rad, p);
            return;
        }
        boolean glass = t.material == Theme.GLASS || t.material == Theme.DEPTH;
        if (t.material == Theme.SOFT) {
            p.setColor(0x24000000);
            c.drawRoundRect(new RectF(r.left, r.top + 2.5f * d, r.right, r.bottom + 2.5f * d), rad, rad, p);
        } else if (t.material == Theme.DEPTH) {
            for (int i = 3; i >= 1; i--) {
                p.setColor(0x1C000000);
                c.drawRoundRect(new RectF(r.left + i * d * 0.5f, r.top + i * d * 1.3f, r.right + i * d * 0.5f,
                        r.bottom + i * d * 1.3f), rad, rad, p);
            }
        }
        if (glass && l.blur && l.blurred != null) {
            BitmapShader shader = new BitmapShader(l.blurred, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            Matrix m = new Matrix();
            m.setScale(l.screenW / (float) l.blurred.getWidth(), l.screenH / (float) l.blurred.getHeight());
            m.postTranslate(-winX, -winY);
            shader.setLocalMatrix(m);
            p.setShader(shader);
            c.drawRoundRect(r, rad, rad, p);
            p.setShader(null);
        }
        if (t.material == Theme.DEPTH) {
            int a = t.panel >>> 24;
            p.setShader(new LinearGradient(0, r.top, 0, r.bottom, U.alpha(t.panel, Math.min(255, a + 30)),
                    U.alpha(t.panel, a / 3), Shader.TileMode.CLAMP));
            p.setColor(0xFF000000);
            c.drawRoundRect(r, rad, rad, p);
            p.setShader(null);
        } else {
            int color = t.panel;
            // without a blurred background, glass needs a little more tint to stay readable
            if (glass && (!l.blur || l.blurred == null)) color = U.alpha(color, Math.min(255, (color >>> 24) + 24));
            p.setColor(color);
            c.drawRoundRect(r, rad, rad, p);
        }
        if (glass && l.reflect) {
            float x = r.left + r.width() * (0.2f + 0.5f * l.light);
            p.setColor(0xFF000000);
            p.setShader(new LinearGradient(x, r.top, x + r.width() * 0.5f, r.top + r.height() * 0.75f,
                    new int[]{0x4DFFFFFF, 0x12FFFFFF, 0x00FFFFFF}, new float[]{0, 0.45f, 1},
                    Shader.TileMode.CLAMP));
            c.drawRoundRect(r, rad, rad, p);
            p.setShader(null);
        }
        p.setStyle(Paint.Style.STROKE);
        if (glass) {
            p.setStrokeWidth(1.2f * d);
            p.setColor(0xFF000000);
            p.setShader(new LinearGradient(r.left, r.top, r.right, r.bottom,
                    new int[]{t.stroke, U.alpha(t.stroke, 0x18), U.alpha(t.stroke, 0x60)}, null,
                    Shader.TileMode.CLAMP));
            c.drawRoundRect(r, rad, rad, p);
            p.setShader(null);
        } else if (t.material == Theme.NEON) {
            if (l.glow) {
                p.setStrokeWidth(7 * d);
                p.setColor(U.alpha(t.accent, 0x22));
                c.drawRoundRect(r, rad, rad, p);
                p.setStrokeWidth(4 * d);
                p.setColor(U.alpha(t.accent, 0x44));
                c.drawRoundRect(r, rad, rad, p);
            }
            p.setStrokeWidth(1.4f * d);
            p.setColor(t.accent);
            c.drawRoundRect(r, rad, rad, p);
        } else if (t.material == Theme.PIXEL) {
            p.setAntiAlias(false);
            p.setStrokeWidth(2 * d);
            p.setColor(t.accent);
            c.drawRect(r, p);
            p.setStrokeWidth(Math.max(1, d * 0.7f));
            p.setColor(U.alpha(t.accent, 0x60));
            c.drawRect(r.left + 4 * d, r.top + 4 * d, r.right - 4 * d, r.bottom - 4 * d, p);
        } else if (t.material != Theme.SOFT) {
            p.setStrokeWidth(d);
            p.setColor(t.stroke);
            c.drawRoundRect(r, rad, rad, p);
        }
        if (t.material == Theme.DOTS) {
            p.setStyle(Paint.Style.FILL);
            p.setColor(t.accent);
            c.drawCircle(r.right - Math.max(10 * d, rad * 0.6f), r.top + Math.max(10 * d, rad * 0.6f), 2.5f * d, p);
        }
    }
}
