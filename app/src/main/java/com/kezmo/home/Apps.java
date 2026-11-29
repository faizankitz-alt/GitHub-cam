package com.kezmo.home;

import android.app.Activity;
import android.app.ActivityOptions;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.LauncherActivityInfo;
import android.content.pm.LauncherApps;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.AdaptiveIconDrawable;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.os.UserHandle;
import android.os.UserManager;
import android.util.LruCache;
import android.view.View;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** The installed apps, their icons, and opening them. */
final class Apps {
    static final class AppInfo {
        String key, label, pkg;
        ComponentName component;
        UserHandle user;
        boolean own;
        LauncherActivityInfo info;
    }

    interface Listener {
        void appsChanged();

        void appRemoved(String pkg, UserHandle user);
    }

    private final Context c;
    private final LauncherApps launcher;
    private final UserManager users;
    private final Handler main = new Handler(Looper.getMainLooper());
    private HashMap<String, AppInfo> map = new HashMap<String, AppInfo>();
    ArrayList<AppInfo> list = new ArrayList<AppInfo>();
    volatile boolean loaded;
    private int generation;
    private LauncherApps.Callback callback;
    private final LruCache<String, Bitmap> icons;

    Apps(Context context) {
        c = context.getApplicationContext();
        launcher = (LauncherApps) c.getSystemService(Context.LAUNCHER_APPS_SERVICE);
        users = (UserManager) c.getSystemService(Context.USER_SERVICE);
        int kb = (int) (Runtime.getRuntime().maxMemory() / 1024 / 8);
        icons = new LruCache<String, Bitmap>(Math.max(4096, kb)) {
            @Override
            protected int sizeOf(String key, Bitmap value) {
                return value.getByteCount() / 1024;
            }
        };
    }

