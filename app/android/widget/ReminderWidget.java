package com.bearbaby.webos;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.widget.RemoteViews;

import java.util.Calendar;
import java.util.List;

/** 桌面小工具「熊寶貼心提醒」：30 天內提醒（可上下滑動）、今日分海、今日風浪 */
public class ReminderWidget extends AppWidgetProvider {
    private static final int[] ROOT_BG = {R.drawable.widget_bg_dawn, R.drawable.widget_bg_day, R.drawable.widget_bg_dusk, R.drawable.widget_bg_night};
    private static final int[] TIDE_BG = {R.drawable.widget_tide_dawn, R.drawable.widget_tide_day, R.drawable.widget_tide_dusk, R.drawable.widget_tide_night};
    private static final int[] WX_BG = {R.drawable.widget_wx_dawn, R.drawable.widget_wx_day, R.drawable.widget_wx_dusk, R.drawable.widget_wx_night};

    private static final String ACT_RETRY = "com.bearbaby.webos.WIDGET_RETRY";
    private static final long[] RETRY_MIN = {1, 2, 5, 10, 30};
    private static volatile int tries = 0;

    @Override
    public void onUpdate(Context context, AppWidgetManager manager, int[] ids) {
        render(context);
        if (WidgetData.needFetch(context) || (WidgetData.needSync() || WidgetData.memReminders == null)) load(context.getApplicationContext(), goAsync());
    }

