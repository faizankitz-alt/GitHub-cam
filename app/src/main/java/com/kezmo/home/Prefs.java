package com.kezmo.home;

import android.animation.ValueAnimator;
import android.app.ActivityManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.PowerManager;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;

/** All saved settings and the home screen layout. */
final class Prefs {
    static final int DOCK = -1;
    static final int MAX_PAGES = 8;

    /** One thing on the home screen: app, folder, our widget, or another app's widget. */
    static final class Item {
        String id = Long.toString(System.nanoTime(), 36) + Integer.toString((int) (Math.random() * 100000), 36);
        String type = "app";
        int page, x, y, w = 1, h = 1;
        String key = "";
        String name = "";
        String kind = "";
        String data = "";
        int wid = -1;
        int style = 0;
        final ArrayList<String> apps = new ArrayList<String>();

        JSONObject json() throws JSONException {
            JSONObject o = new JSONObject();
            o.put("id", id).put("type", type).put("page", page).put("x", x).put("y", y).put("w", w).put("h", h);
            o.put("key", key).put("name", name).put("kind", kind).put("data", data).put("wid", wid)
                    .put("style", style);
            JSONArray a = new JSONArray();
            for (String s : apps) a.put(s);
            o.put("apps", a);
            return o;
        }

        static Item from(JSONObject o) {
            Item i = new Item();
            i.id = o.optString("id", i.id);
            i.type = o.optString("type", "app");
            i.page = U.clamp(o.optInt("page", 0), DOCK, 31);
            i.x = U.clamp(o.optInt("x", 0), 0, 11);
            i.y = U.clamp(o.optInt("y", 0), 0, 11);
            i.w = U.clamp(o.optInt("w", 1), 1, 6);
            i.h = U.clamp(o.optInt("h", 1), 1, 7);
            i.key = o.optString("key", "");
            i.name = o.optString("name", "");
            i.kind = o.optString("kind", "");
            i.data = o.optString("data", "");
            i.wid = o.optInt("wid", -1);
            i.style = U.clamp(o.optInt("style", 0), 0, 2);
            JSONArray a = o.optJSONArray("apps");
            if (a != null) for (int n = 0; n < a.length(); n++) i.apps.add(a.optString(n));
            return i;
        }
    }

    final Context c;
    final SharedPreferences s;
    int pages = 1;
    final ArrayList<Item> items = new ArrayList<Item>();

    Prefs(Context context) {
        c = context.getApplicationContext();
        s = c.getSharedPreferences("home", Context.MODE_PRIVATE);
        loadLayout();
    }

    // ---------- settings ----------

    String themeId() {
        return App.safeMode ? "black" : s.getString("theme", "glass");
    }

    /** The chosen theme with the user's own edits applied. */
    Theme themed() {
        Theme t = Theme.byId(themeId());
        if (App.safeMode) return t;
        String p = "o_" + t.id + "_";
        if (s.contains(p + "accent")) t.accent = s.getInt(p + "accent", t.accent);
        if (s.contains(p + "radius")) t.radius = s.getInt(p + "radius", t.radius);
        if (s.contains(p + "alpha")) t.panel = U.alpha(t.panel, U.clamp(s.getInt(p + "alpha", 128), 0, 255));
        if (s.contains(p + "font")) t.font = s.getString(p + "font", t.font);
        if (s.contains(p + "shape")) t.shape = s.getInt(p + "shape", t.shape);
        return t;
    }

    void resetTheme(String id) {
        SharedPreferences.Editor e = s.edit();
        for (String k : new String[]{"accent", "radius", "alpha", "font", "shape"}) e.remove("o_" + id + "_" + k);
        e.apply();
    }

    boolean ultraWanted() {
        return s.getBoolean("ultra", false);
    }

    boolean lowRam() {
        ActivityManager am = (ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE);
        return am != null && am.isLowRamDevice();
    }

    boolean powerSave() {
        PowerManager pm = (PowerManager) c.getSystemService(Context.POWER_SERVICE);
        return pm != null && pm.isPowerSaveMode();
    }

    /** Ultra only really runs when the phone can afford it. */
    boolean ultraActive() {
        return !App.safeMode && ultraWanted() && !powerSave() && !lowRam();
    }

