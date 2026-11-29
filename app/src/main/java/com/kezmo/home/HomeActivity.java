package com.kezmo.home;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.WallpaperManager;
import android.appwidget.AppWidgetHost;
import android.appwidget.AppWidgetHostView;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProviderInfo;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.UserHandle;
import android.os.UserManager;
import android.provider.MediaStore;
import android.provider.Settings;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.LinearInterpolator;
import android.view.animation.OvershootInterpolator;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.AbsListView;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** The home screen: pages, dock, app list, folders, widgets and drag and drop. */
public class HomeActivity extends Activity implements CellPage.Holder, Apps.Listener, SensorEventListener {
    private static final int REQ_BIND = 11, REQ_CONFIG = 12, REQ_PHOTO = 13, HOST_ID = 1024;

    Prefs prefs;
    Apps apps;
    final Draw.Look look = new Draw.Look();
    boolean ultra;
    Root root;
    WallView wall;
    Pager pager;
    CellPage dock;
    View overlay;
    String overlayKind = "";
    AlertDialog dialog;
    GridView drawerGrid;
    EditText drawerSearch;

    private LinearLayout content, dropBar;
    private TextView dropRemove, dropInfo, banner;
    private Draw.Panel dockPanel;
    private Dots dots;
    private AppWidgetHost host;
    private AppWidgetManager widgetManager;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ArrayList<Widgets.Live> live = new ArrayList<Widgets.Live>();
    private ValueAnimator floating;
    private boolean resumed, sensing, listening;
    private int builtStamp = -1;
    /** How many times the screen has been rebuilt; the tests report it when something goes wrong. */
    int builds;
    private String folderId = "", folderApps = "";
    private int insetLeft, insetTop, insetRight, insetBottom;
    private float tiltX, tiltY;
    private DrawerAdapter drawerAdapter;

    CellPage.Cell dragCell;
    private ImageView ghost;
    private boolean dragMoved;
    private float dragStartX, dragStartY, grabX, grabY;
    private int pagesBeforeDrag, edge;

    private final Runnable stable = () -> App.stable(this);
    private final Runnable turnPage = this::edgeTurn;
    private final Runnable refreshApps = this::showApps;

