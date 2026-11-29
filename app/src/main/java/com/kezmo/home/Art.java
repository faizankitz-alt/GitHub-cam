package com.kezmo.home;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.media.ExifInterface;
import android.net.Uri;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Random;

/** Wallpapers drawn in code (no image files, so the APK stays tiny), plus photo helpers. */
final class Art {
    /**
     * Draws a theme's wallpaper. "phase" moves it for the live wallpaper, "shift" is the parallax
     * offset in pixels; nearer shapes move more, which gives depth.
     */
    static void paint(Canvas c, int w, int h, Theme t, float phase, float shift) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
        p.setShader(new LinearGradient(0, 0, w * 0.35f, h, t.bg1, t.bg2, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, p);
        p.setShader(null);
        Random r = new Random(7);
        if (t.art == 0) {
            int[] colors = {t.bg3, 0xFFFF5FA2, t.accent, 0xFFFFB45F, 0xFF6D5BFF};
            float[][] at = {{0.15f, 0.18f, 0.55f}, {0.9f, 0.34f, 0.45f}, {0.2f, 0.62f, 0.5f},
                    {0.82f, 0.82f, 0.42f}, {0.55f, 0.04f, 0.3f}};
            for (int i = 0; i < at.length; i++) {
                float x = w * at[i][0] + (float) Math.sin(phase * 0.5f + i * 1.7f) * w * 0.08f
                        + shift * (0.3f + i * 0.15f);
                float y = h * at[i][1] + (float) Math.cos(phase * 0.4f + i) * h * 0.03f;
                blob(c, p, x, y, w * at[i][2], colors[i], 0xC0);
            }
        } else if (t.art == 1) {
            float gap = w / 18f;
            float cx = w * 0.62f + shift * 0.6f, cy = h * 0.3f, big = w * 0.3f;
            for (float y = gap / 2; y < h; y += gap) {
                for (float x = gap / 2 - gap; x < w + gap; x += gap) {
                    float px = x + (shift * 0.2f) % gap;
                    float d = (float) Math.hypot(px - cx, y - cy);
                    if (d < big) {
                        float wave = (float) Math.sin(phase * 2 - d / gap);
                        p.setColor(d < big * 0.3f ? t.accent : 0xFF8A8A8A);
                        c.drawCircle(px, y, gap * (0.2f + 0.05f * wave), p);
                    } else {
                        p.setColor(t.bg3);
                        c.drawCircle(px, y, gap * 0.07f, p);
                    }
                }
            }
        } else if (t.art == 2) {
            int[] colors = {0x669DB8F5, 0x66C7AEF5, 0x80A9D8E8, 0x99B9C8FF};
            for (int i = 0; i < colors.length; i++) {
                Path path = new Path();
                float base = h * (0.45f + i * 0.14f);
                path.moveTo(0, h);
                for (int s = 0; s <= 24; s++) {
                    float x = w * s / 24f;
                    float y = base + (float) Math.sin(s / 4.0 + i * 2 + phase * (0.4 + i * 0.1)
                            + shift * 0.004 * (i + 1)) * h * 0.035f;
                    path.lineTo(x, y);
                }
                path.lineTo(w, h);
                path.close();
                p.setColor(colors[i]);
                c.drawPath(path, p);
            }
            blob(c, p, w * 0.78f + shift * 0.2f, h * 0.18f, w * 0.4f, 0xFFFFFFFF, 0xD0);
        } else if (t.art == 3) {
            blob(c, p, w * 0.85f + shift * 0.5f, h * (0.2f + 0.02f * (float) Math.sin(phase)), w * 0.7f,
                    t.bg3, 0x90);
            blob(c, p, w * 0.05f + shift * 0.2f, h * 0.85f, w * 0.65f, t.accent, 0x50);
        } else if (t.art == 4) {
            float horizon = h * 0.62f;
            blob(c, p, w * 0.5f, horizon - w * 0.25f, w * 0.65f, t.bg3, 0x70);
            p.setShader(new LinearGradient(0, horizon - w * 0.55f, 0, horizon, 0xFFFFD319, t.bg3,
                    Shader.TileMode.CLAMP));
            c.save();
            c.clipRect(0, 0, w, horizon);
            c.drawCircle(w * 0.5f + shift * 0.15f, horizon - w * 0.22f, w * 0.28f, p);
            c.restore();
            p.setShader(null);
            p.setColor(t.bg1);
            for (int i = 1; i < 7; i++) {
                float y = horizon - w * 0.28f + i * w * 0.04f;
                c.drawRect(0, y, w, y + i * w * 0.0022f, p);
            }
            p.setStrokeWidth(Math.max(1, w / 400f));
            p.setColor(U.alpha(t.accent, 0xB0));
            c.drawLine(0, horizon, w, horizon, p);
            float move = (phase * 0.25f) % 1f;
            for (int i = 0; i < 12; i++) {
                float k = (i + move) / 12f;
                float y = horizon + (h - horizon) * k * k;
                c.drawLine(0, y, w, y, p);
            }
            for (int i = -9; i <= 9; i++) {
                c.drawLine(w * 0.5f + i * w * 0.05f, horizon, w * 0.5f + i * w * 0.32f + shift, h, p);
            }
            p.setColor(0xFFFFFFFF);
            for (int i = 0; i < 40; i++) {
                c.drawCircle(r.nextFloat() * w + shift * 0.1f, r.nextFloat() * horizon * 0.6f, w / 500f, p);
            }
        } else if (t.art == 5) {
            float block = w / 40f;
            p.setAntiAlias(false);
            for (int layer = 0; layer < 3; layer++) {
                p.setColor(U.alpha(t.bg3, 0x40 + layer * 0x35));
                Random m = new Random(11 + layer);
                int height = 8 + layer;
                for (int i = -4; i < 44; i++) {
                    height = U.clamp(height + m.nextInt(5) - 2, 2, 16);
                    float x = i * block + shift * (0.2f + layer * 0.25f);
                    float top = h * (0.68f + layer * 0.1f) - height * block * 0.7f;
                    c.drawRect(x, top, x + block - 1, h, p);
                }
            }
            p.setColor(0x30000000);
            float line = Math.max(2, h / 320f);
            for (float y = (phase * line * 2) % (line * 3); y < h; y += line * 3) {
                c.drawRect(0, y, w, y + line, p);
            }
            if (((int) (phase * 2)) % 2 == 0) {
                p.setColor(t.accent);
                c.drawRect(w * 0.08f, h * 0.1f, w * 0.08f + block, h * 0.1f + block * 1.8f, p);
            }
        } else if (t.art == 6) {
            int[] colors = {0xFFFFB5C8, 0xFFB8E0D2, 0xFFFFE29A, 0xFFC9B6F2, 0xFFA9D6F5};
            for (int i = 0; i < 16; i++) {
                float x = r.nextFloat() * w + shift * (0.2f + (i % 4) * 0.2f);
                float y = r.nextFloat() * h + (float) Math.sin(phase * 0.6f + i) * h * 0.012f;
                float s = w * (0.05f + r.nextFloat() * 0.14f);
                p.setColor(U.alpha(colors[i % colors.length], 0xB0));
                if (i % 3 == 0) {
                    c.drawCircle(x, y, s / 2, p);
                } else {
                    c.save();
                    c.rotate(r.nextInt(80) - 40 + phase * 2, x, y);
                    c.drawRoundRect(new RectF(x - s / 2, y - s / 3, x + s / 2, y + s / 3), s / 4, s / 4, p);
                    c.restore();
                }
            }
        } else if (t.art == 7) {
            float[][] at = {{0.78f, 0.16f, 0.2f}, {0.14f, 0.4f, 0.12f}, {0.7f, 0.6f, 0.3f}, {0.2f, 0.84f, 0.22f},
                    {0.45f, 0.24f, 0.07f}};
            int[] colors = {t.bg3, 0xFFFF6FB1, 0xFF4B5DDB, t.accent, 0xFFFFC46B};
            for (int i = 0; i < at.length; i++) {
                float rad = w * at[i][2];
                float x = w * at[i][0] + shift * at[i][2] * 3;
                float y = h * at[i][1] + (float) Math.sin(phase * 0.7f + i * 2) * h * 0.015f;
                blob(c, p, x + rad * 0.3f, y + rad * 0.7f, rad * 1.3f, 0xFF000000, 0x70);
                p.setShader(new RadialGradient(x - rad * 0.35f, y - rad * 0.4f, rad * 1.5f,
                        new int[]{0xFFFFFFFF, colors[i], 0xFF0B1020}, new float[]{0, 0.35f, 1},
                        Shader.TileMode.CLAMP));
                c.drawCircle(x, y, rad, p);
                p.setShader(null);
            }
        }
    }

