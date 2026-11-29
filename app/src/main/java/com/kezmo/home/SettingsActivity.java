package com.kezmo.home;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.WallpaperManager;
import android.app.role.RoleManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Set;

/** The dashboard: themes, Theme Studio, wallpaper, effects, grid and backup. */
public class SettingsActivity extends Activity {
    private static final int REQ_ROLE = 1, REQ_WALL = 2, REQ_EXPORT = 3, REQ_IMPORT = 4;
    private static final int BACK = 0xFF0B0D14, CARD = 0xFF171B28, INK = 0xFFF2F4FA, SOFT = 0xFFA6ADC0;

    Prefs prefs;
    ScrollView scroll;
    private LinearLayout page, card;
    private Theme theme;
    private final Handler handler = new Handler(Looper.getMainLooper());

    private interface Pick {
        void on(int value);
    }

    private interface Toggle {
        void on(boolean value);
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        prefs = new Prefs(this);
        scroll = new ScrollView(this);
        scroll.setBackgroundColor(BACK);
        scroll.setFitsSystemWindows(true);
        setContentView(scroll);
        render();
    }

    @Override
    protected void onResume() {
        super.onResume();
        prefs.loadLayout();
        render();
    }

    private int dp(float v) {
        return U.dp(this, v);
    }