    private final BroadcastReceiver system = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (PowerManager.ACTION_POWER_SAVE_MODE_CHANGED.equals(intent.getAction())) {
                if (prefs.ultraActive() != ultra) rebuild();
            } else {
                for (Widgets.Live l : live) l.refresh();
            }
        }
    };

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        prefs = new Prefs(this);
        apps = new Apps(this);
        try {
            widgetManager = AppWidgetManager.getInstance(this);
            host = new AppWidgetHost(getApplicationContext(), HOST_ID);
        } catch (RuntimeException e) {
            host = null;
        }
        getWindow().setStatusBarColor(0);
        getWindow().setNavigationBarColor(0);
        buildFrame();
        rebuild();
        apps.watch(this);
        reloadApps();
    }

    private int dp(float v) {
        return U.dp(this, v);
    }

    private static FrameLayout.LayoutParams fill() {
        return new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT);
    }

    private void buildFrame() {
        root = new Root(this);
        wall = new WallView(this, look);
        root.addView(wall, fill());

        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        banner = new TextView(this);
        banner.setText("Safe mode: effects band hain. Doosra home app chunne ke liye yahan dabao.");
        banner.setTextColor(0xFF000000);
        banner.setBackgroundColor(0xFFFFD166);
        banner.setPadding(dp(14), dp(10), dp(14), dp(10));
        banner.setOnClickListener(v -> open(new Intent(Settings.ACTION_HOME_SETTINGS)));
        content.addView(banner);
        pager = new Pager(this);
        pager.listener = this::scrolled;
        content.addView(pager, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        dots = new Dots(this);
        content.addView(dots, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(18)));
        dockPanel = new Draw.Panel(this, look, 0);
        LinearLayout.LayoutParams dockSize = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                dp(92));
        dockSize.setMargins(dp(8), 0, dp(8), dp(6));
        content.addView(dockPanel, dockSize);
        root.addView(content, fill());

        dropBar = new LinearLayout(this);
        dropRemove = dropTarget("✕  Hatao");
        dropInfo = dropTarget("ⓘ  App info");
        dropBar.addView(dropRemove, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        dropBar.addView(dropInfo, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        dropBar.setVisibility(View.GONE);
        root.addView(dropBar, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP));

        root.setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            insetLeft = insets.getSystemWindowInsetLeft();
            insetTop = insets.getSystemWindowInsetTop();
            insetRight = insets.getSystemWindowInsetRight();
            insetBottom = insets.getSystemWindowInsetBottom();
            content.setPadding(insetLeft, insetTop, insetRight, insetBottom);
            dropBar.setPadding(insetLeft, insetTop, insetRight, 0);
            return insets;
        });
        setContentView(root);
    }

    private TextView dropTarget(String label) {
        TextView t = new TextView(this);
        t.setText(label);
        t.setTextColor(0xFFFFFFFF);
        t.setTextSize(15);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(8), dp(18), dp(8), dp(18));
        t.setBackgroundColor(0xD0101218);
        return t;
    }

    // ---------- building the screen ----------

    void rebuild() {
        cancelDrag();
        stopLive();
        builds++;
        builtStamp = prefs.stamp();
        ultra = prefs.ultraActive();
        Theme t = prefs.themed();
        look.t = t;
        look.blur = prefs.fx("blur") && !prefs.lowRam();
        look.reflect = prefs.fx("reflect");
        look.glow = prefs.fx("glow");
        look.light = 0;
        String source = prefs.wall();
        if (source.equals("system")) getWindow().addFlags(WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER);
        else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER);
        wall.setup(source, ultra, prefs.fx("parallax") && prefs.moving());

        int flags = View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION;
        if (t.lightLook() && source.equals("theme")) flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
        root.setSystemUiVisibility(flags);

        pager.style(prefs.fx("spring"), prefs.moving());
        banner.setVisibility(App.safeMode ? View.VISIBLE : View.GONE);
        int page = pager.page();
        pager.removeAllViews();
        for (int p = 0; p < prefs.pages; p++) pager.addView(buildPage(p));

        dockPanel.removeAllViews();
        dock = new CellPage(this, prefs.cols(), 1);
        dock.setPadding(dp(4), dp(4), dp(4), dp(4));
        dock.setOnLongClickListener(v -> {
            emptyMenu();
            return true;
        });
        for (Prefs.Item i : prefs.items) if (i.page == Prefs.DOCK) addCell(dock, i);
        dockPanel.addView(dock, fill());
        ViewGroup.LayoutParams dockSize = dockPanel.getLayoutParams();
        dockSize.height = dp(t.id.equals("comfort") ? 104 : 92);
        dockPanel.setLayoutParams(dockSize);

        pager.setPage(Math.min(page, prefs.pages - 1), false);
        dockPanel.invalidate();
        dots.invalidate();
        if (resumed) {
            startLive();
            sensors();
        }
    }

    private CellPage buildPage(int number) {
        CellPage page = new CellPage(this, prefs.cols(), prefs.rows());
        page.setPadding(dp(8), dp(6), dp(8), 0);
        page.setOnClickListener(v -> {
            if (prefs.fx("wiggle") && prefs.moving()) wall.wiggle();
        });
        page.setOnLongClickListener(v -> {
            emptyMenu();
            return true;
        });
        for (Prefs.Item i : prefs.items) if (i.page == number) addCell(page, i);
        return page;
    }

    int iconPixels() {
        return dp(look.t.id.equals("comfort") ? 64 : 54) * prefs.iconScale() / 100;
    }

    private IconView iconFor(Apps.AppInfo a, boolean label) {
        IconView v = new IconView(this, look);
        v.options(iconPixels(), label, prefs.fx("spring"), prefs.moving());
        v.app(apps.icon(a, look.t, iconPixels()), a.label);
        return v;
    }

    private void addCell(CellPage page, final Prefs.Item item) {
        boolean inDock = item.page == Prefs.DOCK;
        View view = null;
        if (item.type.equals("app")) {
            Apps.AppInfo a = apps.get(item.key);
            if (a != null) view = iconFor(a, prefs.labels() && !inDock);
        } else if (item.type.equals("folder")) {
            ArrayList<Bitmap> inside = new ArrayList<Bitmap>();
            for (String key : item.apps) {
                Apps.AppInfo a = apps.get(key);
                if (a != null && inside.size() < 4) inside.add(apps.icon(a, look.t, iconPixels()));
            }
            IconView v = new IconView(this, look);
            v.options(iconPixels(), prefs.labels() && !inDock, prefs.fx("spring"), prefs.moving());
            v.folder(inside.toArray(new Bitmap[0]), item.name);
            view = v;
        } else if (item.type.equals("widget")) {
            Draw.Panel panel = new Draw.Panel(this, look, item.style);
            panel.addView(Widgets.create(this, item), fill());
            view = panel;
        } else if (item.type.equals("sys")) {
            view = systemWidget(item);
        }
        if (view == null) return;
        final CellPage.Cell cell = new CellPage.Cell(this, item, this);
        cell.addView(view, fill());
        if (item.type.equals("widget") || item.type.equals("sys")) {
            cell.setPadding(dp(3), dp(3), dp(3), dp(3));
        } else {
            cell.setOnClickListener(v -> click(item, cell));
        }
        page.addView(cell);
    }

    private View systemWidget(Prefs.Item item) {
        try {
            AppWidgetProviderInfo info = widgetManager.getAppWidgetInfo(item.wid);
            if (info != null && host != null) {
                final AppWidgetHostView view = host.createView(this, item.wid, info);
                view.post(() -> {
                    float d = getResources().getDisplayMetrics().density;
                    int w = (int) (view.getWidth() / d), h = (int) (view.getHeight() / d);
                    if (w <= 0 || h <= 0) return;
                    try {
                        view.updateAppWidgetSize(null, w, h, w, h);
                    } catch (RuntimeException ignored) {
                    }
                });
                return view;
            }
        } catch (RuntimeException ignored) {
        }
        TextView missing = new TextView(this);
        missing.setText("Widget uplabdh nahi\n(daba kar hatao)");
        missing.setGravity(Gravity.CENTER);
        missing.setTextColor(0xFFFFFFFF);
        missing.setBackgroundColor(0x90000000);
        return missing;
    }

    private void click(Prefs.Item item, View from) {
        if (item.type.equals("folder")) {
            openFolder(item.id);
            return;
        }
        Apps.AppInfo a = apps.get(item.key);
        if (a != null) apps.launch(this, a, from, prefs.moving());
    }

    void open(Intent intent) {
        try {
            startActivity(intent);
        } catch (RuntimeException e) {
            U.toast(this, "Is phone me ye screen nahi khul rahi");
        }
    }

    // ---------- apps ----------

    /** Picks up changes made by the settings screen before we change anything ourselves. */
    private void sync() {
        if (prefs.stamp() != builtStamp) prefs.loadLayout();
    }

    private void reloadApps() {
        apps.load(refreshApps);
    }

    /** Apps change in the background (updates), so never rebuild under the user's finger. */
    private void showApps() {
        handler.removeCallbacks(refreshApps);
        if (isDestroyed()) return;
        if (dragCell != null || (resumed && root.touching)) {
            handler.postDelayed(refreshApps, 300);
            return;
        }
        sync();
        if (!prefs.hasLayout()) defaults();
        else prune();
        // an open folder stays open unless its own apps changed
        if (overlayKind.equals("folder")) {
            Prefs.Item open = prefs.byId(folderId);
            if (open == null || !folderApps.equals(contents(open))) closeOverlay();
        }
        rebuild();
        if (drawerAdapter != null) drawerAdapter.filter(drawerSearch.getText().toString());
    }

    private Prefs.Item appItem(String key) {
        Prefs.Item i = new Prefs.Item();
        i.type = "app";
        i.key = key;
        return i;
    }

    private void defaults() {
        prefs.items.clear();
        prefs.pages = 1;
        Prefs.Item clock = new Prefs.Item();
        clock.type = "widget";
        clock.kind = "clock";
        clock.w = 4;
        clock.h = 2;
        prefs.place(clock, 0);

        ArrayList<String> used = new ArrayList<String>();
        Intent[] usual = {new Intent(Intent.ACTION_DIAL), new Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:")),
                new Intent(Intent.ACTION_VIEW, Uri.parse("http://www.example.com")),
                new Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)};
        for (Intent intent : usual) {
            String key = apps.keyFor(intent);
            if (key != null && !used.contains(key)) used.add(key);
        }
        for (Apps.AppInfo a : apps.list) {
            if (used.size() >= 4) break;
            if (!used.contains(a.key) && !a.pkg.equals(getPackageName())) used.add(a.key);
        }
        for (int i = 0; i < used.size() && i < prefs.cols(); i++) {
            Prefs.Item item = appItem(used.get(i));
            item.page = Prefs.DOCK;
            item.x = i;
            prefs.items.add(item);
        }
        ArrayList<String> row = new ArrayList<String>();
        String settings = apps.keyFor(new Intent(Settings.ACTION_SETTINGS));
        if (settings != null && !used.contains(settings)) row.add(settings);
        for (Apps.AppInfo a : apps.list) if (a.own && a.pkg.equals(getPackageName())) row.add(a.key);
        for (Apps.AppInfo a : apps.list) {
            if (row.size() >= prefs.cols()) break;
            if (!used.contains(a.key) && !row.contains(a.key)) row.add(a.key);
        }
        for (int i = 0; i < row.size() && i < prefs.cols(); i++) {
            Prefs.Item item = appItem(row.get(i));
            item.page = 0;
            item.x = i;
            item.y = prefs.rows() - 1;
            prefs.items.add(item);
        }
        prefs.saveLayout();
    }

    /** Removes shortcuts of apps that were uninstalled while we were not running. */
    private void prune() {
        boolean changed = false;
        for (Prefs.Item i : new ArrayList<Prefs.Item>(prefs.items)) {
            if (i.type.equals("app") && apps.gone(i.key)) {
                prefs.items.remove(i);
                changed = true;
            } else if (i.type.equals("folder")) {
                for (String key : new ArrayList<String>(i.apps)) {
                    if (apps.gone(key)) {
                        i.apps.remove(key);
                        changed = true;
                    }
                }
                collapse(i);
            }
        }
        if (changed) prefs.saveLayout();
    }

    /** A folder with one app becomes that app; an empty folder disappears. */
    private void collapse(Prefs.Item folder) {
        if (!folder.type.equals("folder")) return;
        if (folder.apps.size() == 1) {
            folder.type = "app";
            folder.key = folder.apps.get(0);
            folder.name = "";
            folder.apps.clear();
        } else if (folder.apps.isEmpty()) {
            prefs.items.remove(folder);
        }
    }

    @Override
    public void appsChanged() {
        reloadApps();
    }

    @Override
    public void appRemoved(String pkg, UserHandle user) {
        sync();
        for (Prefs.Item i : new ArrayList<Prefs.Item>(prefs.items)) {
            if (i.type.equals("app") && apps.belongs(i.key, pkg, user)) {
                prefs.items.remove(i);
            } else if (i.type.equals("folder")) {
                for (String key : new ArrayList<String>(i.apps)) {
                    if (apps.belongs(key, pkg, user)) i.apps.remove(key);
                }
                collapse(i);
            }
        }
        prefs.saveLayout();
        reloadApps();
    }

    // ---------- life cycle, effects ----------

    @Override
    protected void onStart() {
        super.onStart();
        try {
            if (host != null) host.startListening();
        } catch (RuntimeException ignored) {
            // some phones fail here when a widget sends too much data
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        resumed = true;
        if (prefs.stamp() != builtStamp) {
            prefs.loadLayout();
            rebuild();
        } else if (ultra != prefs.ultraActive()) {
            rebuild();
        } else {
            startLive();
            sensors();
        }
        if (!listening) {
            IntentFilter f = new IntentFilter(Intent.ACTION_TIME_TICK);
            f.addAction(Intent.ACTION_TIME_CHANGED);
            f.addAction(Intent.ACTION_TIMEZONE_CHANGED);
            f.addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED);
            registerReceiver(system, f);
            listening = true;
        }
        handler.postDelayed(stable, 10000);
    }

    @Override
    protected void onPause() {
        resumed = false;
        cancelDrag();
        stopLive();
        sensors();
        wall.rest();
        if (listening) {
            unregisterReceiver(system);
            listening = false;
        }
        handler.removeCallbacks(stable);
        super.onPause();
    }

    @Override
    protected void onStop() {
        closeOverlay();
        try {
            if (host != null) host.stopListening();
        } catch (RuntimeException ignored) {
        }
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacks(refreshApps);
        apps.unwatch();
        if (dialog != null) dialog.dismiss();
        super.onDestroy();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        boolean alreadyHere = (intent.getFlags() & Intent.FLAG_ACTIVITY_BROUGHT_TO_FRONT) == 0;
        if (dialog != null) dialog.dismiss();
        if (overlay != null) closeOverlay();
        else if (alreadyHere) pager.setPage(0, true);
    }

    @Override
    public void onBackPressed() {
        if (dragCell != null) cancelDrag();
        else closeOverlay();
        // a home screen never closes itself
    }

    private void collectLive(View v) {
        if (v instanceof Widgets.Live) live.add((Widgets.Live) v);
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) collectLive(g.getChildAt(i));
        }
    }

    private void startLive() {
        stopLive();
        collectLive(pager);
        collectLive(dockPanel);
        for (Widgets.Live l : live) {
            l.start();
            l.refresh();
        }
        if (ultra && prefs.fx("float") && prefs.moving()) {
            floating = ValueAnimator.ofFloat(0, (float) (Math.PI * 2));
            floating.setDuration(4200);
            floating.setRepeatCount(ValueAnimator.INFINITE);
            floating.setInterpolator(new LinearInterpolator());
            floating.addUpdateListener(a -> lift((Float) a.getAnimatedValue(), dp(3)));
            floating.start();
        }
    }

    private void lift(float phase, float height) {
        if (!(pager.getChildAt(pager.page()) instanceof CellPage)) return;
        CellPage page = (CellPage) pager.getChildAt(pager.page());
        for (int i = 0; i < page.getChildCount(); i++) {
            CellPage.Cell cell = (CellPage.Cell) page.getChildAt(i);
            if (cell.item.type.equals("widget") || cell.item.type.equals("sys")) {
                cell.setTranslationY((float) Math.sin(phase + i * 1.3f) * height);
            }
        }
    }

    private void stopLive() {
        for (Widgets.Live l : live) l.stop();
        live.clear();
        if (floating != null) {
            floating.cancel();
            floating = null;
            if (pager != null) lift(0, 0);
        }
    }

    /** The tilt sensor runs only in Ultra and only while the home screen is on screen. */
    private void sensors() {
        SensorManager m = (SensorManager) getSystemService(Context.SENSOR_SERVICE);
        if (m == null) return;
        boolean wanted = resumed && ultra && prefs.fx("parallax") && prefs.moving();
        if (wanted == sensing) return;
        if (wanted) {
            Sensor s = m.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
            if (s != null) sensing = m.registerListener(this, s, SensorManager.SENSOR_DELAY_UI);
        } else {
            m.unregisterListener(this);
            sensing = false;
        }
    }

    @Override
    public void onSensorChanged(SensorEvent e) {
        float x = U.clamp(e.values[0] / 5f, -1f, 1f);
        float y = U.clamp((e.values[1] - 5f) / 5f, -1f, 1f);
        tiltX += (x - tiltX) * 0.15f;
        tiltY += (y - tiltY) * 0.15f;
        wall.tilt(tiltX, -tiltY);
        boolean glass = look.t.material == Theme.GLASS || look.t.material == Theme.DEPTH;
        if (glass && look.reflect && Math.abs(tiltX - look.light) > 0.05f) {
            look.light = tiltX;
            redrawPanels();
        }
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {
    }

    private void redraw(View v) {
        if (v instanceof Draw.Panel || v instanceof IconView) v.invalidate();
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) redraw(g.getChildAt(i));
        }
    }

    private void redrawPanels() {
        for (int i = pager.page() - 1; i <= pager.page() + 1; i++) {
            View page = pager.getChildAt(i);
            if (page != null) redraw(page);
        }
        redraw(dockPanel);
    }

    private void scrolled() {
        if (dots == null) return;
        wall.page(pager.fraction());
        dots.invalidate();
        boolean glass = look.t.material == Theme.GLASS || look.t.material == Theme.DEPTH;
        if (glass && look.blurred != null) redrawPanels();
        if (prefs.wall().equals("system") && pager.getWindowToken() != null) {
            try {
                WallpaperManager.getInstance(this).setWallpaperOffsets(pager.getWindowToken(),
                        prefs.fx("parallax") ? pager.fraction() : 0.5f, 0.5f);
            } catch (RuntimeException ignored) {
            }
        }
    }

    private final class Dots extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        Dots(Context c) {
            super(c);
        }

        @Override
        protected void onDraw(Canvas c) {
            int n = pager.getChildCount();
            if (n < 2) return;
            float gap = dp(14), x = (getWidth() - gap * (n - 1)) / 2f;
            for (int i = 0; i < n; i++) {
                boolean here = i == pager.page();
                paint.setColor(here ? look.t.accent : U.alpha(look.t.text, 0x66));
                c.drawCircle(x + gap * i, getHeight() / 2f, dp(here ? 4 : 3), paint);
            }
        }
    }

    // ---------- touch: swipes and dragging ----------

    int[] positionOf(View v) {
        int[] a = new int[2], b = new int[2];
        v.getLocationInWindow(a);
        root.getLocationInWindow(b);
        return new int[]{a[0] - b[0], a[1] - b[1]};
    }

    final class Root extends FrameLayout {
        float lastX, lastY;
        boolean touching;
        private float downX, downY;
        private boolean maySwipe, cancelSent;
        private final int slop;

        Root(Context c) {
            super(c);
            slop = ViewConfiguration.get(c).getScaledTouchSlop();
        }

        void dragBegins() {
            cancelSent = false;
        }

        @Override
        public boolean dispatchTouchEvent(MotionEvent e) {
            lastX = e.getX();
            lastY = e.getY();
            int phase = e.getActionMasked();
            if (phase == MotionEvent.ACTION_DOWN) touching = true;
            else if (phase == MotionEvent.ACTION_UP || phase == MotionEvent.ACTION_CANCEL) touching = false;
            if (dragCell == null) return super.dispatchTouchEvent(e);
            if (!cancelSent) {
                MotionEvent cancel = MotionEvent.obtain(e);
                cancel.setAction(MotionEvent.ACTION_CANCEL);
                super.dispatchTouchEvent(cancel);
                cancel.recycle();
                cancelSent = true;
            }
            int action = e.getActionMasked();
            if (action == MotionEvent.ACTION_MOVE) dragMove(e.getX(), e.getY());
            else if (action == MotionEvent.ACTION_UP) dragEnd(e.getX(), e.getY());
            else if (action == MotionEvent.ACTION_CANCEL) cancelDrag();
            return true;
        }

        private boolean onSystemWidget(float x, float y) {
            View page = pager.getChildAt(pager.page());
            if (overlay != null || !(page instanceof CellPage)) return false;
            CellPage cells = (CellPage) page;
            for (int i = 0; i < cells.getChildCount(); i++) {
                CellPage.Cell cell = (CellPage.Cell) cells.getChildAt(i);
                if (!cell.item.type.equals("sys")) continue;
                int[] at = positionOf(cell);
                if (x >= at[0] && x < at[0] + cell.getWidth() && y >= at[1] && y < at[1] + cell.getHeight()) {
                    return true;
                }
            }
            return false;
        }

        private boolean drawerAtTop() {
            return overlayKind.equals("drawer") && drawerGrid != null && !drawerGrid.canScrollVertically(-1);
        }

        @Override
        public boolean onInterceptTouchEvent(MotionEvent e) {
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
                downX = e.getX();
                downY = e.getY();
                maySwipe = !onSystemWidget(downX, downY);
            } else if (e.getActionMasked() == MotionEvent.ACTION_MOVE && maySwipe) {
                float dx = e.getX() - downX, dy = e.getY() - downY;
                if (Math.abs(dy) > slop * 3 && Math.abs(dy) > Math.abs(dx) * 1.6f) {
                    return overlay == null || (dy > 0 && drawerAtTop());
                }
            }
            return false;
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            if (e.getActionMasked() == MotionEvent.ACTION_UP && maySwipe) {
                float dx = e.getX() - downX, dy = e.getY() - downY;
                if (Math.abs(dy) > dp(56) && Math.abs(dy) > Math.abs(dx)) {
                    if (overlay == null) openDrawer(dy > 0);
                    else if (dy > 0 && drawerAtTop()) closeOverlay();
                }
            }
            return true;
        }
    }

    @Override
    public void held(CellPage.Cell cell) {
        if (dragCell != null || overlay != null || !resumed || cell.getWidth() <= 0) return;
        cell.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        Bitmap picture = Bitmap.createBitmap(cell.getWidth(), cell.getHeight(), Bitmap.Config.ARGB_8888);
        try {
            cell.draw(new Canvas(picture));
        } catch (RuntimeException ignored) {
            // some widgets from other apps cannot be copied; an empty shadow is fine
        }
        int[] at = positionOf(cell);
        ghost = new ImageView(this);
        ghost.setImageBitmap(picture);
        ghost.setAlpha(0.9f);
        root.addView(ghost, new FrameLayout.LayoutParams(cell.getWidth(), cell.getHeight()));
        ghost.setTranslationX(at[0]);
        ghost.setTranslationY(at[1]);
        dragStartX = root.lastX;
        dragStartY = root.lastY;
        grabX = root.lastX - at[0];
        grabY = root.lastY - at[1];
        dragMoved = false;
        pagesBeforeDrag = prefs.pages;
        dragCell = cell;
        cell.setAlpha(0.25f);
        dropInfo.setVisibility(cell.item.type.equals("app") ? View.VISIBLE : View.GONE);
        dropBar.setVisibility(View.VISIBLE);
        dropBar.bringToFront();
        ghost.bringToFront();
        root.dragBegins();
    }

    private void dragMove(float x, float y) {
        if (!dragMoved && Math.hypot(x - dragStartX, y - dragStartY)
                > ViewConfiguration.get(this).getScaledTouchSlop() * 1.5f) dragMoved = true;
        ghost.setTranslationX(x - grabX);
        ghost.setTranslationY(y - grabY);
        boolean onBar = dragMoved && y < dropBar.getBottom();
        boolean right = dropInfo.getVisibility() == View.VISIBLE && x > root.getWidth() / 2f;
        dropRemove.setBackgroundColor(onBar && !right ? 0xF0B91C1C : 0xD0101218);
        dropInfo.setBackgroundColor(onBar && right ? 0xF01D4ED8 : 0xD0101218);
        int side = 0;
        if (dragMoved && !onBar && y < positionOf(dockPanel)[1]) {
            if (x < dp(28)) side = -1;
            else if (x > root.getWidth() - dp(28)) side = 1;
        }
        if (side != edge) {
            edge = side;
            handler.removeCallbacks(turnPage);
            if (side != 0) handler.postDelayed(turnPage, 650);
        }
    }

    private boolean pageEmpty(int page) {
        for (Prefs.Item i : prefs.items) if (i.page == page) return false;
        return true;
    }

    private void edgeTurn() {
        if (dragCell == null || edge == 0) return;
        int next = pager.page() + edge;
        if (next >= prefs.pages && prefs.pages < Prefs.MAX_PAGES && !pageEmpty(prefs.pages - 1)) {
            prefs.pages++;
            pager.addView(buildPage(prefs.pages - 1));
        }
        if (next >= 0 && next < prefs.pages) {
            pager.setPage(next, true);
            handler.postDelayed(turnPage, 900);
        }
    }

    private void endDrag() {
        handler.removeCallbacks(turnPage);
        edge = 0;
        if (ghost != null) root.removeView(ghost);
        ghost = null;
        if (dragCell != null) dragCell.setAlpha(1);
        dragCell = null;
        dropBar.setVisibility(View.GONE);
    }

    private boolean trimPages() {
        boolean changed = false;
        while (prefs.pages > Math.max(1, pagesBeforeDrag) && pageEmpty(prefs.pages - 1)) {
            prefs.pages--;
            changed = true;
        }
        return changed;
    }

    void cancelDrag() {
        if (dragCell == null) return;
        endDrag();
        if (trimPages()) rebuild();
    }

    private void dragEnd(float x, float y) {
        Prefs.Item item = dragCell.item;
        if (!dragMoved) {
            endDrag();
            itemMenu(item.id);
            return;
        }
        if (y < dropBar.getBottom()) {
            boolean info = dropInfo.getVisibility() == View.VISIBLE && x > root.getWidth() / 2f;
            endDrag();
            if (info) {
                Apps.AppInfo a = apps.get(item.key);
                if (a != null) apps.details(this, a);
                trimPages();
                rebuild();
            } else {
                remove(item.id);
            }
            return;
        }
        boolean toDock = item.w == 1 && item.h == 1 && y >= positionOf(dockPanel)[1] - dp(8);
        CellPage target = toDock ? dock : (CellPage) pager.getChildAt(pager.page());
        int page = toDock ? Prefs.DOCK : pager.page();
        int[] origin = positionOf(toDock ? dock : pager);
        float cw = target.cellWidth(), ch = target.cellHeight();
        if (cw <= 0 || ch <= 0) {
            cancelDrag();
            return;
        }
        float left = origin[0] + target.getPaddingLeft(), top = origin[1] + target.getPaddingTop();
        boolean small = item.w == 1 && item.h == 1;
        int cx = small ? (int) Math.floor((x - left) / cw) : Math.round((x - grabX - left) / cw);
        int cy = small ? (int) Math.floor((y - top) / ch) : Math.round((y - grabY - top) / ch);
        cx = U.clamp(cx, 0, Math.max(0, target.cols - item.w));
        cy = U.clamp(cy, 0, Math.max(0, target.rows - item.h));
        endDrag();
        drop(item, page, cx, cy);
        trimPages();
        prefs.saveLayout();
        rebuild();
    }

    /** Moves an item to a cell; dropping an app on an app makes a folder. */
    void drop(Prefs.Item item, int page, int x, int y) {
        ArrayList<Prefs.Item> there = new ArrayList<Prefs.Item>();
        for (Prefs.Item i : prefs.items) {
            if (i != item && i.page == page && x < i.x + i.w && i.x < x + item.w && y < i.y + i.h
                    && i.y < y + item.h) there.add(i);
        }
        if (there.isEmpty()) {
            if (prefs.free(page, x, y, item.w, item.h, item)) {
                item.page = page;
                item.x = x;
                item.y = y;
            }
            return;
        }
        Prefs.Item other = there.get(0);
        boolean single = there.size() == 1;
        if (single && item.type.equals("app") && other.type.equals("folder")) {
            if (!other.apps.contains(item.key)) other.apps.add(item.key);
            prefs.items.remove(item);
        } else if (single && item.type.equals("app") && other.type.equals("app")) {
            Prefs.Item folder = new Prefs.Item();
            folder.type = "folder";
            folder.name = "Folder";
            folder.page = other.page;
            folder.x = other.x;
            folder.y = other.y;
            folder.apps.add(other.key);
            if (!item.key.equals(other.key)) folder.apps.add(item.key);
            prefs.items.remove(item);
            prefs.items.remove(other);
            prefs.items.add(folder);
            collapse(folder);
        } else if (single && item.w == 1 && item.h == 1 && other.w == 1 && other.h == 1) {
            other.page = item.page;
            other.x = item.x;
            other.y = item.y;
            item.page = page;
            item.x = x;
            item.y = y;
        } else {
            U.toast(this, "Yahan jagah nahi hai");
        }
    }

    // ---------- menus ----------

    private AlertDialog.Builder builder() {
        return new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert);
    }

    private void show(AlertDialog.Builder b) {
        if (isFinishing()) return;
        if (dialog != null) dialog.dismiss();
        dialog = b.show();
    }

    private void menu(String title, List<String> labels, final List<Runnable> actions) {
        show(builder().setTitle(title).setItems(labels.toArray(new String[0]), (d, i) -> actions.get(i).run()));
    }

    private static void add(List<String> labels, List<Runnable> actions, String label, Runnable action) {
        labels.add(label);
        actions.add(action);
    }

    private void itemMenu(final String id) {
        final Prefs.Item item = prefs.byId(id);
        if (item == null) return;
        List<String> l = new ArrayList<String>();
        List<Runnable> a = new ArrayList<Runnable>();
        String title = "Item";
        if (item.type.equals("app")) {
            final Apps.AppInfo app = apps.get(item.key);
            if (app != null) {
                title = app.label;
                add(l, a, "App info", () -> apps.details(this, app));
                add(l, a, "Uninstall karo", () -> apps.uninstall(this, app));
                add(l, a, "App list me chhupao", () -> hide(app));
            }
            add(l, a, "Home screen se hatao", () -> remove(id));
        } else if (item.type.equals("folder")) {
            title = item.name;
            add(l, a, "Naam badlo", () -> rename(id));
            add(l, a, "Folder hatao", () -> remove(id));
        } else {
            title = item.type.equals("sys") ? "Widget" : item.kind;
            for (int k = 0; k < Widgets.KINDS.length; k++) {
                if (Widgets.KINDS[k].equals(item.kind)) title = Widgets.NAMES[k];
            }
            add(l, a, "Size badlo", () -> resizeMenu(id));
            if (item.type.equals("widget")) add(l, a, "Look badlo", () -> styleMenu(id));
            if (item.kind.equals("notes")) add(l, a, "Likho", () -> editNote(id));
            if (item.kind.equals("photo")) add(l, a, "Photo badlo", () -> pickPhoto(id));
            add(l, a, "Hatao", () -> remove(id));
        }
        menu(title, l, a);
    }

    void remove(String id) {
        Prefs.Item item = prefs.byId(id);
        if (item == null) return;
        prefs.items.remove(item);
        if (item.type.equals("sys") && host != null) {
            try {
                host.deleteAppWidgetId(item.wid);
            } catch (RuntimeException ignored) {
            }
        }
        if (item.kind.equals("photo") && item.data.length() > 0) new File(getFilesDir(), item.data).delete();
        prefs.saveLayout();
        rebuild();
    }

    private void resizeMenu(final String id) {
        final Prefs.Item item = prefs.byId(id);
        if (item == null) return;
        int cols = prefs.cols(), rows = prefs.rows();
        int[][] wanted = {{1, 1}, {2, 1}, {2, 2}, {3, 2}, {4, 1}, {4, 2}, {4, 3}, {4, 4}, {cols, 2}, {cols, rows}};
        List<String> l = new ArrayList<String>();
        List<Runnable> a = new ArrayList<Runnable>();
        for (final int[] s : wanted) {
            String label = s[0] + " x " + s[1];
            if (s[0] > cols || s[1] > rows || l.contains(label)) continue;
            add(l, a, label, () -> resize(id, s[0], s[1]));
        }
        menu("Size (chaudai x unchai)", l, a);
    }

    boolean resize(String id, int w, int h) {
        Prefs.Item item = prefs.byId(id);
        if (item == null) return false;
        if (prefs.free(item.page, item.x, item.y, w, h, item)) {
            item.w = w;
            item.h = h;
        } else {
            int[] spot = prefs.space(item.page, w, h, item);
            if (spot == null) {
                U.toast(this, "Is page par itni jagah nahi hai");
                return false;
            }
            item.x = spot[0];
            item.y = spot[1];
            item.w = w;
            item.h = h;
        }
        prefs.saveLayout();
        rebuild();
        return true;
    }

    private void styleMenu(final String id) {
        String[] styles = {"Theme jaisa", "Solid", "Bina panel"};
        show(builder().setTitle("Widget ka look").setItems(styles, (d, i) -> {
            Prefs.Item item = prefs.byId(id);
            if (item == null) return;
            item.style = i;
            prefs.saveLayout();
            rebuild();
        }));
    }

    private void emptyMenu() {
        if (overlay != null || dragCell != null) return;
        List<String> l = new ArrayList<String>();
        List<Runnable> a = new ArrayList<Runnable>();
        add(l, a, "Widget add karo", this::widgetMenu);
        add(l, a, "Themes aur settings", () -> open(new Intent(this, SettingsActivity.class)));
        add(l, a, "Saare apps", () -> openDrawer(false));
        if (prefs.pages < Prefs.MAX_PAGES) {
            add(l, a, "Naya page", () -> {
                prefs.pages++;
                prefs.saveLayout();
                rebuild();
                pager.setPage(prefs.pages - 1, true);
            });
        }
        if (prefs.pages > 1 && pageEmpty(pager.page())) add(l, a, "Ye khali page hatao", () -> {
            int gone = pager.page();
            for (Prefs.Item i : prefs.items) if (i.page > gone) i.page--;
            prefs.pages--;
            prefs.saveLayout();
            rebuild();
        });
        menu("Home screen", l, a);
    }

    private void widgetMenu() {
        List<String> l = new ArrayList<String>();
        List<Runnable> a = new ArrayList<Runnable>();
        for (int i = 0; i < Widgets.KINDS.length; i++) {
            final String kind = Widgets.KINDS[i];
            add(l, a, Widgets.NAMES[i], () -> addWidget(kind));
        }
        add(l, a, "Doosre apps ke widgets…", this::systemWidgetMenu);
        menu("Widget chuno", l, a);
    }

    Prefs.Item addWidget(String kind) {
        Prefs.Item item = new Prefs.Item();
        item.type = "widget";
        item.kind = kind;
        for (int i = 0; i < Widgets.KINDS.length; i++) {
            if (Widgets.KINDS[i].equals(kind)) {
                item.w = Widgets.SIZES[i][0];
                item.h = Widgets.SIZES[i][1];
            }
        }
        sync();
        prefs.place(item, pager.page());
        prefs.saveLayout();
        rebuild();
        pager.setPage(item.page, true);
        return item;
    }

    private void systemWidgetMenu() {
        if (host == null) {
            U.toast(this, "Is phone par widgets uplabdh nahi hain");
            return;
        }
        List<String> l = new ArrayList<String>();
        List<Runnable> a = new ArrayList<Runnable>();
        try {
            UserManager users = (UserManager) getSystemService(Context.USER_SERVICE);
            for (UserHandle user : users.getUserProfiles()) {
                for (final AppWidgetProviderInfo info : widgetManager.getInstalledProvidersForProfile(user)) {
                    String app = info.provider.getPackageName();
                    try {
                        app = getPackageManager().getApplicationLabel(
                                getPackageManager().getApplicationInfo(app, 0)).toString();
                    } catch (Exception ignored) {
                    }
                    String label = app + " — " + info.loadLabel(getPackageManager());
                    add(l, a, label, () -> bindWidget(info));
                }
            }
        } catch (RuntimeException ignored) {
        }
        if (l.isEmpty()) U.toast(this, "Koi widget nahi mila");
        else menu("Apps ke widgets", l, a);
    }

    void bindWidget(AppWidgetProviderInfo info) {
        try {
            int id = host.allocateAppWidgetId();
            prefs.s.edit().putInt("pending_widget", id).putInt("pending_page", pager.page()).apply();
            if (widgetManager.bindAppWidgetIdIfAllowed(id, info.getProfile(), info.provider, null)) {
                configureWidget(id);
            } else {
                Intent ask = new Intent(AppWidgetManager.ACTION_APPWIDGET_BIND);
                ask.putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id);
                ask.putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, info.provider);
                ask.putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER_PROFILE, info.getProfile());
                startActivityForResult(ask, REQ_BIND);
            }
        } catch (RuntimeException e) {
            U.toast(this, "Ye widget add nahi ho paya");
        }
    }

    private void configureWidget(int id) {
        AppWidgetProviderInfo info = widgetManager.getAppWidgetInfo(id);
        if (info == null) {
            host.deleteAppWidgetId(id);
            return;
        }
        if (info.configure != null) {
            try {
                host.startAppWidgetConfigureActivityForResult(this, id, 0, REQ_CONFIG, null);
                return;
            } catch (RuntimeException ignored) {
                // no settings screen we may open: add the widget as it is
            }
        }
        placeWidget(id, info);
    }

    private void placeWidget(int id, AppWidgetProviderInfo info) {
        float cw = Math.max(1, (pager.getWidth() - dp(16)) / (float) prefs.cols());
        float ch = Math.max(1, (pager.getHeight() - dp(6)) / (float) prefs.rows());
        Prefs.Item item = new Prefs.Item();
        item.type = "sys";
        item.wid = id;
        item.w = U.clamp((int) Math.ceil(info.minWidth / cw), 1, prefs.cols());
        item.h = U.clamp((int) Math.ceil(info.minHeight / ch), 1, prefs.rows());
        prefs.place(item, prefs.s.getInt("pending_page", 0));
        prefs.saveLayout();
        rebuild();
        pager.setPage(item.page, false);
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        sync();
        int id = prefs.s.getInt("pending_widget", -1);
        if (request == REQ_BIND || request == REQ_CONFIG) {
            if (id == -1 || host == null) return;
            try {
                if (result != RESULT_OK) host.deleteAppWidgetId(id);
                else if (request == REQ_BIND) configureWidget(id);
                else {
                    AppWidgetProviderInfo info = widgetManager.getAppWidgetInfo(id);
                    if (info != null) placeWidget(id, info);
                }
            } catch (RuntimeException e) {
                U.toast(this, "Ye widget add nahi ho paya");
            }
        } else if (request == REQ_PHOTO && result == RESULT_OK && data != null && data.getData() != null) {
            savePhoto(prefs.s.getString("pending_photo", ""), data.getData());
        }
    }

    void pickPhoto(String id) {
        prefs.s.edit().putString("pending_photo", id).apply();
        Intent pick = new Intent(Intent.ACTION_GET_CONTENT).setType("image/*")
                .addCategory(Intent.CATEGORY_OPENABLE);
        try {
            startActivityForResult(pick, REQ_PHOTO);
        } catch (RuntimeException e) {
            U.toast(this, "Photo chunne wala app nahi mila");
        }
    }

    private void savePhoto(final String id, final Uri uri) {
        final String name = "photo_" + System.currentTimeMillis() + ".jpg";
        new Thread(() -> {
            final boolean ok = Art.importImage(getApplicationContext(), uri, new File(getFilesDir(), name), 1200);
            handler.post(() -> {
                sync();
                Prefs.Item item = prefs.byId(id);
                if (!ok || item == null) {
                    if (!ok) U.toast(this, "Photo nahi khul payi");
                    return;
                }
                if (item.data.length() > 0) new File(getFilesDir(), item.data).delete();
                item.data = name;
                prefs.saveLayout();
                if (!isDestroyed()) rebuild();
            });
        }).start();
    }

    private void ask(String title, String value, boolean manyLines, final Answer answer) {
        final EditText box = new EditText(this);
        box.setText(value);
        if (manyLines) {
            box.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                    | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
            box.setMinLines(4);
            box.setGravity(Gravity.TOP);
        } else {
            box.setSingleLine(true);
        }
        FrameLayout wrap = new FrameLayout(this);
        wrap.setPadding(dp(18), dp(6), dp(18), 0);
        wrap.addView(box);
        show(builder().setTitle(title).setView(wrap).setNegativeButton("Rehne do", null)
                .setPositiveButton("Save", (d, i) -> answer.text(box.getText().toString())));
    }

    private interface Answer {
        void text(String value);
    }

    void editNote(final String id) {
        Prefs.Item item = prefs.byId(id);
        if (item == null) return;
        ask("Note", item.data, true, value -> {
            Prefs.Item now = prefs.byId(id);
            if (now == null) return;
            now.data = value.length() > 2000 ? value.substring(0, 2000) : value;
            prefs.saveLayout();
            rebuild();
        });
    }

    private void rename(final String id) {
        Prefs.Item item = prefs.byId(id);
        if (item == null) return;
        ask("Folder ka naam", item.name, false, value -> {
            Prefs.Item now = prefs.byId(id);
            if (now == null) return;
            now.name = value.trim().length() == 0 ? "Folder" : value.trim();
            prefs.saveLayout();
            closeOverlay();
            rebuild();
        });
    }

    private void hide(Apps.AppInfo app) {
        sync();
        Set<String> hidden = prefs.hidden();
        hidden.add(app.key);
        prefs.setHidden(hidden);
        rebuild();
        if (drawerAdapter != null) drawerAdapter.filter(drawerSearch.getText().toString());
        U.toast(this, app.label + " chhupa diya. Settings se wapas la sakte ho.");
    }

    // ---------- app list and folders ----------

    /** Full screen layer behind the app list and open folders. */
    private final class Backdrop extends FrameLayout {
        private final boolean dim;
        private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);

        Backdrop(Context c, boolean dim) {
            super(c);
            this.dim = dim;
            setWillNotDraw(false);
            setClickable(true);
            setFocusableInTouchMode(true);
        }

        @Override
        protected void onDraw(Canvas c) {
            if (dim) {
                c.drawColor(0x99000000);
                return;
            }
            boolean blurred = look.blur && look.blurred != null;
            if (blurred) {
                c.drawBitmap(look.blurred, null, new android.graphics.Rect(0, 0, getWidth(), getHeight()), paint);
            }
            int base = look.t.lightLook() ? 0xFFF4F5FA : U.over(0x80000000, look.t.bg1);
            c.drawColor(U.alpha(base, blurred ? 0xC4 : 0xF4));
        }
    }

    private void showOverlay(View layer, String kind) {
        overlay = layer;
        overlayKind = kind;
        root.addView(layer, fill());
        if (prefs.moving()) {
            layer.setAlpha(0);
            layer.setTranslationY(kind.equals("drawer") ? dp(90) : 0);
            if (kind.equals("folder")) {
                layer.setScaleX(0.92f);
                layer.setScaleY(0.92f);
            }
            layer.animate().alpha(1).translationY(0).scaleX(1).scaleY(1).setDuration(230)
                    .setInterpolator(prefs.fx("spring") ? new OvershootInterpolator(0.8f)
                            : new DecelerateInterpolator()).start();
        }
    }

    void closeOverlay() {
        if (overlay == null) return;
        InputMethodManager keyboard = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (keyboard != null) keyboard.hideSoftInputFromWindow(root.getWindowToken(), 0);
        root.removeView(overlay);
        overlay = null;
        overlayKind = "";
        drawerGrid = null;
        drawerSearch = null;
        drawerAdapter = null;
        content.setVisibility(View.VISIBLE);
    }

    void openDrawer(boolean search) {
        if (overlay != null || dragCell != null) return;
        Backdrop layer = new Backdrop(this, false);
        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setPadding(insetLeft + dp(10), insetTop + dp(10), insetRight + dp(10), insetBottom);
        Theme t = look.t;
        int ink = t.lightLook() ? 0xFF1B1F2A : 0xFFFFFFFF;
        drawerSearch = new EditText(this);
        drawerSearch.setHint("App dhoondo…");
        drawerSearch.setSingleLine(true);
        drawerSearch.setTextColor(ink);
        drawerSearch.setHintTextColor(U.alpha(ink, 0x90));
        drawerSearch.setImeOptions(EditorInfo.IME_ACTION_SEARCH | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        drawerSearch.setPadding(dp(18), dp(13), dp(18), dp(13));
        GradientDrawable field = new GradientDrawable();
        field.setColor(U.alpha(ink, 0x1E));
        field.setCornerRadius(dp(Math.min(24, t.radius)));
        field.setStroke(dp(1), U.alpha(t.accent, 0x80));
        drawerSearch.setBackground(field);
        column.addView(drawerSearch, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        drawerGrid = new GridView(this);
        drawerGrid.setNumColumns(prefs.cols());
        drawerGrid.setSelector(new ColorDrawable(0));
        drawerGrid.setClipToPadding(false);
        drawerGrid.setPadding(0, dp(10), 0, getResources().getDisplayMetrics().heightPixels * 2 / 5);
        drawerGrid.setVerticalScrollBarEnabled(false);
        drawerAdapter = new DrawerAdapter(ink);
        drawerGrid.setAdapter(drawerAdapter);
        drawerAdapter.filter("");
        drawerGrid.setOnItemClickListener((parent, view, position, id) -> apps.launch(this,
                drawerAdapter.shown.get(position), view, prefs.moving()));
        drawerGrid.setOnItemLongClickListener((parent, view, position, id) -> {
            drawerMenu(drawerAdapter.shown.get(position));
            return true;
        });
        column.addView(drawerGrid, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        layer.addView(column, fill());
        drawerSearch.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                if (drawerAdapter != null) drawerAdapter.filter(s.toString());
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });
        drawerSearch.setOnEditorActionListener((v, action, event) -> {
            if (drawerAdapter != null && !drawerAdapter.shown.isEmpty()) {
                apps.launch(this, drawerAdapter.shown.get(0), v, prefs.moving());
            }
            return true;
        });
        showOverlay(layer, "drawer");
        content.setVisibility(View.INVISIBLE);
        layer.requestFocus();
        if (search) {
            final EditText box = drawerSearch;
            box.postDelayed(() -> {
                if (box != drawerSearch) return;
                box.requestFocus();
                InputMethodManager keyboard =
                        (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
                if (keyboard != null) keyboard.showSoftInput(box, InputMethodManager.SHOW_IMPLICIT);
            }, 250);
        }
    }

    private final class DrawerAdapter extends BaseAdapter {
        ArrayList<Apps.AppInfo> shown = new ArrayList<Apps.AppInfo>();
        private final int ink;

        DrawerAdapter(int ink) {
            this.ink = ink;
        }

        void filter(String query) {
            shown = apps.visible(prefs.hidden(), query);
            notifyDataSetChanged();
        }

        @Override
        public int getCount() {
            return shown.size();
        }

        @Override
        public Object getItem(int position) {
            return shown.get(position);
        }

        @Override
        public long getItemId(int position) {
            return position;
        }

        @Override
        public View getView(int position, View old, ViewGroup parent) {
            IconView v;
            if (old instanceof IconView) {
                v = (IconView) old;
            } else {
                v = new IconView(HomeActivity.this, look);
                v.setLayoutParams(new AbsListView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                        iconPixels() + dp(42)));
                v.options(iconPixels(), true, prefs.fx("spring"), prefs.moving());
                v.ink(ink);
            }
            Apps.AppInfo a = shown.get(position);
            v.app(apps.icon(a, look.t, iconPixels()), a.label);
            return v;
        }
    }

    private void drawerMenu(final Apps.AppInfo app) {
        List<String> l = new ArrayList<String>();
        List<Runnable> a = new ArrayList<Runnable>();
        add(l, a, "Home screen par lagao", () -> addToHome(app));
        add(l, a, "Dock me lagao", () -> addToDock(app));
        add(l, a, "Is list me chhupao", () -> hide(app));
        add(l, a, "App info", () -> apps.details(this, app));
        add(l, a, "Uninstall karo", () -> apps.uninstall(this, app));
        menu(app.label, l, a);
    }

    void addToHome(Apps.AppInfo app) {
        sync();
        Prefs.Item item = appItem(app.key);
        prefs.place(item, pager.page());
        prefs.saveLayout();
        closeOverlay();
        rebuild();
        pager.setPage(item.page, false);
    }

    private void addToDock(Apps.AppInfo app) {
        sync();
        int[] spot = prefs.space(Prefs.DOCK, 1, 1, null);
        if (spot == null) {
            U.toast(this, "Dock bhara hua hai. Pehle ek icon hatao.");
            return;
        }
        Prefs.Item item = appItem(app.key);
        item.page = Prefs.DOCK;
        item.x = spot[0];
        prefs.items.add(item);
        prefs.saveLayout();
        closeOverlay();
        rebuild();
    }

    void openFolder(final String id) {
        final Prefs.Item folder = prefs.byId(id);
        if (folder == null || overlay != null) return;
        folderId = id;
        folderApps = contents(folder);
        Backdrop layer = new Backdrop(this, true);
        layer.setOnClickListener(v -> closeOverlay());
        Draw.Panel card = new Draw.Panel(this, look, 1);
        card.setClickable(true);
        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setPadding(dp(14), dp(16), dp(14), dp(16));
        TextView title = new TextView(this);
        title.setText(folder.name + "  ✎");
        title.setTextSize(19);
        title.setTypeface(look.t.bold());
        title.setTextColor(look.t.text);
        title.setGravity(Gravity.CENTER);
        title.setPadding(0, 0, 0, dp(12));
        title.setOnClickListener(v -> rename(id));
        column.addView(title);
        LinearLayout row = null;
        int shown = 0;
        for (final String key : folder.apps) {
            final Apps.AppInfo a = apps.get(key);
            if (a == null) continue;
            if (shown % 4 == 0) {
                row = new LinearLayout(this);
                column.addView(row);
            }
            final IconView icon = iconFor(a, true);
            icon.setOnClickListener(v -> apps.launch(this, a, icon, prefs.moving()));
            icon.setOnLongClickListener(v -> {
                List<String> l = new ArrayList<String>();
                List<Runnable> actions = new ArrayList<Runnable>();
                add(l, actions, "Folder se nikalo", () -> takeOut(id, key));
                add(l, actions, "App info", () -> apps.details(this, a));
                add(l, actions, "Uninstall karo", () -> apps.uninstall(this, a));
                menu(a.label, l, actions);
                return true;
            });
            row.addView(icon, new LinearLayout.LayoutParams(0, iconPixels() + dp(42), 1));
            shown++;
        }
        for (int i = shown; row != null && i % 4 != 0; i++) {
            row.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1));
        }
        ScrollView scroll = new ScrollView(this);
        scroll.addView(column);
        card.addView(scroll);
        FrameLayout.LayoutParams size = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER);
        size.setMargins(dp(22), dp(60), dp(22), dp(60));
        layer.addView(card, size);
        showOverlay(layer, "folder");
    }

    private String contents(Prefs.Item folder) {
        StringBuilder s = new StringBuilder();
        for (String key : folder.apps) if (apps.get(key) != null) s.append(key).append(';');
        return s.toString();
    }

    private void takeOut(String id, String key) {
        Prefs.Item folder = prefs.byId(id);
        if (folder == null) return;
        folder.apps.remove(key);
        Prefs.Item item = appItem(key);
        int page = folder.page == Prefs.DOCK ? pager.page() : folder.page;
        collapse(folder);
        prefs.place(item, page);
        prefs.saveLayout();
        closeOverlay();
        rebuild();
    }
}
