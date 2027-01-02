package com.bearbaby.webos;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Bundle;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.widget.RemoteViews;

import java.util.Calendar;
import java.util.List;

/** 桌面小工具「熊寶貼心提醒」：月曆（填滿）、今日分海、今日風浪；提醒不另外列，只標在月曆格子上 */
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
                    boolean miss = WidgetData.memTide == null || WidgetData.memCal == null || WidgetData.memReminders == null || forecast == null || !forecast.hasForecast || !forecast.hasWave;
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

    /** 桌面回報的小工具寬、高（dp）；桌面沒提供尺寸時用預設大小 */
    static float[] widgetSize(Context context, int id) {
        float w = 0, h = 0;
        try {
            Bundle o = AppWidgetManager.getInstance(context).getAppWidgetOptions(id);
            boolean land = context.getResources().getConfiguration().orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE;
            w = o.getInt(land ? AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH : AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH);
            h = o.getInt(land ? AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT : AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT);
        } catch (Exception ignored) {}
        return new float[]{w < 100 ? 360 : w, h < 100 ? 300 : h};
    }

    /** 扣掉外框留白與標題列後的內容寬、高（dp） */
    static float[] contentSize(Context context, float w, float h) {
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

    private static final int[] DAYS = {R.id.d0, R.id.d1, R.id.d2, R.id.d3, R.id.d4, R.id.d5, R.id.d6};
    private static final int[] WEEK = {R.id.w0, R.id.w1, R.id.w2, R.id.w3, R.id.w4, R.id.w5, R.id.w6};
    private static final int[] CELL_BG = {R.drawable.widget_cell_dawn, R.drawable.widget_cell_day, R.drawable.widget_cell_dusk, R.drawable.widget_cell_night};
    private static final int[] BLANK_BG = {R.drawable.widget_blank_dawn, R.drawable.widget_blank_day, R.drawable.widget_blank_dusk, R.drawable.widget_blank_night};
    private static final int[] TODAY_BG = {R.drawable.widget_today_dawn, R.drawable.widget_today_day, R.drawable.widget_today_dusk, R.drawable.widget_today_night};

    /** 整個月的月曆：每一週、每一格由版面平均分配高度，不管桌面回報多大都剛好填滿、字不變形。
     *  wDp、hDp 是預估的一格大小，只影響字的清晰度與標籤放旁邊或下面 */
    private static void month(Context context, RemoteViews v, int p, float wDp, float hDp) {
        Calendar now = Calendar.getInstance(WidgetData.TPE);
        int year = now.get(Calendar.YEAR), month = now.get(Calendar.MONTH) + 1;
        v.setTextViewText(R.id.calTitle, "國曆 " + year + " 年 " + month + " 月");
        v.setTextColor(R.id.calTitle, WidgetData.head(p));
        for (int i = 0; i < 7; i++) v.setTextColor(WEEK[i], i == 0 || i == 6 ? WidgetData.weekend(p) : WidgetData.sub(p));
        org.json.JSONObject marks = null;
        try { marks = new org.json.JSONObject(WidgetData.memCal == null ? "{}" : WidgetData.memCal).optJSONObject("marks"); } catch (Exception ignored) {}
        int lead = CalDraw.lead(year, month), days = CalDraw.days(year, month), rows = CalDraw.weeks(year, month);
        long first = WidgetData.dayNumber(year, month, 1), today = WidgetData.today();
        float scale = Math.min(3f, context.getResources().getDisplayMetrics().density);
        v.removeAllViews(R.id.calRows);
        for (int r = 0; r < rows; r++) {
            RemoteViews row = new RemoteViews(context.getPackageName(), R.layout.widget_week);
            for (int i = 0; i < 7; i++) {
                int day = r * 7 + i - lead + 1;
                boolean blank = day < 1 || day > days, isToday = !blank && first + day - 1 == today;
                row.setInt(DAYS[i], "setBackgroundResource", (blank ? BLANK_BG : isToday ? TODAY_BG : CELL_BG)[p]);
                if (!blank) row.setImageViewBitmap(DAYS[i], CalDraw.cellBitmap(wDp, hDp, scale, first + day - 1, day, isToday, i == 0 || i == 6, marks, p));
            }
            v.addView(R.id.calRows, row);
        }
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

    private static RemoteViews shell(Context context, int layout, int p) {
        RemoteViews v = new RemoteViews(context.getPackageName(), layout);
        v.setInt(R.id.root, "setBackgroundResource", ROOT_BG[p]);
        v.setTextColor(R.id.head, WidgetData.head(p));
        v.setOnClickPendingIntent(R.id.headRow, openApp(context, "calendar", 0));
        return v;
    }

    private static PendingIntent tap(Context context, String view, int code) {
        Intent open = new Intent(context, AreaPickerActivity.class);
        open.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        open.putExtras(destination(view));
        return PendingIntent.getActivity(context, code, open, immutable());
    }

    /** w、h 是桌面回報的大小（dp） */
    static RemoteViews build(Context context, int id, float w, float h) { return build(context, id, w, h, WidgetData.period()); }

    /** 唯一的版面：標題、整個月、分海風浪。桌面回報的大小常常不準，所以不依它切換版面，只用來估字的大小 */
    static RemoteViews build(Context context, int id, float w, float h, int p) {
        float[] size = contentSize(context, w, h);
        boolean wide = wide(context, size[0]);
        RemoteViews c = conditionsRow(context, p, wide);
        if (!wide) {   /* 窄的小工具：分海風浪字縮小、不放日期，少折行，高度讓給月曆 */
            c.setViewVisibility(R.id.tideDate, android.view.View.GONE);
            c.setViewVisibility(R.id.wxDate, android.view.View.GONE);
            for (int t : new int[]{R.id.tideTitle, R.id.wxTitle}) c.setTextViewTextSize(t, android.util.TypedValue.COMPLEX_UNIT_SP, 11.5f);
            for (int t : new int[]{R.id.tideBody, R.id.wxBody}) c.setTextViewTextSize(t, android.util.TypedValue.COMPLEX_UNIT_SP, 10.5f);
            float d = context.getResources().getDisplayMetrics().density;
            for (int b : new int[]{R.id.tideBox, R.id.wxBox}) c.setViewPadding(b, Math.round(7 * d), Math.round(4 * d), Math.round(5 * d), Math.round(4 * d));
        }
        float under = rowHeight(context, c, size[0], 110) + 6, rows = 6;
        float cell = Math.max(18, Math.min(60, (size[1] - under - 32) / rows - 2));
        RemoteViews v = shell(context, R.layout.reminder_widget_fixed, p);
        month(context, v, p, size[0] / 7 - 2, cell);
        v.setOnClickPendingIntent(R.id.cal, tap(context, "calendar", 11));
        c.setOnClickPendingIntent(R.id.tideBox, tap(context, "split", 12));
        c.setOnClickPendingIntent(R.id.wxBox, tap(context, "wx", 13));
        c.setOnClickPendingIntent(R.id.wxTitle, tap(context, "area", 14));
        v.removeAllViews(R.id.conditions);
        v.addView(R.id.conditions, c);
        return v;
    }

    static void render(Context context) {
        int[] ids = ids(context);
        if (ids.length == 0) return;
        AppWidgetManager manager = AppWidgetManager.getInstance(context);
        for (int id : ids) {
            float[] size = widgetSize(context, id);
            try { manager.updateAppWidget(id, build(context, id, size[0], size[1])); } catch (RuntimeException ignored) {}
        }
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

