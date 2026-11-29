package com.kezmo.home;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;

/** One app or folder icon with its name. */
final class IconView extends View {
    private final Draw.Look look;
    private final TextPaint text = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final RectF box = new RectF();
    private final int[] at = new int[2];
    private Bitmap icon;
    private Bitmap[] inside;
    private String label = "";
    private int size;
    private boolean showLabel = true, spring, moving;

    IconView(Context c, Draw.Look look) {
        super(c);
        this.look = look;
    }

    void options(int size, boolean showLabel, boolean spring, boolean moving) {
        this.size = size;
        this.showLabel = showLabel;
        this.spring = spring;
        this.moving = moving;
        Theme t = look.t;
        text.setTypeface(t.face());
        text.setTextSize(U.sp(getContext(), t.id.equals("comfort") ? 13.5f : 11.5f));
        text.setColor(t.text);
        text.setTextAlign(Paint.Align.CENTER);
        text.setShadowLayer(U.dp(getContext(), 2), 0, U.dp(getContext(), 1), t.lightLook() ? 0x80FFFFFF : 0xB0000000);
        invalidate();
    }

    /** Text colour override, used by the app list whose background differs from the wallpaper. */
    void ink(int color) {
        text.setColor(color);
        text.setShadowLayer(0, 0, 0, 0);
    }

    void app(Bitmap bitmap, String name) {
        icon = bitmap;
        inside = null;
        label = name;
        setContentDescription(name);
        invalidate();
    }

    void folder(Bitmap[] bitmaps, String name) {
        icon = null;
        inside = bitmaps;
        label = name;
        setContentDescription("Folder " + name);
        invalidate();
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int w = MeasureSpec.getSize(widthSpec);
        int h = MeasureSpec.getMode(heightSpec) == MeasureSpec.EXACTLY ? MeasureSpec.getSize(heightSpec)
                : size + U.dp(getContext(), showLabel ? 36 : 18);
        setMeasuredDimension(w, h);
    }

    @Override
    protected void onDraw(Canvas c) {
        float labelHeight = showLabel ? text.getTextSize() * 1.55f : 0;
        float s = Math.min(size, Math.min(getWidth() - U.dp(getContext(), 8), getHeight() - labelHeight
                - U.dp(getContext(), 4)));
        if (s <= 0) return;
        float x = (getWidth() - s) / 2f;
        float y = (getHeight() - s - labelHeight) / 2f;
        if (look.glow && isPressed()) {
            paint.setColor(U.alpha(look.t.accent, 0x55));
            c.drawCircle(x + s / 2, y + s / 2, s * 0.62f, paint);
        }
        paint.setColor(0xFF000000);
        box.set(x, y, x + s, y + s);
        if (inside != null) {
            getLocationInWindow(at);
            Draw.panel(c, x, y, x + s, y + s, look, 0, at[0], at[1], getResources().getDisplayMetrics().density);
            float cell = s * 0.34f, gap = s * 0.06f, start = (s - cell * 2 - gap) / 2;
            for (int i = 0; i < Math.min(4, inside.length); i++) {
                if (inside[i] == null) continue;
                float ix = x + start + (i % 2) * (cell + gap), iy = y + start + (i / 2) * (cell + gap);
                box.set(ix, iy, ix + cell, iy + cell);
                c.drawBitmap(inside[i], null, box, paint);
            }
        } else if (icon != null) {
            c.drawBitmap(icon, null, box, paint);
        }
        if (showLabel) {
            CharSequence shown = TextUtils.ellipsize(label, text, getWidth() - U.dp(getContext(), 4),
                    TextUtils.TruncateAt.END);
            c.drawText(shown, 0, shown.length(), getWidth() / 2f, y + s + text.getTextSize() * 1.25f, text);
        }
    }

    @Override
    public void setPressed(boolean pressed) {
        boolean was = isPressed();
        super.setPressed(pressed);
        if (was == pressed) return;
        invalidate();
        if (!moving) return;
        float to = pressed ? 0.9f : 1f;
        animate().scaleX(to).scaleY(to).setDuration(pressed ? 90 : 260)
                .setInterpolator(spring && !pressed ? new OvershootInterpolator(3f) : new DecelerateInterpolator())
                .start();
    }
}