    /** Reads the app list off the main thread. */
    void load(final Runnable done) {
        final int mine = ++generation;
        new Thread("apps") {
            @Override
            public void run() {
                final ArrayList<AppInfo> found = new ArrayList<AppInfo>();
                UserHandle me = Process.myUserHandle();
                for (UserHandle user : users.getUserProfiles()) {
                    try {
                        long serial = users.getSerialNumberForUser(user);
                        for (LauncherActivityInfo l : launcher.getActivityList(null, user)) {
                            AppInfo a = new AppInfo();
                            a.info = l;
                            a.user = user;
                            a.own = user.equals(me);
                            a.component = l.getComponentName();
                            a.pkg = a.component.getPackageName();
                            CharSequence label = l.getLabel();
                            a.label = label == null ? a.pkg : label.toString();
                            a.key = a.component.flattenToString() + "#" + serial;
                            found.add(a);
                        }
                    } catch (RuntimeException ignored) {
                        // a locked profile can refuse to list its apps
                    }
                }
                final Collator order = Collator.getInstance();
                Collections.sort(found, new Comparator<AppInfo>() {
                    @Override
                    public int compare(AppInfo x, AppInfo y) {
                        return order.compare(x.label, y.label);
                    }
                });
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        if (mine != generation) return;
                        HashMap<String, AppInfo> m = new HashMap<String, AppInfo>();
                        for (AppInfo a : found) m.put(a.key, a);
                        list = found;
                        map = m;
                        loaded = true;
                        done.run();
                    }
                });
            }
        }.start();
    }

    void watch(final Listener l) {
        callback = new LauncherApps.Callback() {
            @Override
            public void onPackageRemoved(String packageName, UserHandle user) {
                icons.evictAll();
                l.appRemoved(packageName, user);
            }

            @Override
            public void onPackageAdded(String packageName, UserHandle user) {
                l.appsChanged();
            }

            @Override
            public void onPackageChanged(String packageName, UserHandle user) {
                icons.evictAll();
                l.appsChanged();
            }

            @Override
            public void onPackagesAvailable(String[] packageNames, UserHandle user, boolean replacing) {
                l.appsChanged();
            }

            @Override
            public void onPackagesUnavailable(String[] packageNames, UserHandle user, boolean replacing) {
                l.appsChanged();
            }
        };
        launcher.registerCallback(callback, main);
    }

    void unwatch() {
        if (callback != null) launcher.unregisterCallback(callback);
        callback = null;
        generation++;
    }

    AppInfo get(String key) {
        return map.get(key);
    }

    /** True only when an app of this user is certainly uninstalled. */
    boolean gone(String key) {
        if (!loaded || map.containsKey(key)) return false;
        ComponentName cn = ComponentName.unflattenFromString(key.split("#")[0]);
        if (cn == null) return true;
        if (!key.endsWith("#" + users.getSerialNumberForUser(Process.myUserHandle()))) return false;
        try {
            c.getPackageManager().getPackageInfo(cn.getPackageName(), 0);
            return false;
        } catch (PackageManager.NameNotFoundException e) {
            return true;
        }
    }

    boolean belongs(String key, String pkg, UserHandle user) {
        return key.startsWith(pkg + "/") && key.endsWith("#" + users.getSerialNumberForUser(user));
    }

    ArrayList<AppInfo> visible(Set<String> hidden, String query) {
        String q = query.trim().toLowerCase(Locale.getDefault());
        ArrayList<AppInfo> out = new ArrayList<AppInfo>();
        ArrayList<AppInfo> later = new ArrayList<AppInfo>();
        for (AppInfo a : list) {
            if (hidden.contains(a.key)) continue;
            String name = a.label.toLowerCase(Locale.getDefault());
            if (q.length() == 0 || name.startsWith(q)) out.add(a);
            else if (name.contains(q)) later.add(a);
        }
        out.addAll(later);
        return out;
    }

    /** The key of the app the phone would use for an action such as dialling. */
    String keyFor(Intent intent) {
        try {
            ResolveInfo r = c.getPackageManager().resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY);
            if (r == null || r.activityInfo == null) return null;
            for (AppInfo a : list) if (a.own && a.pkg.equals(r.activityInfo.packageName)) return a.key;
        } catch (RuntimeException ignored) {
        }
        return null;
    }

    void launch(Activity activity, AppInfo a, View source, boolean animate) {
        Rect bounds = null;
        Bundle options = null;
        if (source != null) {
            int[] at = new int[2];
            source.getLocationOnScreen(at);
            bounds = new Rect(at[0], at[1], at[0] + source.getWidth(), at[1] + source.getHeight());
            if (animate) {
                options = ActivityOptions.makeScaleUpAnimation(source, 0, 0, source.getWidth(),
                        source.getHeight()).toBundle();
            }
        }
        try {
            launcher.startMainActivity(a.component, a.user, bounds, options);
        } catch (RuntimeException e) {
            U.toast(activity, "Ye app khul nahi paya");
        }
    }

    void details(Activity activity, AppInfo a) {
        try {
            launcher.startAppDetailsActivity(a.component, a.user, null, null);
        } catch (RuntimeException e) {
            U.toast(activity, "App info nahi khul paya");
        }
    }

    void uninstall(Activity activity, AppInfo a) {
        try {
            ApplicationInfo i = a.info.getApplicationInfo();
            if ((i.flags & ApplicationInfo.FLAG_SYSTEM) != 0) {
                U.toast(activity, "Ye phone ka system app hai, App info se band kar sakte ho");
                details(activity, a);
                return;
            }
            Intent intent = new Intent(Intent.ACTION_DELETE, Uri.fromParts("package", a.pkg, null));
            intent.putExtra(Intent.EXTRA_USER, a.user);
            activity.startActivity(intent);
        } catch (RuntimeException e) {
            details(activity, a);
        }
    }

    Bitmap icon(AppInfo a, Theme t, int size) {
        String k = a.key + "|" + t.shape + "|" + t.tint + "|" + t.accent + "|" + t.panel + "|" + size;
        Bitmap b = icons.get(k);
        if (b == null) {
            b = render(a, t, Math.max(8, size));
            icons.put(k, b);
        }
        return b;
    }

    static Path shape(int shape, float size) {
        Path p = new Path();
        if (shape == Theme.CIRCLE) {
            p.addCircle(size / 2, size / 2, size / 2, Path.Direction.CW);
        } else if (shape == Theme.SQUIRCLE) {
            float r = size / 2;
            for (int i = 0; i < 90; i++) {
                double a = Math.PI * 2 * i / 90;
                double cos = Math.cos(a), sin = Math.sin(a);
                float x = r + (float) (Math.signum(cos) * Math.pow(Math.abs(cos), 0.46) * r);
                float y = r + (float) (Math.signum(sin) * Math.pow(Math.abs(sin), 0.46) * r);
                if (i == 0) p.moveTo(x, y);
                else p.lineTo(x, y);
            }
            p.close();
        } else {
            float r = size * (shape == Theme.SQUARE ? 0.05f : 0.24f);
            p.addRoundRect(new RectF(0, 0, size, size), r, r, Path.Direction.CW);
        }
        return p;
    }

    private Bitmap render(AppInfo a, Theme t, int size) {
        Drawable d = null;
        try {
            d = a.info.getIcon(0);
        } catch (RuntimeException ignored) {
        }
        if (d == null) d = c.getPackageManager().getDefaultActivityIcon();
        Bitmap out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(out);
        int dark = t.tint == Theme.MONO ? 0xFF161616 : U.over(t.panel, 0xFF000000);
        int bright = t.tint == Theme.MONO ? 0xFFEDEDED : t.accent;
        boolean done = false;

        // Android 13+ apps can ship a one-colour symbol, which suits tinted themes best.
        if (t.tint != Theme.NO_TINT && t.shape != Theme.ORIGINAL && Build.VERSION.SDK_INT >= 33
                && d instanceof AdaptiveIconDrawable) {
            Drawable mono = ((AdaptiveIconDrawable) d).getMonochrome();
            if (mono != null) {
                Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
                fill.setColor(dark);
                canvas.drawPath(shape(t.shape, size), fill);
                mono = mono.mutate();
                mono.setTint(bright);
                int extra = size / 4;
                mono.setBounds(-extra, -extra, size + extra, size + extra);
                mono.draw(canvas);
                done = true;
            }
        }
        if (!done) {
            if (t.shape == Theme.ORIGINAL) {
                d.setBounds(0, 0, size, size);
                d.draw(canvas);
            } else {
                Bitmap raw = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
                Canvas rc = new Canvas(raw);
                if (Build.VERSION.SDK_INT >= 26 && d instanceof AdaptiveIconDrawable) {
                    AdaptiveIconDrawable adaptive = (AdaptiveIconDrawable) d;
                    int extra = size / 4;
                    for (Drawable layer : new Drawable[]{adaptive.getBackground(), adaptive.getForeground()}) {
                        if (layer == null) continue;
                        layer.setBounds(-extra, -extra, size + extra, size + extra);
                        layer.draw(rc);
                    }
                } else {
                    rc.drawColor(t.tint == Theme.NO_TINT ? 0xFFF4F5F8 : 0xFF101010);
                    int inset = Math.round(size * 0.13f);
                    d.setBounds(inset, inset, size - inset, size - inset);
                    d.draw(rc);
                }
                Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
                p.setShader(new BitmapShader(raw, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP));
                canvas.drawPath(shape(t.shape, size), p);
            }
            if (t.tint != Theme.NO_TINT) out = tint(out, dark, bright);
        }
        if (!a.own) {
            Canvas badge = new Canvas(out);
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            p.setColor(0xFFFFFFFF);
            badge.drawCircle(size * 0.82f, size * 0.82f, size * 0.17f, p);
            p.setColor(0xFF2563EB);
            badge.drawCircle(size * 0.82f, size * 0.82f, size * 0.13f, p);
        }
        return out;
    }

    private static Bitmap tint(Bitmap in, int dark, int bright) {
        float[] m = new float[20];
        for (int row = 0; row < 3; row++) {
            int shift = 16 - row * 8;
            float low = (dark >> shift) & 255;
            float range = (((bright >> shift) & 255) - low) / 255f;
            m[row * 5] = range * 0.299f * 1.15f;
            m[row * 5 + 1] = range * 0.587f * 1.15f;
            m[row * 5 + 2] = range * 0.114f * 1.15f;
            m[row * 5 + 4] = low;
        }
        m[18] = 1;
        Bitmap out = Bitmap.createBitmap(in.getWidth(), in.getHeight(), Bitmap.Config.ARGB_8888);
        Paint p = new Paint();
        p.setColorFilter(new ColorMatrixColorFilter(new ColorMatrix(m)));
        new Canvas(out).drawBitmap(in, 0, 0, p);
        return out;
    }
}