    private static void blob(Canvas c, Paint p, float x, float y, float radius, int color, int alpha) {
        p.setShader(new RadialGradient(x, y, Math.max(1, radius), U.alpha(color, alpha), U.alpha(color, 0),
                Shader.TileMode.CLAMP));
        c.drawCircle(x, y, radius, p);
        p.setShader(null);
    }

    /** A small blurred copy used behind glass panels, computed once instead of every frame. */
    static Bitmap blur(Bitmap src, int width) {
        int w = Math.max(8, width);
        int h = Math.max(8, Math.round(src.getHeight() * (w / (float) src.getWidth())));
        Bitmap small = Bitmap.createScaledBitmap(src, w, h, true);
        int[] a = new int[w * h];
        int[] b = new int[w * h];
        small.getPixels(a, 0, w, 0, 0, w, h);
        for (int pass = 0; pass < 2; pass++) {
            box(a, b, w, h, 3, true);
            box(b, a, w, h, 3, false);
        }
        return Bitmap.createBitmap(a, w, h, Bitmap.Config.ARGB_8888);
    }

    private static void box(int[] in, int[] out, int w, int h, int radius, boolean across) {
        int lines = across ? h : w;
        int length = across ? w : h;
        for (int line = 0; line < lines; line++) {
            for (int i = 0; i < length; i++) {
                int r = 0, g = 0, b = 0, n = 0;
                for (int k = Math.max(0, i - radius); k <= Math.min(length - 1, i + radius); k++) {
                    int v = in[across ? line * w + k : k * w + line];
                    r += (v >> 16) & 255;
                    g += (v >> 8) & 255;
                    b += v & 255;
                    n++;
                }
                out[across ? line * w + i : i * w + line] = 0xFF000000 | ((r / n) << 16) | ((g / n) << 8) | (b / n);
            }
        }
    }

