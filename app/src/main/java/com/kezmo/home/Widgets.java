package com.kezmo.home;

import android.animation.ValueAnimator;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.media.AudioManager;
import android.os.BatteryManager;
import android.provider.Settings;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.LinearInterpolator;

import java.io.File;
import java.text.DateFormatSymbols;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;

/** Our own widgets. They draw only when something changes and stop when the screen is not visible. */
final class Widgets {
    static final String[] KINDS = {"clock", "analog", "flip", "calendar", "battery", "music", "notes", "photo"};
    static final String[] NAMES = {"Digital clock", "Analog clock", "Flip clock", "Calendar", "Battery",
            "Music controls", "Notes", "Photo (tap = bounce)"};
    static final int[][] SIZES = {{4, 2}, {2, 2}, {4, 2}, {4, 3}, {2, 2}, {4, 1}, {2, 2}, {2, 2}};

    interface Live {
        void start();

        void stop();

        void refresh();
    }

    static View create(HomeActivity home, Prefs.Item item) {
        if (item.kind.equals("analog")) return new Analog(home);
        if (item.kind.equals("flip")) return new Flip(home);
        if (item.kind.equals("calendar")) return new Month(home);
        if (item.kind.equals("battery")) return new Battery(home);
        if (item.kind.equals("music")) return new Music(home);
        if (item.kind.equals("notes")) return new Notes(home, item);
        if (item.kind.equals("photo")) return new Photo(home, item);
        return new Digital(home);
    }

    abstract static class Face extends View implements Live {
        final HomeActivity home;
        final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        final RectF box = new RectF();
        boolean running;

        Face(HomeActivity home) {
            super(home);
            this.home = home;
        }

        Theme theme() {
            return home.look.t;
        }

        float dp(float v) {
            return v * getResources().getDisplayMetrics().density;
        }

        /** Draws one line of text, shrunk if needed so it never spills out. */
        void text(Canvas c, String s, float x, float y, float size, int color, boolean bold, Paint.Align align,
                  float maxWidth) {
            paint.setStyle(Paint.Style.FILL);
            paint.setTypeface(bold ? theme().bold() : theme().face());
            paint.setTextSize(Math.max(1, size));
            paint.setTextAlign(align);
            float width = paint.measureText(s);
            if (width > maxWidth && width > 0) paint.setTextSize(size * maxWidth / width);
            paint.setColor(color);
            c.drawText(s, x, y, paint);
        }

        @Override
        public void start() {
            running = true;
            invalidate();
        }

        @Override
        public void stop() {
            running = false;
        }

        @Override
        public void refresh() {
            invalidate();
        }
    }

    static String now(String pattern) {
        return new SimpleDateFormat(pattern, Locale.getDefault()).format(new Date());
    }

    static boolean is24(Context c) {
        return android.text.format.DateFormat.is24HourFormat(c);
    }

