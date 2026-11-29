package com.kezmo.home;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.view.View;

import java.io.File;

/** The wallpaper drawn behind the home screen. The picture is prepared once and only moved afterwards. */
final class WallView extends View {
    static final String PHOTO = "wall.jpg";
    private final Draw.Look look;
    private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final RectF target = new RectF();
    private Bitmap picture;
    private String source = "theme", built = "";
    private boolean sharp, parallax;
    private float page = 0.5f, tiltX, tiltY, wiggle = 1;
    private ValueAnimator wiggling;

    WallView(Context c, Draw.Look look) {
        super(c);
        this.look = look;
    }

    void setup(String source, boolean sharp, boolean parallax) {
        this.source = source;
        this.sharp = sharp;
        this.parallax = parallax;
        if (!parallax) tiltX = tiltY = 0;
        build();
        invalidate();
    }

    boolean hasPicture() {
        return picture != null;
    }

    private void build() {
        int w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;
        look.screenW = w;
        look.screenH = h;
        File photo = new File(getContext().getFilesDir(), PHOTO);
        Theme t = look.t;
        String key = source + "|" + t.id + "|" + t.accent + "|" + sharp + "|" + look.blur + "|" + w + "x" + h + "|"
                + photo.lastModified();
        if (key.equals(built)) return;
        built = key;
        picture = null;
        look.blurred = null;
        if (source.equals("system")) return;
        float scale = sharp ? 1f : 0.6f;
        int tw = Math.max(1, Math.round(w * 1.12f * scale)), th = Math.max(1, Math.round(h * 1.04f * scale));
        try {
            Bitmap out = Bitmap.createBitmap(tw, th, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(out);
            Bitmap own = source.equals("photo") ? Art.load(photo, Math.max(tw, th)) : null;
            if (own != null) {
                float fill = Math.max(tw / (float) own.getWidth(), th / (float) own.getHeight());
                int cw = Math.min(own.getWidth(), Math.round(tw / fill));
                int ch = Math.min(own.getHeight(), Math.round(th / fill));
                int x = (own.getWidth() - cw) / 2, y = (own.getHeight() - ch) / 2;
                canvas.drawBitmap(own, new Rect(x, y, x + cw, y + ch), new Rect(0, 0, tw, th), paint);
            } else {
                Art.paint(canvas, tw, th, t, 0, 0);
            }
            picture = out;
            if (look.blur) {
                int cw = Math.max(1, Math.round(tw / 1.12f)), ch = Math.max(1, Math.round(th / 1.04f));
                Bitmap middle = Bitmap.createBitmap(out, (tw - cw) / 2, (th - ch) / 2, cw, ch);
                look.blurred = Art.blur(middle, 90);
            }
        } catch (OutOfMemoryError e) {
            picture = null;
            look.blurred = null;
        }
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        build();
    }

    @Override
    protected void onDraw(Canvas c) {
        if (picture == null) {
            if (!source.equals("system")) c.drawColor(look.t.bg1);
            return;
        }
        float w = getWidth(), h = getHeight();
        float dw = w * 1.12f, dh = h * 1.04f;
        float x = -(dw - w) * (parallax ? page : 0.5f) + tiltX * w * 0.035f;
        float y = -(dh - h) / 2 + tiltY * h * 0.012f;
        x = U.clamp(x, w - dw, 0f);
        y = U.clamp(y, h - dh, 0f);
        c.save();
        if (wiggle < 1) {
            float swing = (float) (Math.sin(wiggle * Math.PI * 6) * (1 - wiggle));
            float grow = 1 + 0.06f * (float) Math.sin(wiggle * Math.PI);
            c.rotate(swing * 1.4f, w / 2, h / 2);
            c.scale(grow, grow, w / 2, h / 2);
        }
        target.set(x, y, x + dw, y + dh);
        c.drawBitmap(picture, null, target, paint);
        c.restore();
    }

    void page(float fraction) {
        if (Math.abs(fraction - page) < 0.0005f) return;
        page = fraction;
        if (parallax) invalidate();
    }

    void tilt(float x, float y) {
        if (Math.abs(x - tiltX) + Math.abs(y - tiltY) < 0.006f) return;
        tiltX = x;
        tiltY = y;
        invalidate();
    }

    /** The playful bounce when the empty wallpaper is tapped. */
    void wiggle() {
        if (wiggling != null) wiggling.cancel();
        wiggling = ValueAnimator.ofFloat(0, 1);
        wiggling.setDuration(700);
        wiggling.addUpdateListener(a -> {
            wiggle = (Float) a.getAnimatedValue();
            invalidate();
        });
        wiggling.start();
    }

    void rest() {
        if (wiggling != null) wiggling.cancel();
        wiggle = 1;
    }
}