    boolean moving() {
        if (App.safeMode || !s.getBoolean("motion", true)) return false;
        return Build.VERSION.SDK_INT < 26 || ValueAnimator.areAnimatorsEnabled();
    }

    boolean fx(String name) {
        return !App.safeMode && s.getBoolean("fx_" + name, !name.equals("float"));
    }

    boolean labels() {
        return s.getBoolean("labels", true);
    }

    int iconScale() {
        return U.clamp(s.getInt("iconScale", 100), 70, 130);
    }

    int cols() {
        return U.clamp(s.getInt("cols", 4), 4, 6);
    }

    int rows() {
        return U.clamp(s.getInt("rows", 5), 5, 7);
    }

    String wall() {
        return App.safeMode ? "theme" : s.getString("wall", "theme");
    }

    Set<String> hidden() {
        return new HashSet<String>(s.getStringSet("hidden", new HashSet<String>()));
    }

    void setHidden(Set<String> set) {
        s.edit().putStringSet("hidden", new HashSet<String>(set)).apply();
        bump();
    }

    /** Changes whenever the home screen has to rebuild itself. */
    int stamp() {
        return s.getInt("stamp", 0);
    }

    void bump() {
        s.edit().putInt("stamp", stamp() + 1).apply();
    }

    void put(String key, boolean v) {
        s.edit().putBoolean(key, v).apply();
        bump();
    }

    void put(String key, int v) {
        s.edit().putInt(key, v).apply();
        bump();
    }

    void put(String key, String v) {
        s.edit().putString(key, v).apply();
        bump();
    }

    // ---------- layout ----------

    boolean hasLayout() {
        return s.contains("layout");
    }

    void loadLayout() {
        items.clear();
        pages = 1;
        String text = s.getString("layout", null);
        if (text == null) return;
        try {
            read(new JSONObject(text));
        } catch (JSONException e) {
            items.clear();
            pages = 1;
        }
    }

    private void read(JSONObject o) throws JSONException {
        JSONArray a = o.getJSONArray("items");
        items.clear();
        pages = U.clamp(o.optInt("pages", 1), 1, 32);
        for (int i = 0; i < a.length(); i++) {
            Item it = Item.from(a.getJSONObject(i));
            items.add(it);
            if (it.page >= pages) pages = it.page + 1;
        }
    }

    private JSONObject layoutJson() throws JSONException {
        JSONArray a = new JSONArray();
        for (Item i : items) a.put(i.json());
        return new JSONObject().put("pages", pages).put("items", a);
    }

    void saveLayout() {
        try {
            s.edit().putString("layout", layoutJson().toString()).apply();
        } catch (JSONException ignored) {
        }
    }

    void backupLayout() {
        String now = s.getString("layout", null);
        if (now != null) s.edit().putString("layout_prev", now).apply();
    }

    boolean restorePrevious() {
        String old = s.getString("layout_prev", null);
        if (old == null) return false;
        String now = s.getString("layout", null);
        s.edit().putString("layout", old).putString("layout_prev", now).apply();
        loadLayout();
        fit();
        saveLayout();
        bump();
        return true;
    }

    Item byId(String id) {
        for (Item i : items) if (i.id.equals(id)) return i;
        return null;
    }

    boolean free(int page, int x, int y, int w, int h, Item ignore) {
        int cols = cols(), rows = page == DOCK ? 1 : rows();
        if (x < 0 || y < 0 || x + w > cols || y + h > rows) return false;
        for (Item i : items) {
            if (i == ignore || i.page != page) continue;
            if (x < i.x + i.w && i.x < x + w && y < i.y + i.h && i.y < y + h) return false;
        }
        return true;
    }

    int[] space(int page, int w, int h, Item ignore) {
        int rows = page == DOCK ? 1 : rows();
        for (int y = 0; y + h <= rows; y++)
            for (int x = 0; x + w <= cols(); x++)
                if (free(page, x, y, w, h, ignore)) return new int[]{x, y};
        return null;
    }

