package com.kezmo.home;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.Context;
import android.content.Intent;
import android.widget.RemoteViews;

/** Digital clock widget that also works on other launchers. Android itself keeps the time current. */
public class ClockWidget extends AppWidgetProvider {
    @Override
    public void onUpdate(Context context, AppWidgetManager manager, int[] ids) {
        for (int id : ids) manager.updateAppWidget(id, views(context, R.layout.widget_clock));
    }

    static RemoteViews views(Context context, int layout) {
        RemoteViews v = new RemoteViews(context.getPackageName(), layout);
        PendingIntent open = PendingIntent.getActivity(context, 0, new Intent(context, SettingsActivity.class),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        v.setOnClickPendingIntent(R.id.widget_root, open);
        return v;
    }
}
