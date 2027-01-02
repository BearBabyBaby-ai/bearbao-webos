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

    private static Bitmap calendar(float wDp, float hDp, float scale, int p) {
        org.json.JSONObject cal = null;
        try { cal = new org.json.JSONObject(WidgetData.memCal == null ? "{}" : WidgetData.memCal); } catch (Exception ignored) {}
        Calendar now = Calendar.getInstance(WidgetData.TPE);
        return CalDraw.calendarBitmap(wDp, hDp, scale, now.get(Calendar.YEAR), now.get(Calendar.MONTH) + 1,
            cal == null ? null : cal.optJSONObject("marks"), WidgetData.today(), p);
    }

    static RemoteViews calendarRow(Context context, float wDp, float hDp) {
        RemoteViews v = new RemoteViews(context.getPackageName(), R.layout.widget_calendar);
        /* 月曆（與 WebOS／鎖屏同一版型：上日期下彩色多行資訊） */
        try {
            Bitmap calBmp = calendar(wDp, hDp, Math.min(context.getResources().getDisplayMetrics().density, 1100f / wDp), WidgetData.period());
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

    /** 各種實際高度各備一張月曆；桌面回報的高度常比實際大，由系統依小工具真正的大小挑合適的那張 */
    private static final int STEPS = 8;
    private static final float LOWEST = 0.74f, GAP_DP = 6;

    private static RemoteViews shell(Context context, int layout, int p) {
        RemoteViews v = new RemoteViews(context.getPackageName(), layout);
        v.setInt(R.id.root, "setBackgroundResource", ROOT_BG[p]);
        v.setTextColor(R.id.head, WidgetData.head(p));
        v.setOnClickPendingIntent(R.id.headRow, openApp(context, "calendar", 0));
        return v;
    }

    /** 小工具太矮，月曆和分海風浪放不下時才用可捲動的版面 */
    private static RemoteViews scrolling(Context context, int id, int p) {
        RemoteViews v = shell(context, R.layout.reminder_widget, p);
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
        return v;
    }

    private static PendingIntent tap(Context context, String view, int code) {
        Intent open = new Intent(context, AreaPickerActivity.class);
        open.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        open.putExtras(destination(view));
        return PendingIntent.getActivity(context, code, open, immutable());
    }

    /** 固定版面：月曆填滿標題與分海風浪之間的空間，分海風浪一定完整 */
    private static RemoteViews fixed(Context context, int p, boolean wide, Bitmap calendar) {
        RemoteViews v = shell(context, R.layout.reminder_widget_fixed, p);
        v.setImageViewBitmap(R.id.calImg, calendar);
        v.setOnClickPendingIntent(R.id.calImg, tap(context, "calendar", 11));
        RemoteViews c = conditionsRow(context, p, wide);
        c.setOnClickPendingIntent(R.id.tideBox, tap(context, "split", 12));
        c.setOnClickPendingIntent(R.id.wxBox, tap(context, "wx", 13));
        c.setOnClickPendingIntent(R.id.wxTitle, tap(context, "area", 14));
        v.removeAllViews(R.id.conditions);
        v.addView(R.id.conditions, c);
        return v;
    }

    /** w、h 是桌面回報的大小（dp） */
    static RemoteViews build(Context context, int id, float w, float h) { return build(context, id, w, h, WidgetData.period()); }

    static RemoteViews build(Context context, int id, float w, float h, int p) {
        RemoteViews scroll = scrolling(context, id, p);
        try {
            float cw = contentSize(context, w, h)[0];
            boolean wide = wide(context, cw), sized = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S;
            float under = rowHeight(context, conditionsRow(context, p, wide), cw, 110) + GAP_DP;
            Calendar now = Calendar.getInstance(WidgetData.TPE);
            float least = CalDraw.minHeight(now.get(Calendar.YEAR), now.get(Calendar.MONTH) + 1), area = 0;
            List<float[]> sizes = new java.util.ArrayList<>();   /* 小工具總高、月曆高 */
            for (int i = 0; i < (sized ? STEPS : 1); i++) {
                float total = h * (sized ? LOWEST + (1 - LOWEST) * i / (STEPS - 1) : 1), cal = contentSize(context, w, total)[1] - under;
                if (cal < least) continue;
                sizes.add(new float[]{total, cal});
                area += cw * cal;
            }
            if (sizes.isEmpty()) return scroll;
            /* 系統限制一個小工具的圖片總量（螢幕的 1.5 倍），留一點餘裕 */
            android.util.DisplayMetrics dm = context.getResources().getDisplayMetrics();
            float scale = Math.min(dm.density, (float) Math.sqrt(1.2f * dm.widthPixels * dm.heightPixels / area));
            if (!sized) return fixed(context, p, wide, calendar(cw, sizes.get(0)[1], scale, p));
            java.util.Map<android.util.SizeF, RemoteViews> views = new java.util.HashMap<>();
            views.put(new android.util.SizeF(40, 40), scroll);
            for (float[] s : sizes) views.put(new android.util.SizeF(100, s[0]), fixed(context, p, wide, calendar(cw, s[1], scale, p)));
            return new RemoteViews(views);
        } catch (Throwable e) {
            return scroll;
        }
    }

    static void render(Context context) {
        int[] ids = ids(context);
        if (ids.length == 0) return;
        AppWidgetManager manager = AppWidgetManager.getInstance(context);
        for (int id : ids) {
            float[] size = widgetSize(context, id);
            try {
                manager.updateAppWidget(id, build(context, id, size[0], size[1]));
            } catch (RuntimeException e) {
                manager.updateAppWidget(id, scrolling(context, id, WidgetData.period()));
            }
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