    static final class Digital extends Face {
        Digital(HomeActivity home) {
            super(home);
            setOnClickListener(v -> home.open(new Intent(android.provider.AlarmClock.ACTION_SHOW_ALARMS)));
        }

        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight();
            float big = Math.min(h * 0.5f, w * 0.28f), small = Math.max(big * 0.26f, dp(10));
            float top = (h - big - small * 1.4f) / 2;
            text(c, now(is24(getContext()) ? "HH:mm" : "h:mm"), w / 2, top + big * 0.84f, big, theme().text,
                    false, Paint.Align.CENTER, w - dp(20));
            text(c, now("EEEE, d MMMM"), w / 2, top + big + small, small, U.alpha(theme().text, 0xCC), false,
                    Paint.Align.CENTER, w - dp(20));
        }
    }

    static final class Analog extends Face {
        private final Runnable second = this::invalidate;

        Analog(HomeActivity home) {
            super(home);
            setOnClickListener(v -> home.open(new Intent(android.provider.AlarmClock.ACTION_SHOW_ALARMS)));
        }

        @Override
        protected void onDraw(Canvas c) {
            float cx = getWidth() / 2f, cy = getHeight() / 2f;
            float r = Math.min(cx, cy) - dp(12);
            if (r <= 0) return;
            Theme t = theme();
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStyle(Paint.Style.STROKE);
            for (int i = 0; i < 12; i++) {
                double a = i * Math.PI / 6;
                float inner = i % 3 == 0 ? 0.84f : 0.92f;
                paint.setStrokeWidth(dp(i % 3 == 0 ? 2.4f : 1.2f));
                paint.setColor(U.alpha(t.text, 0xA0));
                c.drawLine(cx + (float) Math.sin(a) * r * inner, cy - (float) Math.cos(a) * r * inner,
                        cx + (float) Math.sin(a) * r, cy - (float) Math.cos(a) * r, paint);
            }
            Calendar now = Calendar.getInstance();
            float minute = now.get(Calendar.MINUTE) + now.get(Calendar.SECOND) / 60f;
            float hour = now.get(Calendar.HOUR) + minute / 60f;
            hand(c, cx, cy, hour * 30, r * 0.52f, dp(5), t.text);
            hand(c, cx, cy, minute * 6, r * 0.76f, dp(3.2f), t.text);
            boolean seconds = home.ultra && home.prefs.moving();
            if (seconds) hand(c, cx, cy, now.get(Calendar.SECOND) * 6, r * 0.82f, dp(1.4f), t.accent);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(t.accent);
            c.drawCircle(cx, cy, dp(4), paint);
            removeCallbacks(second);
            if (seconds && running) postDelayed(second, 1000 - now.get(Calendar.MILLISECOND));
        }

        private void hand(Canvas c, float cx, float cy, float degrees, float length, float width, int color) {
            double a = Math.toRadians(degrees);
            paint.setStrokeWidth(width);
            paint.setColor(color);
            c.drawLine(cx, cy, cx + (float) Math.sin(a) * length, cy - (float) Math.cos(a) * length, paint);
        }

        @Override
        public void stop() {
            super.stop();
            removeCallbacks(second);
        }
    }

    static final class Flip extends Face {
        private String shown, before;
        private float progress = 1;
        private ValueAnimator flipping;

        Flip(HomeActivity home) {
            super(home);
            shown = time();
            setOnClickListener(v -> home.open(new Intent(android.provider.AlarmClock.ACTION_SHOW_ALARMS)));
        }

        private String time() {
            return now(is24(getContext()) ? "HHmm" : "hhmm");
        }

        @Override
        public void refresh() {
            String next = time();
            if (!next.equals(shown)) {
                before = shown;
                shown = next;
                if (running && home.prefs.moving()) {
                    if (flipping != null) flipping.cancel();
                    flipping = ValueAnimator.ofFloat(0, 1);
                    flipping.setDuration(460);
                    flipping.addUpdateListener(a -> {
                        progress = (Float) a.getAnimatedValue();
                        invalidate();
                    });
                    flipping.start();
                }
            }
            invalidate();
        }

        @Override
        public void start() {
            running = true;
            shown = time();
            progress = 1;
            invalidate();
        }

        @Override
        public void stop() {
            running = false;
            if (flipping != null) flipping.cancel();
            progress = 1;
        }

        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight();
            float cw = Math.min((w - dp(24)) / 4.5f, (h - dp(20)) / 1.45f);
            if (cw <= 0) return;
            float ch = cw * 1.45f, gap = cw * 0.1f, middle = cw * 0.2f;
            float x = (w - (cw * 4 + gap * 2 + middle)) / 2, y = (h - ch) / 2;
            Theme t = theme();
            int card = U.lightPanel(t) ? 0xFF2A2F3D : U.over(0x30FFFFFF, t.bg1);
            for (int i = 0; i < 4; i++) {
                boolean changing = progress < 1 && before != null && before.charAt(i) != shown.charAt(i);
                float squash = changing ? Math.max(0.03f, (float) Math.abs(Math.cos(Math.PI * progress))) : 1;
                char digit = changing && progress < 0.5f ? before.charAt(i) : shown.charAt(i);
                c.save();
                c.scale(1, squash, x + cw / 2, y + ch / 2);
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(card);
                box.set(x, y, x + cw, y + ch);
                c.drawRoundRect(box, cw * 0.12f, cw * 0.12f, paint);
                text(c, String.valueOf(digit), x + cw / 2, y + ch * 0.74f, cw * 1.15f, 0xFFFFFFFF, true,
                        Paint.Align.CENTER, cw);
                paint.setColor(0x70000000);
                c.drawRect(x, y + ch / 2 - dp(0.6f), x + cw, y + ch / 2 + dp(0.6f), paint);
                c.restore();
                x += cw + (i == 1 ? middle : gap);
            }
        }
    }

    static final class Month extends Face {
        Month(HomeActivity home) {
            super(home);
            setOnClickListener(v -> home.open(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN,
                    Intent.CATEGORY_APP_CALENDAR)));
        }

        @Override
        protected void onDraw(Canvas c) {
            float pad = dp(12), w = getWidth() - pad * 2, h = getHeight() - pad * 2;
            if (w <= 0 || h <= 0) return;
            Theme t = theme();
            Calendar today = Calendar.getInstance();
            Calendar first = (Calendar) today.clone();
            first.set(Calendar.DAY_OF_MONTH, 1);
            int start = today.getFirstDayOfWeek();
            int offset = (first.get(Calendar.DAY_OF_WEEK) - start + 7) % 7;
            int days = today.getActualMaximum(Calendar.DAY_OF_MONTH);
            int weeks = (offset + days + 6) / 7;
            float line = h / (weeks + 2.2f), column = w / 7;
            float size = Math.min(line * 0.62f, column * 0.46f);
            text(c, now("MMMM yyyy"), pad + dp(4), pad + line * 0.8f, size * 1.25f, t.accent, true,
                    Paint.Align.LEFT, w);
            String[] names = new DateFormatSymbols().getShortWeekdays();
            float y = pad + line * 1.9f;
            for (int i = 0; i < 7; i++) {
                String name = names[(start - 1 + i) % 7 + 1];
                text(c, name.substring(0, Math.min(1, name.length())), pad + column * (i + 0.5f), y, size * 0.85f,
                        U.alpha(t.text, 0x90), false, Paint.Align.CENTER, column);
            }
            for (int day = 1; day <= days; day++) {
                int cell = offset + day - 1;
                float x = pad + column * (cell % 7 + 0.5f);
                float dy = y + line * (cell / 7 + 1);
                boolean isToday = day == today.get(Calendar.DAY_OF_MONTH);
                if (isToday) {
                    paint.setStyle(Paint.Style.FILL);
                    paint.setColor(t.accent);
                    c.drawCircle(x, dy - size * 0.35f, size * 0.85f, paint);
                }
                int color = isToday ? (U.light(t.accent) ? 0xFF000000 : 0xFFFFFFFF) : t.text;
                text(c, String.valueOf(day), x, dy, size, color, isToday, Paint.Align.CENTER, column);
            }
        }
    }

    static final class Battery extends Face {
        private int level = -1;
        private boolean charging, listening;
        private final BroadcastReceiver receiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                read(intent);
            }
        };

        Battery(HomeActivity home) {
            super(home);
            setOnClickListener(v -> home.open(new Intent(Intent.ACTION_POWER_USAGE_SUMMARY)));
        }

        private void read(Intent i) {
            if (i == null) return;
            int scale = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
            int raw = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
            level = raw < 0 || scale <= 0 ? -1 : raw * 100 / scale;
            int status = i.getIntExtra(BatteryManager.EXTRA_STATUS, 0);
            charging = status == BatteryManager.BATTERY_STATUS_CHARGING
                    || status == BatteryManager.BATTERY_STATUS_FULL;
            invalidate();
        }

        @Override
        public void start() {
            running = true;
            if (!listening) {
                listening = true;
                read(getContext().registerReceiver(receiver, new IntentFilter(Intent.ACTION_BATTERY_CHANGED)));
            }
        }

        @Override
        public void stop() {
            running = false;
            if (listening) {
                listening = false;
                getContext().unregisterReceiver(receiver);
            }
        }

        @Override
        protected void onDraw(Canvas c) {
            float cx = getWidth() / 2f, cy = getHeight() / 2f;
            float r = Math.min(cx, cy) - dp(16);
            if (r <= 0) return;
            Theme t = theme();
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeWidth(r * 0.16f);
            paint.setColor(U.alpha(t.text, 0x30));
            c.drawCircle(cx, cy, r, paint);
            if (level >= 0) {
                paint.setColor(level <= 15 && !charging ? 0xFFFF4D4D : t.accent);
                box.set(cx - r, cy - r, cx + r, cy + r);
                c.drawArc(box, -90, 3.6f * level, false, paint);
            }
            text(c, level < 0 ? "--" : level + "%", cx, cy + r * 0.1f, r * 0.55f, t.text, true,
                    Paint.Align.CENTER, r * 1.5f);
            text(c, charging ? "Charging" : "Battery", cx, cy + r * 0.45f, r * 0.24f, U.alpha(t.text, 0xAA), false,
                    Paint.Align.CENTER, r * 1.4f);
        }
    }

    /** Sends the same play/pause keys as a headset button, so it needs no permission. */
    static final class Music extends Face {
        private float touchX;
        private final Runnable later = this::invalidate;

        Music(HomeActivity home) {
            super(home);
            setContentDescription("Music controls");
            setOnClickListener(v -> {
                float third = getWidth() / 3f;
                int key = touchX < third ? KeyEvent.KEYCODE_MEDIA_PREVIOUS
                        : touchX > third * 2 ? KeyEvent.KEYCODE_MEDIA_NEXT : KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE;
                AudioManager audio = (AudioManager) getContext().getSystemService(Context.AUDIO_SERVICE);
                audio.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, key));
                audio.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, key));
                postDelayed(later, 700);
            });
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            touchX = e.getX();
            return super.onTouchEvent(e);
        }

        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth(), cy = getHeight() / 2f;
            float s = Math.min(getHeight() * 0.2f, w * 0.06f);
            Theme t = theme();
            AudioManager audio = (AudioManager) getContext().getSystemService(Context.AUDIO_SERVICE);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(t.accent);
            c.drawCircle(w / 2, cy, s * 1.8f, paint);
            paint.setColor(U.light(t.accent) ? 0xFF000000 : 0xFFFFFFFF);
            if (audio.isMusicActive()) {
                c.drawRect(w / 2 - s * 0.7f, cy - s * 0.8f, w / 2 - s * 0.2f, cy + s * 0.8f, paint);
                c.drawRect(w / 2 + s * 0.2f, cy - s * 0.8f, w / 2 + s * 0.7f, cy + s * 0.8f, paint);
            } else {
                triangle(c, w / 2 + s * 0.12f, cy, s * 0.9f, 1);
            }
            paint.setColor(t.text);
            for (int side = -1; side <= 1; side += 2) {
                float x = w / 2 + side * w * 0.3f;
                triangle(c, x - side * s * 0.45f, cy, s * 0.65f, side);
                triangle(c, x + side * s * 0.45f, cy, s * 0.65f, side);
            }
        }

        private void triangle(Canvas c, float x, float y, float s, int direction) {
            Path p = new Path();
            p.moveTo(x - direction * s * 0.6f, y - s);
            p.lineTo(x + direction * s * 0.7f, y);
            p.lineTo(x - direction * s * 0.6f, y + s);
            p.close();
            c.drawPath(p, paint);
        }

        @Override
        public void stop() {
            super.stop();
            removeCallbacks(later);
        }
    }

    static final class Notes extends Face {
        private final Prefs.Item item;

        Notes(HomeActivity home, Prefs.Item item) {
            super(home);
            this.item = item;
            setContentDescription("Notes");
            setOnClickListener(v -> home.editNote(item.id));
        }

        @Override
        protected void onDraw(Canvas c) {
            float pad = dp(14);
            int width = (int) (getWidth() - pad * 2);
            if (width <= 0) return;
            Theme t = theme();
            float size = dp(14);
            text(c, "Notes", pad, pad + size * 0.8f, size, t.accent, true, Paint.Align.LEFT, width);
            String body = item.data.length() == 0 ? "Likhne ke liye dabao" : item.data;
            TextPaint p = new TextPaint(Paint.ANTI_ALIAS_FLAG);
            p.setTypeface(t.face());
            p.setTextSize(size);
            p.setColor(item.data.length() == 0 ? U.alpha(t.text, 0x90) : t.text);
            float top = pad + size * 1.7f;
            int lines = Math.max(1, (int) ((getHeight() - top - pad * 0.6f) / p.getFontSpacing()));
            StaticLayout layout = StaticLayout.Builder.obtain(body, 0, body.length(), p, width)
                    .setAlignment(Layout.Alignment.ALIGN_NORMAL).setMaxLines(lines)
                    .setEllipsize(TextUtils.TruncateAt.END).build();
            c.save();
            c.translate(pad, top);
            c.clipRect(0, 0, width, Math.max(0, getHeight() - top - dp(6)));
            layout.draw(c);
            c.restore();
        }
    }

    static final class Photo extends Face {
        private Bitmap picture;
        private ValueAnimator bouncing;

        Photo(HomeActivity home, Prefs.Item item) {
            super(home);
            if (item.data.length() > 0) picture = Art.load(new File(home.getFilesDir(), item.data), 900);
            setContentDescription("Photo");
            setOnClickListener(v -> {
                if (picture == null) home.pickPhoto(item.id);
                else if (home.prefs.fx("wiggle") && home.prefs.moving()) bounce();
            });
        }

        private void bounce() {
            if (bouncing != null) bouncing.cancel();
            bouncing = ValueAnimator.ofFloat(0, 1);
            bouncing.setDuration(750);
            bouncing.setInterpolator(new LinearInterpolator());
            bouncing.addUpdateListener(a -> {
                float k = (Float) a.getAnimatedValue();
                setRotation((float) (Math.sin(k * Math.PI * 6) * 7 * (1 - k)));
                float grow = 1 + 0.09f * (float) (Math.sin(k * Math.PI * 3) * (1 - k));
                setScaleX(grow);
                setScaleY(grow);
            });
            bouncing.start();
        }

        @Override
        public void stop() {
            super.stop();
            if (bouncing != null) bouncing.cancel();
            setRotation(0);
            setScaleX(1);
            setScaleY(1);
        }

        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight(), pad = dp(7);
            if (w <= pad * 2 || h <= pad * 2) return;
            Theme t = theme();
            if (picture == null) {
                text(c, "+", w / 2, h / 2, dp(34), t.accent, false, Paint.Align.CENTER, w - pad * 2);
                text(c, "Photo chuno", w / 2, h / 2 + dp(24), dp(13), t.text, false, Paint.Align.CENTER,
                        w - pad * 2);
                return;
            }
            box.set(pad, pad, w - pad, h - pad);
            BitmapShader shader = new BitmapShader(picture, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            float fill = Math.max(box.width() / picture.getWidth(), box.height() / picture.getHeight());
            Matrix m = new Matrix();
            m.setScale(fill, fill);
            m.postTranslate(box.centerX() - picture.getWidth() * fill / 2,
                    box.centerY() - picture.getHeight() * fill / 2);
            shader.setLocalMatrix(m);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0xFF000000);
            paint.setShader(shader);
            float radius = Math.max(0, dp(t.radius) - pad);
            c.drawRoundRect(box, radius, radius, paint);
            paint.setShader(null);
        }
    }
}