    /** Loads a picture without ever holding it much larger than needed. */
    static Bitmap load(File f, int maxSide) {
        if (f == null || !f.isFile()) return null;
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(f.getPath(), o);
        if (o.outWidth <= 0) return null;
        o.inSampleSize = 1;
        while (Math.max(o.outWidth, o.outHeight) / (o.inSampleSize * 2) >= maxSide) o.inSampleSize *= 2;
        o.inJustDecodeBounds = false;
        try {
            return BitmapFactory.decodeFile(f.getPath(), o);
        } catch (OutOfMemoryError e) {
            return null;
        }
    }

    /** Copies a picked picture into the app, turned the right way up and shrunk. */
    static boolean importImage(Context c, Uri uri, File out, int maxSide) {
        File temp = new File(c.getCacheDir(), "import.tmp");
        try {
            InputStream in = c.getContentResolver().openInputStream(uri);
            if (in == null) return false;
            try {
                OutputStream o = new FileOutputStream(temp);
                try {
                    byte[] buffer = new byte[65536];
                    int n;
                    long total = 0;
                    while ((n = in.read(buffer)) > 0) {
                        total += n;
                        if (total > 80L * 1024 * 1024) return false;
                        o.write(buffer, 0, n);
                    }
                } finally {
                    o.close();
                }
            } finally {
                in.close();
            }
            Bitmap b = load(temp, maxSide);
            if (b == null) return false;
            Matrix m = new Matrix();
            float scale = Math.min(1f, maxSide / (float) Math.max(b.getWidth(), b.getHeight()));
            m.postScale(scale, scale);
            int turn = 1;
            try {
                turn = new ExifInterface(temp.getPath()).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1);
            } catch (IOException ignored) {
            }
            if (turn == 2) m.postScale(-1, 1);
            else if (turn == 3) m.postRotate(180);
            else if (turn == 4) m.postScale(1, -1);
            else if (turn == 5) {
                m.postRotate(90);
                m.postScale(-1, 1);
            } else if (turn == 6) m.postRotate(90);
            else if (turn == 7) {
                m.postRotate(-90);
                m.postScale(-1, 1);
            } else if (turn == 8) m.postRotate(-90);
            Bitmap fixed = Bitmap.createBitmap(b, 0, 0, b.getWidth(), b.getHeight(), m, true);
            OutputStream o = new FileOutputStream(out);
            try {
                return fixed.compress(Bitmap.CompressFormat.JPEG, 90, o);
            } finally {
                o.close();
            }
        } catch (IOException e) {
            return false;
        } catch (RuntimeException e) {
            return false;
        } catch (OutOfMemoryError e) {
            return false;
        } finally {
            temp.delete();
        }
    }
}
