package com.bearbaby.webos;

import android.appwidget.AppWidgetManager;
import android.content.Context;
import android.content.Intent;
import android.widget.RemoteViews;
import android.widget.RemoteViewsService;

import java.util.ArrayList;
import java.util.List;

/** One scrollable collection keeps every section reachable at any widget height. */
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
            float[] size = ReminderWidget.contentSize(context, widgetId);
            boolean wide = ReminderWidget.wide(context, size[0]);
            List<WidgetData.Item> items = WidgetData.reminders(context);
            if (items == null || items.isEmpty()) {
                RemoteViews v = new RemoteViews(context.getPackageName(), R.layout.widget_empty);
                v.setTextViewText(R.id.empty, items == null ? "正在讀取提醒…" : "30 天內沒有提醒");
                v.setTextColor(R.id.empty, WidgetData.sub(period));
                v.setOnClickFillInIntent(R.id.empty, ReminderWidget.destination("calendar"));
                next.add(v);
            } else {
                for (WidgetData.Item it : items) {
                    RemoteViews v = new RemoteViews(context.getPackageName(), wide ? R.layout.widget_item_wide : R.layout.widget_item);
                    int color = WidgetData.category(it.cat, period);
                    v.setTextViewText(R.id.itemTitle, it.title);
                    v.setTextColor(R.id.itemTitle, color);
                    v.setTextViewText(R.id.itemWhen, it.when);
                    v.setTextColor(R.id.itemWhen, color);
                    v.setOnClickFillInIntent(R.id.itemRoot, ReminderWidget.destination("calendar"));
                    next.add(v);
                }
            }
            next.add(ReminderWidget.conditionsRow(context, period, wide));
            // 月曆用剩下的高度，讓整個小工具不用捲動就看得完；真的放不下才捲動。
            float left = size[1];
            for (int i = 0; i < next.size(); i++) left -= ReminderWidget.rowHeight(context, next.get(i), size[0], i == next.size() - 1 ? 110 : 28);
            next.add(0, ReminderWidget.calendarRow(context, size[0], left));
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
