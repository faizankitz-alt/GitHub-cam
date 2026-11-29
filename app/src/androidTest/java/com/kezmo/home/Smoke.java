package com.kezmo.home;

import android.app.Activity;
import android.app.Instrumentation;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProviderInfo;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.net.Uri;
import android.os.Bundle;
import android.os.SystemClock;
import android.util.Log;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.FrameLayout;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;

/** Drives the real app on an emulator. No test libraries, so there is nothing extra to download. */
public class Smoke extends Instrumentation {
    private final StringBuilder failed = new StringBuilder();
    private final StringBuilder info = new StringBuilder();
    private int failures, passes;
    private String stage = "start";
    private HomeActivity h;

    private interface Step {
        void run() throws Exception;
    }

    @Override
    public void onCreate(Bundle arguments) {
        super.onCreate(arguments);
        start();
    }

    @Override
    public void onStart() {
        super.onStart();
        try {
            all();
        } catch (Throwable e) {
            fail("stopped at " + stage + ": " + Log.getStackTraceString(e));
        }
        Bundle out = new Bundle();
        String result = failures == 0 ? "SMOKE ALL PASS (" + passes + " checks)\n"
                : "SMOKE FAILED " + failures + " of " + (failures + passes) + "\n" + failed;
        out.putString(Instrumentation.REPORT_KEY_STREAMRESULT, "\n" + info + result);
        finish(failures == 0 ? Activity.RESULT_OK : Activity.RESULT_CANCELED, out);
    }

    // ---------- helpers ----------

    private void check(boolean ok, String what) {
        if (ok) passes++;
        else fail(stage + ": " + what);
    }

    private void fail(String what) {
        failures++;
        failed.append("FAIL ").append(what).append('\n');
        Log.e("Smoke", what);
    }

    private void ui(final Step step) {
        final Throwable[] error = new Throwable[1];
        runOnMainSync(() -> {
            try {
                step.run();
            } catch (Throwable e) {
                error[0] = e;
            }
        });
        if (error[0] != null) throw new RuntimeException("in " + stage, error[0]);
    }

    private void pause(long ms) {
        SystemClock.sleep(ms);
        // not waitForIdleSync: with moving effects a slow emulator may never become completely idle
        Log.i("Smoke", stage);
        runOnMainSync(() -> {
        });
    }

