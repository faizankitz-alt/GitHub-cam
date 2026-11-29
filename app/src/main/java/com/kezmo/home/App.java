package com.kezmo.home;

import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;

/** Counts quick repeated crashes so a bad setting can never lock the user out of the phone. */
public class App extends Application {
    static volatile boolean safeMode;

    @Override
    public void onCreate() {
        super.onCreate();
        final SharedPreferences p = getSharedPreferences("crash", MODE_PRIVATE);
        safeMode = p.getInt("count", 0) >= 2 && System.currentTimeMillis() - p.getLong("time", 0) < 120000;
        final Thread.UncaughtExceptionHandler old = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler(new Thread.UncaughtExceptionHandler() {
            @Override
            public void uncaughtException(Thread thread, Throwable error) {
                long now = System.currentTimeMillis();
                int count = now - p.getLong("time", 0) < 60000 ? p.getInt("count", 0) : 0;
                p.edit().putInt("count", count + 1).putLong("time", now).commit();
                if (old != null) old.uncaughtException(thread, error);
            }
        });
    }

    static void stable(Context c) {
        c.getSharedPreferences("crash", MODE_PRIVATE).edit().clear().apply();
    }
}