    void render() {
        final int at = scroll.getScrollY();
        theme = prefs.themed();
        page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(16), dp(18), dp(16), dp(30));
        text(page, "Kezmo Home", 28, INK, true);
        text(page, "Apne phone ko apne hisaab se banao", 14, SOFT, false);
        if (App.safeMode) {
            card("Safe mode");
            note("App do baar band hua, isliye effects abhi band hain.");
            button("Safe mode se bahar aao", () -> {
                App.stable(this);
                App.safeMode = false;
                prefs.bump();
                render();
            });
        }
        Preview preview = new Preview(this, theme, true);
        LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(180));
        size.topMargin = dp(14);
        page.addView(preview, size);

        boolean home = isDefaultHome();
        card("Shuru karo");
        note(home ? "Kezmo Home abhi aapka home screen hai."
                : "Ise home screen banane ke liye neeche dabao aur Kezmo Home chuno.");
        button(home ? "Home app badlo / hatao" : "Default home app banao", this::chooseHome);
        button("Home screen kholo", () -> startActivity(new Intent(this, HomeActivity.class)));

        card("Performance mode");
        chips(new String[]{"Liquid Lite", "Liquid Ultra"}, prefs.ultraWanted() ? 1 : 0, 2,
                i -> change("ultra", i == 1));
        note("Lite: kam battery, halke effects. Ultra: tilt se hilne wala wallpaper, chalti chamak, "
                + "floating aur tez live wallpaper. Dono me aapki settings wahi rehti hain.");
        if (prefs.ultraWanted() && !prefs.ultraActive()) {
            note("Abhi Lite chal raha hai: battery saver on hai ya phone kam RAM wala hai.");
        }

        card("Themes");
        Theme[] all = Theme.all();
        LinearLayout row = null;
        for (int i = 0; i < all.length; i++) {
            if (i % 3 == 0) {
                row = new LinearLayout(this);
                card.addView(row);
            }
            final Theme t = all[i];
            LinearLayout box = new LinearLayout(this);
            box.setOrientation(LinearLayout.VERTICAL);
            box.setPadding(dp(4), dp(6), dp(4), dp(6));
            Preview small = new Preview(this, t, false);
            small.selected = t.id.equals(theme.id);
            small.accent = theme.accent;
            box.addView(small, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(118)));
            TextView name = text(box, t.name, 12, t.id.equals(theme.id) ? INK : SOFT, t.id.equals(theme.id));
            name.setGravity(Gravity.CENTER);
            box.setContentDescription(t.name);
            box.setOnClickListener(v -> {
                prefs.put("theme", t.id);
                render();
            });
            row.addView(box, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        }
        note(theme.name + ": " + theme.note);

        studio();
        wallpaper();

        card("Effects");
        toggle("Saari animations", prefs.s.getBoolean("motion", true), v -> change("motion", v));
        effect("Parallax (wallpaper gehrai)", "parallax");
        effect("Wiggle (tap par bounce)", "wiggle");
        effect("Spring motion", "spring");
        effect("Floating widgets (sirf Ultra)", "float");
        effect("Glow", "glow");
        effect("Reflections (glass chamak)", "reflect");
        effect("Blur (glass ke peeche)", "blur");
        note("Phone me animations band hon to yahan bhi band rehti hain. Home screen dikh na raha ho to kuch "
                + "nahi chalta.");

        card("Home screen grid");
        final int[][] grids = {{4, 5}, {4, 6}, {5, 5}, {5, 6}};
        String[] names = new String[grids.length];
        int chosen = -1;
        for (int i = 0; i < grids.length; i++) {
            names[i] = grids[i][0] + " x " + grids[i][1];
            if (grids[i][0] == prefs.cols() && grids[i][1] == prefs.rows()) chosen = i;
        }
        chips(names, chosen, 4, i -> {
            setGrid(grids[i][0], grids[i][1]);
            render();
        });

        card("Apps");
        final int hidden = prefs.hidden().size();
        button("Chhupe hue apps (" + hidden + ")", this::showHidden);

        card("Backup");
        button("Setup save karo (export)", this::exportFile);
        button("Backup wapas lao (import)", this::importFile);
        button("Pichla layout wapas lao", () -> U.toast(this,
                prefs.restorePrevious() ? "Pichla layout aa gaya" : "Abhi koi pichla layout nahi hai"));
        note("App hatane se pehle export kar lo. Doosre apps ke widgets aur photos backup me nahi aate.");

        card("Seedhi baat");
        note("• Notification panel, quick settings, lock screen, phone ka system font aur doosre apps ke andar "
                + "ka look koi normal app nahi badal sakta.\n"
                + "• Kuch phones (jaise kuch Xiaomi/HyperOS) me doosra launcher lagane par swipe gestures band "
                + "ho jaate hain.\n"
                + "• Permission: sirf wallpaper lagane aur uninstall screen kholne ki. Internet permission nahi "
                + "hai.\n"
                + "• Hatana ho to: Phone Settings → Apps → Default apps → Home app.");
        text(page, "Version " + version(), 12, SOFT, false).setPadding(0, dp(16), 0, 0);

        scroll.removeAllViews();
        scroll.addView(page);
        scroll.post(() -> scroll.scrollTo(0, at));
    }

    private String version() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (PackageManager.NameNotFoundException e) {
            return "?";
        }
    }

    private void change(String key, boolean value) {
        prefs.put(key, value);
        render();
    }

    private void studio() {
        final String key = "o_" + theme.id + "_";
        card("Theme Studio — " + theme.name);
        note("Ye badlav sirf is theme par lagte hain.");
        text(card, "Rang (accent)", 13, INK, false);
        final int[] colors = {0xFF7FE7FF, 0xFF4DA3FF, 0xFF8B5CF6, 0xFFFF5FA2, 0xFFFF3B30, 0xFFFF9F1C,
                0xFFFFD60A, 0xFF39FF6A, 0xFF14B8A6, 0xFFFFFFFF};
        LinearLayout row = null;
        for (int i = 0; i < colors.length; i++) {
            if (i % 5 == 0) {
                row = new LinearLayout(this);
                card.addView(row);
            }
            final int color = colors[i];
            View dot = new View(this);
            GradientDrawable shape = new GradientDrawable();
            shape.setShape(GradientDrawable.OVAL);
            shape.setColor(color);
            if (color == theme.accent) shape.setStroke(dp(4), 0xFF000000 | (~color & 0x00FFFFFF));
            dot.setBackground(shape);
            dot.setOnClickListener(v -> {
                prefs.put(key + "accent", color);
                render();
            });
            LinearLayout holder = new LinearLayout(this);
            holder.setGravity(Gravity.CENTER);
            holder.addView(dot, new LinearLayout.LayoutParams(dp(36), dp(36)));
            row.addView(holder, new LinearLayout.LayoutParams(0, dp(46), 1));
        }
        seek("Gol kone", 0, 36, theme.radius, v -> {
            prefs.put(key + "radius", v);
            render();
        });
        seek("Panel ka gaadhapan (opacity)", 0, 255, theme.panel >>> 24, v -> {
            prefs.put(key + "alpha", v);
            render();
        });
        text(card, "Font", 13, INK, false);
        int font = 0;
        for (int i = 0; i < Theme.FONTS.length; i++) if (Theme.FONTS[i].equals(theme.font)) font = i;
        chips(Theme.FONT_NAMES, font, 4, i -> {
            prefs.put(key + "font", Theme.FONTS[i]);
            render();
        });
        text(card, "Icon ka shape", 13, INK, false);
        chips(Theme.SHAPES, theme.shape, 3, i -> {
            prefs.put(key + "shape", i);
            render();
        });
        seek("Icon size (%)", 70, 130, prefs.iconScale(), v -> {
            prefs.put("iconScale", v);
            render();
        });
        toggle("Icon ke naam dikhao", prefs.labels(), v -> change("labels", v));
        button("Is theme ko reset karo", () -> {
            prefs.resetTheme(theme.id);
            prefs.bump();
            render();
        });
    }

    private void wallpaper() {
        card("Wallpaper");
        final String[] sources = {"theme", "photo", "system"};
        int source = 0;
        for (int i = 0; i < sources.length; i++) if (sources[i].equals(prefs.wall())) source = i;
        chips(new String[]{"Theme art", "Meri photo", "Phone wala"}, source, 3, i -> {
            if (i == 1 && !new File(getFilesDir(), WallView.PHOTO).isFile()) {
                pickWallpaper();
                return;
            }
            prefs.put("wall", sources[i]);
            render();
        });
        button("Nayi photo chuno", this::pickWallpaper);
        button("Theme art phone par lagao (home + lock)", this::applyWallpaper);
        button("Live wallpaper lagao", this::liveWallpaper);
        note("\"Phone wala\" me glass blur kaam nahi karta, kyunki Android app ko aapka wallpaper padhne nahi deta.");
    }

    private void pickWallpaper() {
        Intent pick = new Intent(Intent.ACTION_GET_CONTENT).setType("image/*")
                .addCategory(Intent.CATEGORY_OPENABLE);
        start(pick, REQ_WALL, "Photo chunne wala app nahi mila");
    }

    /** The theme wallpaper as a still picture, sized for this screen. */
    private void applyWallpaper() {
        final Theme t = prefs.themed();
        final int w = Math.max(720, getResources().getDisplayMetrics().widthPixels);
        final int h = Math.max(1280, getResources().getDisplayMetrics().heightPixels);
        U.toast(this, "Wallpaper lag raha hai…");
        new Thread(() -> {
            boolean ok;
            try {
                Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
                Art.paint(new Canvas(b), w, h, t, 0, 0);
                WallpaperManager m = WallpaperManager.getInstance(getApplicationContext());
                if (Build.VERSION.SDK_INT >= 24) {
                    m.setBitmap(b, null, true, WallpaperManager.FLAG_SYSTEM | WallpaperManager.FLAG_LOCK);
                } else {
                    m.setBitmap(b);
                }
                ok = true;
            } catch (IOException e) {
                ok = false;
            } catch (RuntimeException e) {
                ok = false;
            }
            final boolean done = ok;
            handler.post(() -> U.toast(getApplicationContext(),
                    done ? "Wallpaper lag gaya" : "Is phone ne wallpaper lagane nahi diya"));
        }).start();
    }

    private void liveWallpaper() {
        Intent direct = new Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER)
                .putExtra(WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT,
                        new ComponentName(this, LiveWallpaper.class));
        try {
            startActivity(direct);
        } catch (RuntimeException e) {
            try {
                startActivity(new Intent(WallpaperManager.ACTION_LIVE_WALLPAPER_CHOOSER));
            } catch (RuntimeException e2) {
                U.toast(this, "Is phone me live wallpaper uplabdh nahi hai");
                return;
            }
        }
        // the home screen must let the phone's wallpaper show through
        prefs.put("wall", "system");
    }

    void setGrid(int cols, int rows) {
        prefs.loadLayout();
        prefs.backupLayout();
        prefs.s.edit().putInt("cols", cols).putInt("rows", rows).apply();
        prefs.fit();
        prefs.saveLayout();
        prefs.bump();
    }

    private boolean isDefaultHome() {
        ResolveInfo r = getPackageManager().resolveActivity(
                new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), PackageManager.MATCH_DEFAULT_ONLY);
        return r != null && r.activityInfo != null && getPackageName().equals(r.activityInfo.packageName);
    }

    private void chooseHome() {
        if (Build.VERSION.SDK_INT >= 29 && !isDefaultHome()) {
            try {
                RoleManager roles = (RoleManager) getSystemService(Context.ROLE_SERVICE);
                if (roles != null && roles.isRoleAvailable(RoleManager.ROLE_HOME)
                        && !roles.isRoleHeld(RoleManager.ROLE_HOME)) {
                    startActivityForResult(roles.createRequestRoleIntent(RoleManager.ROLE_HOME), REQ_ROLE);
                    return;
                }
            } catch (RuntimeException ignored) {
            }
        }
        homeSettings();
    }

    private void homeSettings() {
        try {
            startActivity(new Intent(Settings.ACTION_HOME_SETTINGS));
        } catch (RuntimeException e) {
            try {
                startActivity(new Intent(Settings.ACTION_SETTINGS));
            } catch (RuntimeException ignored) {
                U.toast(this, "Settings → Apps → Default apps → Home app me jaao");
            }
        }
    }

    private void showHidden() {
        final ArrayList<String> keys = new ArrayList<String>(prefs.hidden());
        if (keys.isEmpty()) {
            U.toast(this, "Koi app chhupa nahi hai. App list me app dabaye rakho.");
            return;
        }
        final String[] names = new String[keys.size()];
        for (int i = 0; i < keys.size(); i++) {
            ComponentName cn = ComponentName.unflattenFromString(keys.get(i).split("#")[0]);
            names[i] = keys.get(i);
            if (cn == null) continue;
            try {
                names[i] = getPackageManager().getActivityInfo(cn, 0).loadLabel(getPackageManager()).toString();
            } catch (PackageManager.NameNotFoundException e) {
                names[i] = cn.getPackageName();
            }
        }
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("Wapas laane ke liye dabao").setItems(names, (d, i) -> {
            Set<String> set = prefs.hidden();
            set.remove(keys.get(i));
            prefs.setHidden(set);
            render();
        }).show();
    }

    private void start(Intent intent, int request, String failure) {
        try {
            startActivityForResult(intent, request);
        } catch (RuntimeException e) {
            U.toast(this, failure);
        }
    }

    private void exportFile() {
        Intent save = new Intent(Intent.ACTION_CREATE_DOCUMENT).setType("application/json")
                .addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_TITLE, "kezmo-home-backup.json");
        start(save, REQ_EXPORT, "Is phone me file save karne wala app nahi mila");
    }

    private void importFile() {
        Intent open = new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*")
                .addCategory(Intent.CATEGORY_OPENABLE);
        start(open, REQ_IMPORT, "Is phone me file kholne wala app nahi mila");
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        prefs.loadLayout();
        if (request == REQ_ROLE) {
            if (result != RESULT_OK) homeSettings();
            return;
        }
        if (result != RESULT_OK || data == null || data.getData() == null) return;
        final Uri uri = data.getData();
        if (request == REQ_WALL) {
            new Thread(() -> {
                final boolean ok = Art.importImage(getApplicationContext(), uri,
                        new File(getFilesDir(), WallView.PHOTO), 2600);
                handler.post(() -> {
                    if (ok) {
                        prefs.put("wall", "photo");
                        if (!isDestroyed()) render();
                    } else {
                        U.toast(getApplicationContext(), "Photo nahi khul payi");
                    }
                });
            }).start();
        } else if (request == REQ_EXPORT) {
            try {
                OutputStream out = getContentResolver().openOutputStream(uri);
                if (out == null) throw new IOException("no stream");
                try {
                    out.write(prefs.export().getBytes("UTF-8"));
                } finally {
                    out.close();
                }
                U.toast(this, "Backup save ho gaya");
            } catch (Exception e) {
                U.toast(this, "Save nahi ho paya");
            }
        } else if (request == REQ_IMPORT) {
            boolean ok = false;
            try {
                InputStream in = getContentResolver().openInputStream(uri);
                if (in == null) throw new IOException("no stream");
                try {
                    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                    byte[] buffer = new byte[16384];
                    int n;
                    while ((n = in.read(buffer)) > 0 && bytes.size() < 1024 * 1024) bytes.write(buffer, 0, n);
                    ok = prefs.importBackup(bytes.toString("UTF-8"));
                } finally {
                    in.close();
                }
            } catch (Exception e) {
                ok = false;
            }
            U.toast(this, ok ? "Backup wapas aa gaya" : "Ye Kezmo Home ka backup nahi hai");
            render();
        }
    }

    // ---------- building blocks ----------

    private TextView text(LinearLayout into, String value, int size, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(value);
        t.setTextSize(size);
        t.setTextColor(color);
        if (bold) t.setTypeface(null, android.graphics.Typeface.BOLD);
        t.setPadding(0, dp(3), 0, dp(3));
        into.addView(t);
        return t;
    }

    private void card(String title) {
        card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(14), dp(12), dp(14), dp(14));
        card.setBackground(round(CARD, 20));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        p.topMargin = dp(14);
        page.addView(card, p);
        text(card, title, 17, INK, true);
    }

    private GradientDrawable round(int color, int radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radius));
        return g;
    }

    private void note(String value) {
        text(card, value, 13, SOFT, false);
    }

    private TextView pill(String label, boolean on) {
        TextView t = new TextView(this);
        t.setText(label);
        t.setTextSize(14);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(8), dp(12), dp(8), dp(12));
        int accent = theme.accent;
        t.setTextColor(on ? (U.light(accent) ? 0xFF000000 : 0xFFFFFFFF) : INK);
        t.setBackground(round(on ? accent : 0xFF252B3D, 14));
        return t;
    }

    private void button(String label, final Runnable action) {
        TextView b = pill(label, false);
        b.setOnClickListener(v -> action.run());
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        p.topMargin = dp(8);
        card.addView(b, p);
    }

    private void chips(String[] labels, int selected, int perRow, final Pick pick) {
        LinearLayout row = null;
        for (int i = 0; i < labels.length; i++) {
            if (i % perRow == 0) {
                row = new LinearLayout(this);
                card.addView(row);
            }
            final int index = i;
            TextView chip = pill(labels[i], i == selected);
            chip.setTextSize(13);
            chip.setOnClickListener(v -> pick.on(index));
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
            p.setMargins(dp(3), dp(6), dp(3), 0);
            row.addView(chip, p);
        }
        for (int i = labels.length; row != null && i % perRow != 0; i++) {
            row.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1));
        }
    }

    private void toggle(String label, boolean value, final Toggle change) {
        Switch s = new Switch(this);
        s.setText(label);
        s.setTextColor(INK);
        s.setTextSize(14);
        s.setChecked(value);
        s.setPadding(0, dp(9), 0, dp(9));
        s.setOnCheckedChangeListener((button, checked) -> change.on(checked));
        card.addView(s, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    private void effect(String label, final String name) {
        toggle(label, prefs.s.getBoolean("fx_" + name, !name.equals("float")), v -> change("fx_" + name, v));
    }

    private void seek(final String label, final int min, int max, int value, final Pick pick) {
        final TextView title = text(card, label + ": " + value, 13, INK, false);
        SeekBar bar = new SeekBar(this);
        bar.setMax(max - min);
        bar.setProgress(U.clamp(value, min, max) - min);
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar b, int progress, boolean fromUser) {
                title.setText(label + ": " + (progress + min));
            }

            @Override
            public void onStartTrackingTouch(SeekBar b) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar b) {
                pick.on(b.getProgress() + min);
            }
        });
        card.addView(bar, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(40)));
    }

    /** A miniature of a theme: its wallpaper, a clock panel and a few icons. */
    private static final class Preview extends View {
        private final Draw.Look look = new Draw.Look();
        private final boolean large;
        boolean selected;
        int accent;
        private Bitmap picture;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);

        Preview(Context c, Theme t, boolean large) {
            super(c);
            this.large = large;
            look.t = t;
            look.reflect = true;
            look.glow = true;
        }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            Theme t = look.t;
            float d = getResources().getDisplayMetrics().density;
            if (picture == null || picture.getWidth() != w) {
                picture = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
                Canvas art = new Canvas(picture);
                // the wallpaper is drawn at a tall phone shape and cropped to this card
                int tall = Math.max(h, large ? w * 4 / 3 : h);
                art.translate(0, (h - tall) / 3f);
                Art.paint(art, w, tall, t, 0, 0);
            }
            c.save();
            android.graphics.Path clip = new android.graphics.Path();
            clip.addRoundRect(new RectF(0, 0, w, h), 18 * d, 18 * d, android.graphics.Path.Direction.CW);
            c.clipPath(clip);
            c.drawBitmap(picture, 0, 0, paint);
            float side = w * (large ? 0.08f : 0.1f);
            float top = h * 0.12f, bottom = h * 0.55f;
            Draw.panel(c, side, top, w - side, bottom, look, 0, 0, 0, large ? d : d * 0.5f);
            paint.setColor(t.text);
            paint.setTextAlign(Paint.Align.CENTER);
            paint.setTypeface(t.face());
            paint.setTextSize((bottom - top) * 0.5f);
            c.drawText("10:08", w / 2f, (top + bottom) / 2 + paint.getTextSize() * 0.35f, paint);
            float icon = Math.min(w * 0.16f, h * 0.2f), gap = (w - icon * 4) / 5;
            int[] colors = {0xFF4D8DFF, 0xFF35C46A, 0xFFFF8A3D, 0xFFE5558B};
            for (int i = 0; i < 4; i++) {
                int color = t.tint == Theme.MONO ? 0xFF2A2A2A : t.tint == Theme.DUO ? U.over(t.panel, 0xFF000000)
                        : colors[i];
                paint.setColor(color);
                c.save();
                c.translate(gap + i * (icon + gap), h * 0.68f);
                c.drawPath(Apps.shape(t.shape == Theme.ORIGINAL ? Theme.ROUNDED : t.shape, icon), paint);
                if (t.tint != Theme.NO_TINT) {
                    paint.setColor(t.tint == Theme.MONO ? 0xFFEDEDED : t.accent);
                    c.drawCircle(icon / 2, icon / 2, icon * 0.18f, paint);
                }
                c.restore();
            }
            c.restore();
            if (selected) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(3 * d);
                paint.setColor(accent);
                c.drawRoundRect(new RectF(1.5f * d, 1.5f * d, w - 1.5f * d, h - 1.5f * d), 17 * d, 17 * d, paint);
                paint.setStyle(Paint.Style.FILL);
            }
        }
    }
}
