package com.bearbaby.webos;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.app.WallpaperManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.text.TextPaint;
import android.text.TextUtils;
import android.util.DisplayMetrics;
import android.view.WindowManager;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.GregorianCalendar;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

/** 鎖屏月曆：在使用者挑選的照片上畫出國曆＋農曆月曆、今日分海、近期提醒・活動，設成鎖屏畫面 */
final class LockCalendar {
    private static final String BG = "lock_bg.jpg";

    private LockCalendar() {}

    static boolean enabled(Context c) { return "1".equals(WidgetData.prefs(c).getString("xb.lockOn", "")); }

    static File bgFile(Context c) { return new File(c.getFilesDir(), BG); }

    static void setEnabled(Context c, boolean on) {
        WidgetData.prefs(c).edit().putString("xb.lockOn", on ? "1" : "").remove("xb.lockSig").apply();
    }

    /** 關閉：鎖屏改回跟桌面相同的桌布 */
    static void disable(Context c) {
        setEnabled(c, false);
        if (Build.VERSION.SDK_INT >= 24) {
            try { WallpaperManager.getInstance(c).clear(WallpaperManager.FLAG_LOCK); } catch (Exception ignored) {}
        }
    }

    static void refreshAsync(Context c) {
        final Context app = c.getApplicationContext();
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    boolean changed = BgSync.run(app);
                    if (WidgetData.memCal != null) refresh(app, false);
                    if (changed) ReminderWidget.render(app);
                } catch (Throwable ignored) {}
            }
        }).start();
    }

    /* ---------- 底圖：依手機畫面大小縮小後存起來 ---------- */
    static void saveBackground(Context c, Uri uri) throws Exception {
        int[] wh = screenSize(c);
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        InputStream in = c.getContentResolver().openInputStream(uri);
        BitmapFactory.decodeStream(in, null, o);
        if (in != null) in.close();
        int sample = 1;
        while (o.outWidth / (sample * 2) >= wh[0] && o.outHeight / (sample * 2) >= wh[1]) sample *= 2;
        BitmapFactory.Options o2 = new BitmapFactory.Options();
        o2.inSampleSize = sample;
        in = c.getContentResolver().openInputStream(uri);
        Bitmap bmp = BitmapFactory.decodeStream(in, null, o2);
        if (in != null) in.close();
        if (bmp == null) throw new Exception("無法讀取照片");
        int rotate = 0;
        if (Build.VERSION.SDK_INT >= 24) {
            try {
                InputStream ex = c.getContentResolver().openInputStream(uri);
                if (ex != null) {
                    android.media.ExifInterface exif = new android.media.ExifInterface(ex);
                    int ori = exif.getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, android.media.ExifInterface.ORIENTATION_NORMAL);
                    rotate = ori == android.media.ExifInterface.ORIENTATION_ROTATE_90 ? 90 : ori == android.media.ExifInterface.ORIENTATION_ROTATE_180 ? 180 : ori == android.media.ExifInterface.ORIENTATION_ROTATE_270 ? 270 : 0;
                    ex.close();
                }
            } catch (Exception ignored) {}
        }
        if (rotate != 0) {
            Matrix m = new Matrix();
            m.postRotate(rotate);
            Bitmap r = Bitmap.createBitmap(bmp, 0, 0, bmp.getWidth(), bmp.getHeight(), m, true);
            bmp.recycle();
            bmp = r;
        }
        FileOutputStream out = new FileOutputStream(bgFile(c));
        bmp.compress(Bitmap.CompressFormat.JPEG, 92, out);
        out.close();
        bmp.recycle();
        WidgetData.prefs(c).edit().remove("xb.lockSig").apply();
    }

    @SuppressWarnings("deprecation")
    static int[] screenSize(Context c) {
        WindowManager wm = (WindowManager) c.getSystemService(Context.WINDOW_SERVICE);
        DisplayMetrics dm = new DisplayMetrics();
        if (wm != null) wm.getDefaultDisplay().getRealMetrics(dm);
        else dm = c.getResources().getDisplayMetrics();
        int w = Math.min(dm.widthPixels, dm.heightPixels), h = Math.max(dm.widthPixels, dm.heightPixels);
        return new int[]{Math.max(w, 720), Math.max(h, 1280)};
    }

    /* ---------- 顯示這個月（每月 1 日換月） ---------- */
    private static int[] shownMonth() {
        Calendar now = Calendar.getInstance(WidgetData.TPE);
        return new int[]{now.get(Calendar.YEAR), now.get(Calendar.MONTH) + 1};
    }

    /** 資料沒變就不重設鎖屏，避免畫面閃動 */
    static synchronized boolean refresh(Context c, boolean force) {
        if (Build.VERSION.SDK_INT < 24 || !enabled(c) || !bgFile(c).exists()) return false;
        SharedPreferences p = WidgetData.prefs(c);
        int[] wh = screenSize(c);
        int[] ym = shownMonth();
        long now = System.currentTimeMillis();
        LockWeather.request(c, now);
        LockWeather.Line weather = LockWeather.line(c, now);
        String sig = "cal-v6|" + WidgetData.dateKey(WidgetData.today()) + "|" + ym[0] + ym[1] + "|" + wh[0] + "x" + wh[1] + "|" + bgFile(c).lastModified()
            + "|" + String.valueOf(WidgetData.memCal).hashCode() + "|" + String.valueOf(WidgetData.memTide).hashCode()
            + "|" + weather.red + "|" + weather.text + "|" + java.util.Arrays.hashCode(weather.temperatures);
        schedule(c);
        if (!force && sig.equals(p.getString("xb.lockSig", ""))) return true;
        try {
            Bitmap bmp = draw(c, wh[0], wh[1], ym[0], ym[1], weather);
            if (Build.VERSION.SDK_INT >= 24) WallpaperManager.getInstance(c).setBitmap(bmp, null, true, WallpaperManager.FLAG_LOCK);
            bmp.recycle();
            p.edit().putString("xb.lockSig", sig).apply();
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    /* ---------- 每天午夜、約每 30 分鐘檢查一次 ---------- */
    static void schedule(Context c) {
        try {
            AlarmManager alarm = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
            if (alarm == null) return;
            int flags = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0);
            Intent midnight = new Intent(c, LockCalReceiver.class).setAction("com.bearbaby.webos.LOCK_MIDNIGHT");
            Intent repeat = new Intent(c, LockCalReceiver.class).setAction("com.bearbaby.webos.LOCK_REPEAT");
            /* 熊寶WebOS：背景通知（早上摘要、航班天氣異常）也靠這個排程，鎖屏沒開也照排；鎖屏沒開時更新鎖屏那段會直接略過 */
            Calendar next = Calendar.getInstance(WidgetData.TPE);
            next.add(Calendar.DAY_OF_MONTH, 1);
            next.set(Calendar.HOUR_OF_DAY, 0);
            next.set(Calendar.MINUTE, 0);
            next.set(Calendar.SECOND, 30);
            next.set(Calendar.MILLISECOND, 0);
            alarm.set(AlarmManager.RTC, next.getTimeInMillis(), PendingIntent.getBroadcast(c, 21, midnight, flags));
            if (PendingIntent.getBroadcast(c, 22, repeat, PendingIntent.FLAG_NO_CREATE | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0)) == null) {
                long every = AlarmManager.INTERVAL_HALF_HOUR;
                alarm.setInexactRepeating(AlarmManager.RTC, System.currentTimeMillis() + every, every, PendingIntent.getBroadcast(c, 22, repeat, flags));
            }
        } catch (Exception ignored) {}
    }

    /* ---------- 繪製 ---------- */
    private static int col(String hex, int fallback) {
        try { return Color.parseColor(hex); } catch (Exception e) { return fallback; }
    }

    private static TextPaint text(float size, int color, boolean bold) {
        TextPaint t = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        t.setTextSize(size);
        t.setColor(color);
        t.setTypeface(bold ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        return t;
    }

    private static Paint fill(int color) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(color);
        return p;
    }

    static Bitmap draw(Context c, int w, int h, int year, int month) {
        return draw(c, w, h, year, month, LockWeather.line(c, System.currentTimeMillis()));
    }

    private static Bitmap draw(Context c, int w, int h, int year, int month, LockWeather.Line weather) {
        Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(out);
        cv.drawColor(Color.parseColor("#FBF2E7"));
        Bitmap bg = BitmapFactory.decodeFile(bgFile(c).getAbsolutePath());
        if (bg != null) {
            float sc = Math.max(w / (float) bg.getWidth(), h / (float) bg.getHeight());
            Matrix m = new Matrix();
            m.setScale(sc, sc);
            m.postTranslate((w - bg.getWidth() * sc) / 2f, (h - bg.getHeight() * sc) / 2f);
            cv.drawBitmap(bg, m, fill(Color.WHITE));
            bg.recycle();
        }

        float s = Math.min(w / 576f, h / 1024f), gap = 10 * s;
        float left = 14 * s, right = w - left, wide = right - left;
        float dateTop = h * .253f, weatherTop = dateTop + 72 * s;
        float weatherHeight = 132 * s, cardsTop = weatherTop + weatherHeight + gap;
        float cardsHeight = 85 * s, calendarTop = cardsTop + cardsHeight + gap;
        float calendarBottom = h * .891f;
        int ink = Color.parseColor("#4B3525"), muted = Color.parseColor("#795E49");
        int red = Color.parseColor("#B91C1C");

        // The live clock, navigation, and unlock controls stay with Android, not the bitmap.
        Calendar local = Calendar.getInstance(WidgetData.TPE);
        long today = WidgetData.today();
        String[] weekdays = {"日", "一", "二", "三", "四", "五", "六"};
        String date = WidgetData.dateKey(today).replace('-', '/');
        card(cv, left, dateTop, right, dateTop + 65 * s, 15 * s);
        TextPaint datePaint = text(43 * s, ink, true);
        cv.drawText(date, left + 10 * s, dateTop + 39 * s, datePaint);
        float afterDate = left + 18 * s + datePaint.measureText(date);
        fit(cv, "(週" + weekdays[local.get(Calendar.DAY_OF_WEEK) - 1] + ")",
            afterDate, dateTop + 39 * s, right - afterDate - 8 * s, 21 * s, ink, false);
        fit(cv, lunarHeader(today), left + 10 * s, dateTop + 60 * s, wide - 20 * s, 21 * s, muted, false);

        card(cv, left, weatherTop, right, weatherTop + weatherHeight, 21 * s);
        fit(cv, "天氣", left + 15 * s, weatherTop + 30 * s, 100 * s, 23 * s, ink, true);
        TextPaint every = text(14 * s, muted, false);
        every.setTextAlign(Paint.Align.RIGHT);
        cv.drawText("每 3 小時", right - 15 * s, weatherTop + 29 * s, every);
        float unit = (wide - 22 * s) / 8f;
        for (int i = 0; i < 8; i++) {
            float center = left + 11 * s + (i + .5f) * unit;
            center(cv, String.format(Locale.ROOT, "%02d:00", i * 3), center, weatherTop + 59 * s, 15 * s, ink, true);
            center(cv, weather.temperatures[i] == null ? "— °C" : weather.temperatures[i], center,
                weatherTop + 84 * s, 15 * s, muted, false);
            if (i < 7) rule(cv, center + unit / 2f, weatherTop + 45 * s, center + unit / 2f, weatherTop + 87 * s, s);
        }
        rule(cv, left + 14 * s, weatherTop + 95 * s, right - 14 * s, weatherTop + 95 * s, s);
        fit(cv, weather.text, left + 15 * s, weatherTop + 118 * s, wide - 30 * s, 17 * s,
            weather.red ? red : muted, weather.red);

        JSONObject cal = object(WidgetData.memCal);
        JSONObject marks = cal == null ? null : cal.optJSONObject("marks");
        JSONArray list = cal == null ? null : cal.optJSONArray("list");
        List<JSONObject> upcoming = upcoming(list, WidgetData.dateKey(today));

        float half = (wide - gap) / 2f, rightCard = left + half + gap;
        card(cv, left, cardsTop, left + half, cardsTop + cardsHeight, 18 * s);
        card(cv, rightCard, cardsTop, right, cardsTop + cardsHeight, 18 * s);
        fit(cv, "奎壁山", left + 13 * s, cardsTop + 30 * s, half - 26 * s, 23 * s, ink, true);
        String hm = separation(today, local, false);
        if (hm.isEmpty() && WidgetData.memTide != null) {
            fit(cv, "超過分海時段", left + 90 * s, cardsTop + 29 * s, half - 103 * s, 14 * s, muted, false);
            String tomorrow = separation(today + 1, local, true);
            if (!tomorrow.isEmpty()) hm = "明天 " + tomorrow;
        }
        if (!hm.isEmpty()) fit(cv, (hm.startsWith("明天 ") ? "明天 緩慢分海 " + hm.substring(3) : "緩慢分海 " + hm),
            left + 13 * s, cardsTop + 61 * s, half - 26 * s, 19 * s, ink, true);

        fit(cv, "最新消息", rightCard + 13 * s, cardsTop + 30 * s, half - 54 * s, 22 * s, ink, true);
        if (!upcoming.isEmpty()) {
            cv.drawCircle(right - 23 * s, cardsTop + 24 * s, 13 * s, fill(Color.parseColor("#DA794E")));
            center(cv, String.valueOf(upcoming.size()), right - 23 * s, cardsTop + 29 * s, 14 * s, Color.WHITE, false);
            JSONObject firstItem = upcoming.get(0);
            fit(cv, labelDate(firstItem), rightCard + 13 * s, cardsTop + 53 * s, half - 26 * s, 14 * s, muted, false);
            fit(cv, firstItem.optString("n"), rightCard + 13 * s, cardsTop + 75 * s, half - 26 * s, 18 * s, ink, true);
        } else {
            fit(cv, "暫無消息", rightCard + 13 * s, cardsTop + 62 * s, half - 26 * s, 16 * s, muted, false);
        }

        GregorianCalendar g = new GregorianCalendar(TimeZone.getTimeZone("UTC"));
        g.clear();
        g.set(year, month - 1, 1);
        int rows = (g.get(Calendar.DAY_OF_WEEK) - 1 + g.getActualMaximum(Calendar.DAY_OF_MONTH) + 6) / 7;
        card(cv, left, calendarTop, right, calendarBottom, 21 * s);
        fit(cv, String.format(Locale.ROOT, "%d年%d月", year, month), left + 15 * s, calendarTop + 29 * s,
            wide - 30 * s, 22 * s, ink, true);
        rule(cv, left, calendarTop + 40 * s, right, calendarTop + 40 * s, s);
        float inset = 9 * s, cellGap = 2 * s, gridW = wide - 2 * inset;
        float cellW = (gridW - 6 * cellGap) / 7f;
        for (int i = 0; i < weekdays.length; i++) {
            float x = left + inset + i * (cellW + cellGap) + cellW / 2;
            center(cv, weekdays[i], x, calendarTop + 60 * s, 15 * s, i == 0 || i == 6 ? red : muted, false);
        }
        float gridTop = calendarTop + 67 * s, footer = calendarBottom - 31 * s;
        float cellH = (footer - gridTop - 4 * s - (rows - 1) * cellGap) / rows;
        CalDraw.grid(cv, left + inset, gridTop, gridW, cellH, cellGap, s * .62f, year, month, marks, today);
        rule(cv, left, footer, right, footer, s);
        if (!upcoming.isEmpty()) {
            StringBuilder next = new StringBuilder("下一個：");
            for (int i = 0; i < Math.min(2, upcoming.size()); i++) {
                JSONObject item = upcoming.get(i);
                if (i > 0) next.append("・");
                next.append(labelDate(item)).append(" ").append(item.optString("n"));
            }
            fit(cv, next.toString(), left + 14 * s, calendarBottom - 10 * s, wide - 28 * s, 14 * s, muted, false);
        }
        return out;
    }

    private static JSONObject object(String json) {
        if (json == null) return null;
        try { return new JSONObject(json); } catch (Exception ignored) { return null; }
    }

    private static List<JSONObject> upcoming(JSONArray list, String today) {
        List<JSONObject> out = new ArrayList<>();
        for (int i = 0; list != null && i < list.length(); i++) {
            JSONObject it = list.optJSONObject(i);
            if (it == null || it.optString("d").compareTo(today) < 0) continue;
            String name = it.optString("n");
            if (name.isEmpty() || name.contains("測試用") || name.contains("勿當真") || "節日".equals(it.optString("k"))) continue;
            out.add(it);
        }
        out.sort((a, b) -> (a.optString("d") + a.optString("tm")).compareTo(b.optString("d") + b.optString("tm")));
        return out;
    }

    private static String labelDate(JSONObject item) {
        String day = item.optString("d"), clock = item.optString("tm");
        return (day.length() >= 10 ? day.substring(5, 10).replace('-', '/') : day)
            + (clock.isEmpty() ? "" : " " + clock);
    }

    private static String separation(long day, Calendar now, boolean allowPast) {
        JSONObject tide = object(WidgetData.memTide);
        JSONObject record = tide == null ? null : tide.optJSONObject(WidgetData.dateKey(day));
        JSONArray sep = record == null ? null : record.optJSONArray("sep");
        String currentTime = String.format(Locale.ROOT, "%02d:%02d",
            now.get(Calendar.HOUR_OF_DAY), now.get(Calendar.MINUTE));
        String first = "";
        for (int i = 0; sep != null && i < sep.length(); i++) {
            String time = sep.optString(i);
            if (!time.matches("[0-9]{2}:[0-9]{2}") || (!allowPast && time.compareTo(currentTime) < 0)) continue;
            if (first.isEmpty() || time.compareTo(first) < 0) first = time;
        }
        return first;
    }

    private static String lunarHeader(long today) {
        int[] md = Lunar.monthDay(today);
        if (md == null) return "農曆";
        String[] months = {"", "正", "二", "三", "四", "五", "六", "七", "八", "九", "十", "十一", "十二"};
        return "農曆" + (md[0] < 0 ? "閏" : "") + months[Math.abs(md[0])] + "月"
            + (md[1] == 1 ? "初一" : Lunar.labelFull(today));
    }

    private static void card(Canvas cv, float l, float t, float r, float b, float radius) {
        cv.drawRoundRect(new RectF(l, t, r, b), radius, radius, fill(Color.parseColor("#FFFAF2")));
    }

    private static void rule(Canvas cv, float x, float y, float endX, float endY, float scale) {
        Paint paint = fill(Color.parseColor("#EADBCB"));
        paint.setStrokeWidth(Math.max(1f, scale));
        cv.drawLine(x, y, endX, endY, paint);
    }

    private static void center(Canvas cv, String value, float x, float y, float size, int color, boolean bold) {
        TextPaint p = text(size, color, bold);
        p.setTextAlign(Paint.Align.CENTER);
        cv.drawText(value, x, y, p);
    }

    private static void fit(Canvas cv, String value, float x, float y, float width, float size, int color, boolean bold) {
        TextPaint p = text(size, color, bold);
        cv.drawText(TextUtils.ellipsize(value, p, Math.max(0, width), TextUtils.TruncateAt.END).toString(), x, y, p);
    }
}
