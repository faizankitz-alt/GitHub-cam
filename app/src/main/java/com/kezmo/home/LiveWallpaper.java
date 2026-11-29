package com.kezmo.home;

import android.graphics.Canvas;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.service.wallpaper.WallpaperService;
import android.view.SurfaceHolder;

/** The theme's wallpaper in motion. It draws only while it can actually be seen. */
public class LiveWallpaper extends WallpaperService {
    @Override
    public Engine onCreateEngine() {
        return new Moving();
    }

    private class Moving extends Engine {
        private final Handler handler = new Handler(Looper.getMainLooper());
        private boolean visible;
        private float offset = 0.5f;
        private Theme theme;
        private boolean animate;
        private long frameDelay = 42;
        private final long started = SystemClock.uptimeMillis();
        private final Runnable next = new Runnable() {
            @Override
            public void run() {
                frame();
            }
        };

        private void settings() {
            Prefs prefs = new Prefs(LiveWallpaper.this);
            theme = prefs.themed();
            animate = prefs.moving() && !prefs.powerSave() && theme.art != 8;
            int fps = Build.VERSION.SDK_INT < 26 ? 15 : prefs.ultraActive() ? 45 : 24;
            frameDelay = 1000 / fps;
        }

        private void frame() {
            handler.removeCallbacks(next);
            if (!visible) return;
            if (theme == null) settings();
            SurfaceHolder holder = getSurfaceHolder();
            Canvas canvas = null;
            try {
                canvas = Build.VERSION.SDK_INT >= 26 ? holder.lockHardwareCanvas() : holder.lockCanvas();
                if (canvas != null) {
                    float phase = animate ? ((SystemClock.uptimeMillis() - started) % 600000) / 1000f : 0;
                    int w = canvas.getWidth(), h = canvas.getHeight();
                    Art.paint(canvas, w, h, theme, phase, (0.5f - offset) * w * 0.2f);
                }
            } catch (RuntimeException ignored) {
                // the surface can disappear between frames
            } finally {
                if (canvas != null) {
                    try {
                        holder.unlockCanvasAndPost(canvas);
                    } catch (RuntimeException ignored) {
                    }
                }
            }
            if (animate && visible) handler.postDelayed(next, frameDelay);
        }

        @Override
        public void onVisibilityChanged(boolean isVisible) {
            visible = isVisible;
            if (visible) {
                settings();
                frame();
            } else {
                handler.removeCallbacks(next);
            }
        }

        @Override
        public void onOffsetsChanged(float xOffset, float yOffset, float xStep, float yStep, int xPixels,
                                     int yPixels) {
            offset = xOffset;
            if (visible && !animate) frame();
        }

        @Override
        public void onSurfaceChanged(SurfaceHolder holder, int format, int width, int height) {
            super.onSurfaceChanged(holder, format, width, height);
            frame();
        }

        @Override
        public void onSurfaceDestroyed(SurfaceHolder holder) {
            visible = false;
            handler.removeCallbacks(next);
            super.onSurfaceDestroyed(holder);
        }

        @Override
        public void onDestroy() {
            visible = false;
            handler.removeCallbacks(next);
            super.onDestroy();
        }
    }
}
