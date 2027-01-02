package com.bearbaby.webos;

import android.appwidget.AppWidgetManager;
import android.content.Context;
import android.content.Intent;
import android.widget.RemoteViews;
import android.widget.RemoteViewsService;

import java.util.ArrayList;
import java.util.List;

/** 小工具太矮時的可捲動版面：月曆、分海風浪（一般大小用 reminder_widget_fixed 固定版面） */
public class ReminderListService extends RemoteViewsService {
    @Override
    public RemoteViewsFactory onGetViewFactory(Intent intent) {
        return new Factory(getApplicationContext(), intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID));
    }

    static class Factory implements RemoteViewsFactory {
        private final Context context;
        private List<RemoteViews> rows = new ArrayList<>();

        private final int widgetId;

        Factory(Context context, int widgetId) { this.context = context; this.widgetId = widgetId; }

        @Override public void onCreate() { onDataSetChanged(); }

        @Override
        public void onDataSetChanged() {
            // Provider owns fetching/retry. Binding the list must never start another sync.
            List<RemoteViews> next = new ArrayList<>();
            int period = WidgetData.period();
            float[] size = ReminderWidget.widgetSize(context, widgetId);
            size = ReminderWidget.contentSize(context, size[0], size[1]);
            RemoteViews conditions = ReminderWidget.conditionsRow(context, period, ReminderWidget.wide(context, size[0]));
            next.add(ReminderWidget.calendarRow(context, size[0], size[1] - ReminderWidget.rowHeight(context, conditions, size[0], 110)));
            next.add(conditions);
            rows = next;
        }

        @Override public void onDestroy() { rows = new ArrayList<>(); }
        @Override public int getCount() { return rows.size(); }
        @Override public RemoteViews getViewAt(int position) {
            return position >= 0 && position < rows.size() ? rows.get(position) : null;
        }
        @Override public RemoteViews getLoadingView() { return null; }
        @Override public int getViewTypeCount() { return 6; }
        @Override public long getItemId(int position) { return position; }
        @Override public boolean hasStableIds() { return false; }
    }
}
