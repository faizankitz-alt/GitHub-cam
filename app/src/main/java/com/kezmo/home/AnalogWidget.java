package com.kezmo.home;

import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.Context;

/** Analog clock widget that also works on other launchers. */
public class AnalogWidget extends AppWidgetProvider {
    @Override
    public void onUpdate(Context context, AppWidgetManager manager, int[] ids) {
        for (int id : ids) manager.updateAppWidget(id, ClockWidget.views(context, R.layout.widget_analog));
    }
}