    @Override
    public void onAppWidgetOptionsChanged(Context context, AppWidgetManager manager,
                                          int id, Bundle options) {
        // Reapply the collection when the launcher resizes or rotates a widget.
        render(context);
        if (WidgetData.needFetch(context) || (WidgetData.needSync() || WidgetData.memReminders == null))
            load(context.getApplicationContext(), goAsync());
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent != null && ACT_RETRY.equals(intent.getAction())) {   /* 讀不到時的自動重試 */
            load(context.getApplicationContext(), goAsync());
            return;
        }
        super.onReceive(context, intent);
    }

    /** App 離開時、改選地區後呼叫 */
    public static void refresh(Context context) {
        final Context app = context.getApplicationContext();
        if (ids(app).length == 0) return;
        render(app);
        if ((WidgetData.needSync() || WidgetData.memReminders == null) || WidgetData.needFetch(app)) load(app, null);
    }

    /* 風浪與分海／提醒同時讀（直接讀雲端，不存手機），各自讀到就先畫上去；讀不到就排時間自動再試 */
    private static void load(final Context app, final PendingResult pending) {
        new Thread(new Runnable() {
            @Override
            public void run() {
                Thread wx = null;
                try {
                    if (WidgetData.needFetch(app)) {
                        wx = new Thread(new Runnable() {
                            @Override
                            public void run() {
                                try { WidgetData.fetchWeather(app); } catch (Throwable ignored) {}
                                try { render(app); } catch (Throwable ignored) {}
                            }
                        });
                        wx.start();
                    }
                    try { BgSync.run(app); } catch (Throwable ignored) {}
                    render(app);
                    if (wx != null) { try { wx.join(8500); } catch (InterruptedException e) { Thread.currentThread().interrupt(); } }
                    WidgetData.Weather forecast = WidgetData.weather(app);
                    boolean miss = WidgetData.memTide == null || WidgetData.memReminders == null || forecast == null || !forecast.hasForecast || !forecast.hasWave;
                    if (miss) retry(app); else tries = 0;
                    render(app);
                } catch (Throwable ignored) {
                } finally {
                    if (pending != null) { try { pending.finish(); } catch (Throwable ignored) {} }
                }
            }
        }).start();
    }

    private static void retry(Context context) {
        if (tries >= RETRY_MIN.length) return;
        long at = System.currentTimeMillis() + RETRY_MIN[tries] * 60000L;
        tries++;
        try {
            Intent intent = new Intent(context, ReminderWidget.class);
            intent.setAction(ACT_RETRY);
            PendingIntent pi = PendingIntent.getBroadcast(context, 8, intent, immutable());
            AlarmManager alarm = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
            if (alarm != null) alarm.set(AlarmManager.RTC, at, pi);
        } catch (Exception ignored) {
        }
    }

    /* 還在讀、自動再試中、試完仍讀不到，三種說法 */
    private static String waitText(boolean wx) {
        if (tries == 0) return wx ? "正在讀取風浪天氣…" : "正在讀取…";
        if (tries < RETRY_MIN.length) return "暫時讀不到，" + RETRY_MIN[tries - 1] + " 分鐘後自動再讀";
        return "讀不到資料，請確認網路，或打開一次熊寶WebOS";
    }

    private static int[] ids(Context context) {
        try {
            int[] ids = AppWidgetManager.getInstance(context).getAppWidgetIds(new ComponentName(context, ReminderWidget.class));
            return ids == null ? new int[0] : ids;
        } catch (Exception e) {
            return new int[0];
        }
    }

    private static int immutable() {
        return PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M ? PendingIntent.FLAG_IMMUTABLE : 0);
    }

    private static PendingIntent openApp(Context context, String view, int code) {
        Intent open = new Intent(context, MainActivity.class);
        open.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        if (view != null) open.putExtra("xbView", view);
        return PendingIntent.getActivity(context, code, open, immutable());
    }

    private static void append(SpannableStringBuilder b, String text, int color, boolean bold) {
        int start = b.length();
        b.append(text);
        b.setSpan(new ForegroundColorSpan(color), start, b.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        if (bold) b.setSpan(new StyleSpan(Typeface.BOLD), start, b.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
    }

    private static String join(List<String> list) {
        StringBuilder b = new StringBuilder();
        for (String s : list) { if (b.length() > 0) b.append("、"); b.append(s); }
        return b.toString();
    }

    static Intent destination(String view) {
        return new Intent().putExtra("xbWidgetView", view);
    }

    /** 小工具目前的內容寬、高（dp，已扣掉外框留白與標題列）；桌面沒提供尺寸時用預設大小 */
    static float[] contentSize(Context context, int id) {
        float w = 0, h = 0;
        try {
            Bundle o = AppWidgetManager.getInstance(context).getAppWidgetOptions(id);
            boolean land = context.getResources().getConfiguration().orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE;
            w = o.getInt(land ? AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH : AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH);
            h = o.getInt(land ? AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT : AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT);
        } catch (Exception ignored) {}
        if (w < 100) w = 360;
        if (h < 100) h = 300;
        float font = context.getResources().getConfiguration().fontScale;
        return new float[]{w - 24, h - 9 - Math.max(25, 25 * font) - 4 - 10 - 1};
    }

    /** 寬度夠時，標題與日期排同一行，省下高度給月曆 */
    static boolean wide(Context context, float wDp) {
        return wDp / Math.max(1f, context.getResources().getConfiguration().fontScale) >= 380;
    }

    /** 量一列實際會佔的高度（dp） */
    static float rowHeight(Context context, RemoteViews row, float wDp, float fallback) {
        try {
            float d = context.getResources().getDisplayMetrics().density;
            android.view.View v = row.apply(context, new android.widget.FrameLayout(context));
            v.measure(android.view.View.MeasureSpec.makeMeasureSpec(Math.round(wDp * d), android.view.View.MeasureSpec.EXACTLY),
                android.view.View.MeasureSpec.makeMeasureSpec(0, android.view.View.MeasureSpec.UNSPECIFIED));
            return v.getMeasuredHeight() / d;
        } catch (Throwable e) {
            return fallback;
        }
    }

    static RemoteViews calendarRow(Context context, float wDp, float hDp) {
        RemoteViews v = new RemoteViews(context.getPackageName(), R.layout.widget_calendar);
        /* 月曆（與 WebOS／鎖屏同一版型：上日期下彩色多行資訊） */
        try {
            org.json.JSONObject cal = null;
            try { cal = new org.json.JSONObject(WidgetData.memCal == null ? "{}" : WidgetData.memCal); } catch (Exception ignored) {}
            java.util.Calendar nowCal = java.util.Calendar.getInstance(WidgetData.TPE);
            Bitmap calBmp = CalDraw.calendarBitmap(wDp, hDp, Math.min(context.getResources().getDisplayMetrics().density, 1100f / wDp), nowCal.get(java.util.Calendar.YEAR),
                nowCal.get(java.util.Calendar.MONTH) + 1,
                cal == null ? null : cal.optJSONObject("marks"), WidgetData.today());
            v.setImageViewBitmap(R.id.calImg, calBmp);
        } catch (Throwable ignored) {
            RemoteViews error = new RemoteViews(context.getPackageName(), R.layout.widget_empty);
            error.setTextViewText(R.id.empty, "月曆暫時無法顯示，點此開啟");
            error.setTextColor(R.id.empty, WidgetData.sub(WidgetData.period()));
            error.setOnClickFillInIntent(R.id.empty, destination("calendar"));
            return error;
        }
        v.setOnClickFillInIntent(R.id.calImg, destination("calendar"));

        return v;
    }

    static RemoteViews conditionsRow(Context context, int p, boolean wide) {
        RemoteViews v = new RemoteViews(context.getPackageName(), wide ? R.layout.widget_conditions_wide : R.layout.widget_conditions);
        v.setInt(R.id.tideBox, "setBackgroundResource", TIDE_BG[p]);
        v.setInt(R.id.wxBox, "setBackgroundResource", WX_BG[p]);
        String today = "今日（" + WidgetData.monthDay(WidgetData.today()) + "）";
        /* 今日分海 */
        v.setTextColor(R.id.tideTitle, WidgetData.text(p));
        v.setTextViewText(R.id.tideDate, today);
        v.setTextColor(R.id.tideDate, WidgetData.sub(p));
        SpannableStringBuilder t = new SpannableStringBuilder();
        List<List<String>> tide = WidgetData.tide(context);
        if (tide == null) {
            append(t, waitText(false), WidgetData.sub(p), false);
        } else if (tide.get(0).isEmpty() && tide.get(1).isEmpty() && tide.get(2).isEmpty()) {
            append(t, "今日暫無分海資料", WidgetData.sub(p), false);
        } else {
            if (!tide.get(0).isEmpty()) append(t, "緩慢分海 " + join(tide.get(0)), WidgetData.sep(p), true);
            if (!tide.get(1).isEmpty()) { if (t.length() > 0) t.append("\n"); append(t, "緩慢合海 " + join(tide.get(1)), WidgetData.mer(p), true); }
            List<String> safe = tide.get(2);
            for (int i = 0; i < safe.size(); i++) {
                if (t.length() > 0) t.append("\n");
                append(t, i == 0 ? "安全通行 " : "　　　　 ", WidgetData.sub(p), false);
                append(t, safe.get(i), WidgetData.text(p), false);
            }
        }
        v.setTextViewText(R.id.tideBody, t);
        v.setOnClickFillInIntent(R.id.tideBox, destination("split"));

        /* 今日風浪 */
        v.setTextViewText(R.id.wxTitle, "🌬️ " + WidgetData.area(context) + "風浪▾");
        v.setTextColor(R.id.wxTitle, WidgetData.text(p));
        v.setTextViewText(R.id.wxDate, today);
        v.setTextColor(R.id.wxDate, WidgetData.sub(p));
        SpannableStringBuilder w = new SpannableStringBuilder();
        WidgetData.Weather wx = WidgetData.weather(context);
        if (wx == null) {
            append(w, waitText(true), WidgetData.sub(p), false);
        } else {
            append(w, wx.icon + " " + wx.sky + " " + wx.temp + "\n", WidgetData.text(p), false);
            append(w, wx.wind + (wx.rain >= 0 ? "・☔" + wx.rain + "%" : "") + "\n", WidgetData.text(p), false);
            append(w, wx.wave + "\n", WidgetData.text(p), false);
            append(w, wx.riskText, WidgetData.risk(wx.riskLevel, p), true);
        }
        v.setTextViewText(R.id.wxBody, w);
        v.setOnClickFillInIntent(R.id.wxBox, destination("wx"));
        v.setOnClickFillInIntent(R.id.wxTitle, destination("area"));
        return v;
    }

    static void render(Context context) {
        int[] ids = ids(context);
        if (ids.length == 0) return;
        AppWidgetManager manager = AppWidgetManager.getInstance(context);
        int p = WidgetData.period();
        for (int id : ids) {
            RemoteViews v = new RemoteViews(context.getPackageName(), R.layout.reminder_widget);
            v.setInt(R.id.root, "setBackgroundResource", ROOT_BG[p]);
            v.setTextColor(R.id.head, WidgetData.head(p));
            Intent svc = new Intent(context, ReminderListService.class);
            svc.putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id);
            // Stable per-widget identity preserves scrolling during data refreshes.
            svc.setData(Uri.parse("webos://widget/" + id));
            v.setRemoteAdapter(R.id.list, svc);
            Intent open = new Intent(context, AreaPickerActivity.class);
            open.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            int flags = PendingIntent.FLAG_UPDATE_CURRENT
                | (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ? PendingIntent.FLAG_MUTABLE : 0);
            v.setPendingIntentTemplate(R.id.list, PendingIntent.getActivity(context, 4, open, flags));
            v.setOnClickPendingIntent(R.id.headRow, openApp(context, "calendar", 0));
            manager.updateAppWidget(id, v);
        }
        manager.notifyAppWidgetViewDataChanged(ids, R.id.list);
        scheduleNext(context, ids);
    }

    /* 到下一個時段交界（05、07、17、19 點）與午夜再更新一次，顏色與「今日」才會準時切換 */
    private static void scheduleNext(Context context, int[] ids) {
        try {
            Calendar now = Calendar.getInstance(WidgetData.TPE);
            Calendar next = (Calendar) now.clone();
            next.set(Calendar.MINUTE, 0);
            next.set(Calendar.SECOND, 5);
            next.set(Calendar.MILLISECOND, 0);
            int h = now.get(Calendar.HOUR_OF_DAY), target = -1;
            for (int m : new int[]{5, 7, 17, 19, 24}) if (m > h) { target = m; break; }
            if (target == 24) { next.add(Calendar.DAY_OF_MONTH, 1); target = 0; }
            next.set(Calendar.HOUR_OF_DAY, target);
            Intent intent = new Intent(context, ReminderWidget.class);
            intent.setAction(AppWidgetManager.ACTION_APPWIDGET_UPDATE);
            intent.putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids);
            PendingIntent pi = PendingIntent.getBroadcast(context, 7, intent, immutable());
            AlarmManager alarm = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
            if (alarm != null) alarm.set(AlarmManager.RTC, next.getTimeInMillis(), pi);
        } catch (Exception ignored) {
        }
    }
}