    private void touch(final int action, final long down, final float x, final float y) {
        ui(() -> {
            MotionEvent e = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x, y, 0);
            e.setSource(InputDevice.SOURCE_TOUCHSCREEN);
            h.root.dispatchTouchEvent(e);
            e.recycle();
        });
    }

    /** Waits until a freshly built screen has been measured; emulators can be slow. */
    private void settle() {
        final boolean[] ready = new boolean[1];
        for (int i = 0; i < 40 && !ready[0]; i++) {
            ui(() -> ready[0] = !h.root.isLayoutRequested() && h.dock.getWidth() > 0
                    && h.pager.getChildAt(h.pager.page()).getWidth() > 0);
            if (!ready[0]) pause(150);
        }
    }

    private void tap(final float x, final float y) {
        settle();
        // down and up in one go, so a slow emulator cannot turn a tap into a long press
        long down = SystemClock.uptimeMillis();
        ui(() -> {
            for (int action : new int[]{MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP}) {
                MotionEvent e = MotionEvent.obtain(down, down + (action == MotionEvent.ACTION_UP ? 30 : 0),
                        action, x, y, 0);
                e.setSource(InputDevice.SOURCE_TOUCHSCREEN);
                h.root.dispatchTouchEvent(e);
                e.recycle();
            }
        });
        pause(900);
    }

    private void gesture(float x1, float y1, float x2, float y2, long hold) {
        settle();
        long down = SystemClock.uptimeMillis();
        touch(MotionEvent.ACTION_DOWN, down, x1, y1);
        if (hold > 0) pause(hold);
        for (int i = 1; i <= 8; i++) {
            SystemClock.sleep(16);
            touch(MotionEvent.ACTION_MOVE, down, x1 + (x2 - x1) * i / 8, y1 + (y2 - y1) * i / 8);
        }
        SystemClock.sleep(16);
        touch(MotionEvent.ACTION_UP, down, x2, y2);
        pause(800);
    }

    private long hold() {
        return ViewConfiguration.getLongPressTimeout() + 400;
    }

    private float[] cellCentre(final int page, final int x, final int y) {
        final float[] out = new float[2];
        settle();
        ui(() -> {
            CellPage cells = page == Prefs.DOCK ? h.dock : (CellPage) h.pager.getChildAt(page);
            int[] at = h.positionOf(page == Prefs.DOCK ? h.dock : h.pager);
            out[0] = at[0] + cells.getPaddingLeft() + cells.cellWidth() * (x + 0.5f);
            out[1] = at[1] + cells.getPaddingTop() + cells.cellHeight() * (y + 0.5f);
        });
        return out;
    }

    private static int variety(Bitmap b) {
        Set<Integer> seen = new HashSet<Integer>();
        for (int x = 0; x < 48; x++) {
            for (int y = 0; y < 80; y++) {
                int c = b.getPixel(x * (b.getWidth() - 1) / 47, y * (b.getHeight() - 1) / 79);
                seen.add(c & 0xF0F0F0);
            }
        }
        return seen.size();
    }

    private void draws(final String what) {
        ui(() -> {
            Bitmap b = Bitmap.createBitmap(h.root.getWidth(), h.root.getHeight(), Bitmap.Config.ARGB_8888);
            h.root.draw(new Canvas(b));
            int n = variety(b);
            check(n > 3, what + " looks blank (" + n + " colours)");
            b.recycle();
        });
    }

    /** Everything on the home screen is inside the screen and nothing overlaps. */
    private void layoutOk(final String what) {
        settle();
        ui(() -> {
            int cols = h.prefs.cols(), rows = h.prefs.rows();
            ArrayList<Prefs.Item> items = h.prefs.items;
            for (int i = 0; i < items.size(); i++) {
                Prefs.Item a = items.get(i);
                int max = a.page == Prefs.DOCK ? 1 : rows;
                check(a.x >= 0 && a.y >= 0 && a.x + a.w <= cols && a.y + a.h <= max && a.page < h.prefs.pages,
                        what + " item outside grid: " + a.type + a.kind + " " + a.x + "," + a.y);
                for (int j = i + 1; j < items.size(); j++) {
                    Prefs.Item b = items.get(j);
                    check(!(a.page == b.page && a.x < b.x + b.w && b.x < a.x + a.w && a.y < b.y + b.h
                            && b.y < a.y + a.h), what + " items overlap: " + a.type + a.kind + " " + b.type + b.kind);
                }
            }
            check(h.pager.getHeight() > h.root.getHeight() / 2, what + " pages too small " + h.pager.getHeight()
                    + " of " + h.root.getHeight());
            check(h.dock.getWidth() > 0 && h.dock.getHeight() > 0, what + " dock missing, builds=" + h.builds
                    + " focus=" + h.hasWindowFocus() + " attached=" + h.dock.isAttachedToWindow());
            int[] dock = h.positionOf(h.dock);
            check(dock[1] + h.dock.getHeight() <= h.root.getHeight(), what + " dock off screen");
        });
    }

    private Prefs.Item first(String type, int page) {
        for (Prefs.Item i : h.prefs.items) if (i.type.equals(type) && i.page == page) return i;
        return null;
    }

    private int count(String type) {
        int n = 0;
        for (Prefs.Item i : h.prefs.items) if (i.type.equals(type)) n++;
        return n;
    }

    private void dismiss() {
        ui(() -> {
            if (h.dialog != null) h.dialog.dismiss();
        });
        pause(500);
    }

    private void rebuild() {
        ui(() -> h.rebuild());
        pause(500);
    }

    // ---------- the tests ----------

    private void all() throws Exception {
        final Context c = getTargetContext();

        stage = "open home";
        Intent home = new Intent(c, HomeActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        h = (HomeActivity) startActivitySync(home);
        for (int i = 0; i < 100 && !h.apps.loaded; i++) pause(200);
        pause(1000);
        check(h.apps.loaded && h.apps.list.size() > 1, "apps not listed: " + h.apps.list.size());
        check(first("widget", 0) != null, "no clock widget at first start");
        check(first("app", Prefs.DOCK) != null, "dock is empty");
        info.append("screen ").append(h.root.getWidth()).append('x').append(h.root.getHeight())
                .append(", apps ").append(h.apps.list.size()).append('\n');
        layoutOk("first start");

        stage = "themes";
        for (final Theme t : Theme.all()) {
            stage = "theme " + t.id;
            long begin = SystemClock.uptimeMillis();
            ui(() -> {
                h.prefs.put("theme", t.id);
                h.rebuild();
            });
            pause(500);
            info.append(t.id).append(' ').append(SystemClock.uptimeMillis() - begin).append("ms; ");
            draws("home");
            ui(() -> h.openDrawer(false));
            pause(500);
            draws("app list");
            ui(() -> h.closeOverlay());
        }
        info.append('\n');
        ui(() -> h.prefs.put("theme", "glass"));
        rebuild();

        stage = "swipe up";
        final float w = h.root.getWidth(), height = h.root.getHeight();
        gesture(w / 2, height * 0.62f, w / 2, height * 0.2f, 0);
        check(h.overlayKind.equals("drawer"), "app list did not open, overlay=" + h.overlayKind);
        if (h.drawerGrid != null) {
            final String name = h.apps.list.get(0).label;
            ui(() -> h.drawerSearch.setText(name));
            pause(300);
            check(h.drawerGrid.getAdapter().getCount() >= 1, "search found nothing for " + name);
            ui(() -> h.drawerSearch.setText("zzzzqqqq"));
            pause(300);
            check(h.drawerGrid.getAdapter().getCount() == 0, "search did not filter");
        }
        ui(() -> h.onBackPressed());
        pause(300);
        check(h.overlay == null && !h.isFinishing(), "back did not close the app list");

        stage = "swipe down";
        gesture(w / 2, height * 0.3f, w / 2, height * 0.7f, 0);
        check(h.overlayKind.equals("drawer"), "search did not open");
        ui(() -> h.onBackPressed());
        pause(300);

        stage = "widgets";
        for (final String kind : Widgets.KINDS) {
            stage = "widget " + kind;
            final int before = count("widget");
            ui(() -> h.addWidget(kind));
            pause(600);
            check(count("widget") == before + 1, "not added");
            draws("page with widget");
        }
        layoutOk("all widgets");
        check(h.prefs.pages > 1, "widgets did not make a new page");
        for (int p = 0; p < h.prefs.pages; p++) {
            final int page = p;
            ui(() -> h.pager.setPage(page, false));
            pause(300);
            draws("page " + p);
        }

        stage = "page swipe";
        ui(() -> h.pager.setPage(0, false));
        pause(300);
        gesture(w * 0.85f, height * 0.45f, w * 0.15f, height * 0.45f, 0);
        check(h.pager.page() == 1, "did not move to page 2, page=" + h.pager.page());
        gesture(w * 0.15f, height * 0.45f, w * 0.85f, height * 0.45f, 0);
        check(h.pager.page() == 0, "did not come back, page=" + h.pager.page());

        stage = "drag to empty cell";
        // keep one widget on the first page so there are free cells to drag into
        final ArrayList<String> extra = new ArrayList<String>();
        for (Prefs.Item i : h.prefs.items) if (i.page == 0 && i.type.equals("widget")) extra.add(i.id);
        for (int i = 1; i < extra.size(); i++) {
            final String gone = extra.get(i);
            ui(() -> h.remove(gone));
        }
        while (h.apps.list.size() > 1 && appsOnFirstPage() < 2) {
            ui(() -> h.addToHome(h.apps.list.get(appsOnFirstPage())));
            pause(500);
        }
        ui(() -> h.pager.setPage(0, false));
        pause(300);
        final Prefs.Item moving = first("app", 0);
        check(moving != null, "no app on the first page");
        if (moving != null) {
            final String id = moving.id;
            int[] spot = h.prefs.space(0, 1, 1, null);
            check(spot != null, "no empty cell");
            if (spot != null) {
                float[] from = cellCentre(0, moving.x, moving.y), to = cellCentre(0, spot[0], spot[1]);
                int built = h.builds;
                gesture(from[0], from[1], to[0], to[1], hold());
                Prefs.Item now = h.prefs.byId(id);
                check(now != null && now.x == spot[0] && now.y == spot[1], "app did not move, builds " + built
                        + " to " + h.builds);
                check(h.dragCell == null, "drag did not end");
            }

            stage = "long press menu";
            Prefs.Item now = h.prefs.byId(id);
            float[] at = cellCentre(0, now.x, now.y);
            gesture(at[0], at[1], at[0], at[1], hold());
            check(h.dialog != null && h.dialog.isShowing(), "item menu did not show");
            check(h.overlay == null, "long press opened something else");
            dismiss();

            stage = "folder";
            Prefs.Item other = null;
            for (Prefs.Item i : h.prefs.items) {
                if (i.type.equals("app") && i.page == 0 && !i.id.equals(id) && !i.key.equals(now.key)) other = i;
            }
            check(other != null, "need a second app");
            if (other != null) {
                int ox = other.x, oy = other.y;
                float[] to = cellCentre(0, ox, oy);
                int built = h.builds;
                gesture(at[0], at[1], to[0], to[1], hold());
                final Prefs.Item folder = first("folder", 0);
                check(folder != null && folder.apps.size() == 2, "folder not made, builds " + built + " to "
                        + h.builds + ", drag on " + (h.dragCell != null) + ", dialog "
                        + (h.dialog != null && h.dialog.isShowing()) + ", items " + count("app"));
                if (folder != null) {
                    float[] tap = cellCentre(0, folder.x, folder.y);
                    int beforeTap = h.builds;
                    tap(tap[0], tap[1]);
                    check(h.overlayKind.equals("folder"), "folder did not open on tap, overlay=" + h.overlayKind
                            + " builds " + beforeTap + " to " + h.builds);
                    draws("open folder");
                    // an app update in the background must not close the folder
                    ui(() -> h.appsChanged());
                    pause(2000);
                    check(h.overlayKind.equals("folder"), "folder closed by an app list refresh");
                    ui(() -> h.onBackPressed());
                    pause(300);

                    stage = "remove by drag";
                    tap = cellCentre(0, folder.x, folder.y);
                    gesture(tap[0], tap[1], w * 0.25f, 20, hold());
                    check(h.prefs.byId(folder.id) == null, "folder not removed");
                }
            }
        }

        stage = "empty long press";
        int[] empty = h.prefs.space(0, 1, 1, null);
        if (empty != null) {
            float[] at = cellCentre(0, empty[0], empty[1]);
            gesture(at[0], at[1], at[0], at[1], hold());
            check(h.dialog != null && h.dialog.isShowing(), "home menu did not show");
            dismiss();
        }

        stage = "resize and style";
        final Prefs.Item widget = first("widget", 0);
        if (widget != null) {
            ui(() -> {
                widget.style = 1;
                h.resize(widget.id, 2, 2);
            });
            pause(400);
            layoutOk("after resize");
        }

        stage = "other app widget";
        final AppWidgetManager manager = AppWidgetManager.getInstance(c);
        AppWidgetProviderInfo provider = null;
        for (AppWidgetProviderInfo p : manager.getInstalledProviders()) {
            if (p.provider.equals(new ComponentName(c, ClockWidget.class))) provider = p;
        }
        check(provider != null, "our clock widget is not registered");
        if (provider != null) {
            final AppWidgetProviderInfo chosen = provider;
            ui(() -> h.bindWidget(chosen));
            pause(2000);
            if (count("sys") == 0) {
                info.append("system widget bind needs a tap on this Android version (not checked)\n");
                c.startActivity(new Intent(home).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP));
                pause(1500);
            } else {
                Prefs.Item sys = null;
                for (Prefs.Item i : h.prefs.items) if (i.type.equals("sys")) sys = i;
                final int page = sys.page;
                final String id = sys.id;
                ui(() -> h.pager.setPage(page, false));
                pause(800);
                draws("system widget");
                info.append("system widget placed\n");
                ui(() -> h.remove(id));
                pause(400);
                check(count("sys") == 0, "system widget not removed");
            }
        }
        for (final AppWidgetProviderInfo p : manager.getInstalledProviders()) {
            if (!p.provider.getPackageName().equals(c.getPackageName())) continue;
            ui(() -> {
                View v = ClockWidget.views(c, p.initialLayout).apply(c, new FrameLayout(c));
                check(v != null, "widget layout failed");
            });
        }

        stage = "photo";
        File source = new File(c.getCacheDir(), "t.jpg");
        Bitmap b = Bitmap.createBitmap(1600, 2400, Bitmap.Config.ARGB_8888);
        Art.paint(new Canvas(b), 1600, 2400, Theme.byId("neon"), 0, 0);
        FileOutputStream out = new FileOutputStream(source);
        b.compress(Bitmap.CompressFormat.JPEG, 90, out);
        out.close();
        check(Art.importImage(c, Uri.fromFile(source), new File(c.getFilesDir(), WallView.PHOTO), 2000),
                "wallpaper photo import");
        check(Art.importImage(c, Uri.fromFile(source), new File(c.getFilesDir(), "photo_t.jpg"), 900),
                "widget photo import");
        ui(() -> {
            h.prefs.put("wall", "photo");
            for (Prefs.Item i : h.prefs.items) if (i.kind.equals("photo")) i.data = "photo_t.jpg";
            h.prefs.saveLayout();
            h.rebuild();
        });
        pause(500);
        check(h.wall.hasPicture(), "photo wallpaper not shown");
        draws("photo wallpaper");
        ui(() -> {
            h.prefs.put("wall", "system");
            h.rebuild();
        });
        pause(800);
        ui(() -> h.prefs.put("wall", "theme"));
        rebuild();

        stage = "ultra and effects";
        for (final Theme t : Theme.all()) {
            stage = "ultra " + t.id;
            ui(() -> {
                h.prefs.put("theme", t.id);
                h.prefs.put("ultra", true);
                h.prefs.put("fx_float", true);
                h.rebuild();
                h.wall.wiggle();
            });
            pause(700);
            draws("ultra home");
            gesture(w * 0.8f, height * 0.45f, w * 0.2f, height * 0.45f, 0);
        }
        stage = "effects off";
        ui(() -> {
            for (String fx : new String[]{"parallax", "wiggle", "spring", "float", "glow", "reflect", "blur"}) {
                h.prefs.put("fx_" + fx, false);
            }
            h.prefs.put("motion", false);
            h.prefs.put("ultra", false);
            h.prefs.put("theme", "retro");
            h.rebuild();
            h.pager.setPage(0, false);
        });
        pause(500);
        draws("plain home");

        stage = "backup";
        final String saved = h.prefs.export();
        final int items = h.prefs.items.size();
        check(saved != null, "export failed");
        ui(() -> {
            h.prefs.put("theme", "soft");
            check(!h.prefs.importBackup("hello"), "junk accepted");
            check(!h.prefs.importBackup("{\"app\":\"other\"}"), "other file accepted");
            check(h.prefs.themeId().equals("soft"), "junk changed settings");
            check(h.prefs.importBackup(saved), "import failed");
            check(h.prefs.themeId().equals("retro"), "theme not restored");
            check(h.prefs.items.size() == items, "items lost: " + h.prefs.items.size() + " of " + items);
            h.rebuild();
        });
        pause(500);
        layoutOk("after import");

        stage = "dashboard";
        final SettingsActivity s = (SettingsActivity) startActivitySync(
                new Intent(c, SettingsActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        pause(1500);
        for (final Theme t : Theme.all()) {
            ui(() -> {
                s.prefs.put("theme", t.id);
                s.render();
            });
            pause(250);
        }
        ui(() -> {
            View page = s.scroll.getChildAt(0);
            check(page.getHeight() > s.scroll.getHeight(), "dashboard empty");
            Bitmap shot = Bitmap.createBitmap(page.getWidth(), page.getHeight(), Bitmap.Config.ARGB_8888);
            page.draw(new Canvas(shot));
            check(variety(shot) > 8, "dashboard looks blank");
            s.scroll.fullScroll(View.FOCUS_DOWN);
        });
        pause(500);
        for (final int[] grid : new int[][]{{5, 6}, {4, 6}, {5, 5}, {4, 5}, {5, 6}}) {
            stage = "grid " + grid[0] + "x" + grid[1];
            final int before = s.prefs.items.size();
            ui(() -> {
                s.setGrid(grid[0], grid[1]);
                s.render();
            });
            pause(300);
            check(s.prefs.items.size() == before, "items lost on grid change");
        }
        ui(() -> s.finish());
        pause(1500);
        stage = "back home";
        check(h.dock.cols == 5, "home did not pick up the new grid");
        layoutOk("5x6");
        draws("5x6 home");

        stage = "safe mode";
        ui(() -> {
            App.safeMode = true;
            h.rebuild();
        });
        pause(500);
        draws("safe mode");
        check(h.look.t.id.equals("black"), "safe mode theme");
        ui(() -> {
            App.safeMode = false;
            h.rebuild();
        });
        pause(500);

        stage = "live wallpaper art";
        ui(() -> {
            Bitmap small = Bitmap.createBitmap(540, 960, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(small);
            for (Theme t : Theme.all()) {
                for (int f = 0; f < 5; f++) Art.paint(canvas, 540, 960, t, f * 7.3f, f * 20 - 40);
            }
        });
    }

    private int appsOnFirstPage() {
        int n = 0;
        for (Prefs.Item i : h.prefs.items) if (i.page == 0 && i.type.equals("app")) n++;
        return n;
    }
}