    /** Puts an item on the wanted page, or the first page with room, or a new page. */
    void place(Item it, int wanted) {
        it.w = Math.min(it.w, cols());
        it.h = Math.min(it.h, rows());
        wanted = U.clamp(wanted, 0, pages - 1);
        int[] spot = space(wanted, it.w, it.h, it);
        int page = wanted;
        for (int p = 0; spot == null && p < pages; p++) {
            spot = space(p, it.w, it.h, it);
            page = p;
        }
        if (spot == null) {
            page = pages++;
            spot = new int[]{0, 0};
        }
        it.page = page;
        it.x = spot[0];
        it.y = spot[1];
        if (!items.contains(it)) items.add(it);
    }

    /** Re-arranges anything that no longer fits, for example after the grid changes. Nothing is dropped. */
    void fit() {
        ArrayList<Item> all = new ArrayList<Item>(items);
        items.clear();
        ArrayList<Item> moved = new ArrayList<Item>();
        for (Item i : all) {
            i.w = Math.min(i.w, cols());
            i.h = Math.min(i.h, i.page == DOCK ? 1 : rows());
            if (free(i.page, i.x, i.y, i.w, i.h, i)) items.add(i);
            else moved.add(i);
        }
        for (Item i : moved) {
            if (i.page == DOCK) {
                int[] spot = space(DOCK, 1, 1, i);
                if (spot != null) {
                    i.x = spot[0];
                    i.y = 0;
                    items.add(i);
                    continue;
                }
                i.page = 0;
            }
            place(i, i.page);
        }
    }

    // ---------- backup ----------

    String export() {
        try {
            JSONObject settings = new JSONObject();
            for (Map.Entry<String, ?> e : s.getAll().entrySet()) {
                String k = e.getKey();
                if (k.startsWith("layout") || k.equals("stamp") || k.startsWith("pending")) continue;
                Object v = e.getValue();
                if (v instanceof Set) {
                    JSONArray a = new JSONArray();
                    for (Object x : (Set<?>) v) a.put(x);
                    v = a;
                }
                settings.put(k, v);
            }
            return new JSONObject().put("app", "kezmo-home").put("version", 1).put("settings", settings)
                    .put("layout", layoutJson()).toString(2);
        } catch (JSONException e) {
            return null;
        }
    }

    /** Returns false and changes nothing if the text is not one of our backups. */
    boolean importBackup(String text) {
        try {
            JSONObject o = new JSONObject(text);
            if (!"kezmo-home".equals(o.optString("app"))) return false;
            JSONObject settings = o.getJSONObject("settings");
            JSONObject layout = o.getJSONObject("layout");
            JSONArray array = layout.getJSONArray("items");
            for (int i = 0; i < array.length(); i++) array.getJSONObject(i);
            backupLayout();
            SharedPreferences.Editor e = s.edit();
            for (Iterator<String> it = settings.keys(); it.hasNext(); ) {
                String k = it.next();
                if (k.startsWith("layout") || k.equals("stamp") || k.startsWith("pending")) continue;
                Object v = settings.get(k);
                if (isBooleanKey(k)) {
                    if (v instanceof Boolean) e.putBoolean(k, (Boolean) v);
                } else if (isNumberKey(k)) {
                    if (v instanceof Number) e.putInt(k, ((Number) v).intValue());
                } else if (k.equals("hidden")) {
                    if (v instanceof JSONArray) {
                        HashSet<String> set = new HashSet<String>();
                        for (int n = 0; n < ((JSONArray) v).length(); n++) set.add(((JSONArray) v).getString(n));
                        e.putStringSet(k, set);
                    }
                } else if (v instanceof String) {
                    e.putString(k, (String) v);
                }
            }
            e.commit();
            read(layout);
            // Widgets from other apps are tied to one phone's widget numbers, so they cannot be restored.
            for (int i = items.size() - 1; i >= 0; i--) if (items.get(i).type.equals("sys")) items.remove(i);
            fit();
            saveLayout();
            bump();
            return true;
        } catch (JSONException e) {
            return false;
        }
    }

    private static boolean isBooleanKey(String k) {
        return k.equals("ultra") || k.equals("motion") || k.equals("labels") || k.startsWith("fx_");
    }

    private static boolean isNumberKey(String k) {
        return k.equals("cols") || k.equals("rows") || k.equals("iconScale") || (k.startsWith("o_")
                && (k.endsWith("_accent") || k.endsWith("_radius") || k.endsWith("_alpha") || k.endsWith("_shape")));
    }
}
