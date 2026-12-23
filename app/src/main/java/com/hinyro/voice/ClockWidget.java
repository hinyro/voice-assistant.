package com.hinyro.voice;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.Context;
import android.content.Intent;
import android.provider.AlarmClock;
import android.widget.RemoteViews;

/** Часы на рабочем столе: кнопка слушает команду, нажатие на часы открывает будильники. */
public class ClockWidget extends AppWidgetProvider {
    @Override
    public void onUpdate(Context c, AppWidgetManager manager, int[] ids) {
        RemoteViews views = new RemoteViews(c.getPackageName(), R.layout.widget_clock);
        views.setOnClickPendingIntent(R.id.talk, PendingIntent.getActivity(c, 2,
                new Intent(c, MainActivity.class).setAction("listen").putExtra("listen", true),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));
        views.setOnClickPendingIntent(R.id.card, PendingIntent.getActivity(c, 3,
                new Intent(AlarmClock.ACTION_SHOW_ALARMS), PendingIntent.FLAG_IMMUTABLE));
        manager.updateAppWidget(ids, views);
    }
}
