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
import android.graphics.drawable.Drawable;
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

/** 鎖屏：滿版淺色版面（日期農曆、天氣、奎壁山下一次分海、最新消息、月曆、下一個提醒），設成鎖屏畫面 */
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
                    /* 鎖屏天氣：每 3 小時氣溫與今日風浪，沒抓過或過期就抓一次（只放記憶體） */
                    if (enabled(app)) { try { if (WidgetData.needFetch(app)) WidgetData.fetchWeather(app); } catch (Throwable ignored) {} }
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
        String sig = "cal-v7|" + (Calendar.getInstance(WidgetData.TPE).get(Calendar.HOUR_OF_DAY) / 3) + "|" + TextUtils.join(",", nextTide()) + "|" + String.valueOf(WidgetData.memWx).hashCode() + "|" + WidgetData.dateKey(WidgetData.today()) + "|" + ym[0] + ym[1] + "|" + wh[0] + "x" + wh[1] + "|" + bgFile(c).lastModified()
            + "|" + String.valueOf(WidgetData.memCal).hashCode() + "|" + String.valueOf(WidgetData.memTide).hashCode();
        schedule(c);
        if (!force && sig.equals(p.getString("xb.lockSig", ""))) return true;
        try {
            Bitmap bmp = draw(c, wh[0], wh[1], ym[0], ym[1]);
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

    private static final class Line {
        final List<String> parts = new ArrayList<>();
        final List<Integer> colors = new ArrayList<>();
        final List<Boolean> bolds = new ArrayList<>();
        Line add(String s, int c, boolean b) { parts.add(s); colors.add(c); bolds.add(b); return this; }
    }

    /* ---------- 滿版鎖屏（2026/12/20 依使用者提供版面：日期農曆、天氣、奎壁山、最新消息、月曆、下一個） ---------- */
    private static final int INK = 0xFF4A3428, MID = 0xFF6E5A4C, SOFT = 0xFFA08C7C, RED = 0xFFC0504D, ORG = 0xFFD9774F,
        FAINT = 0xFFC4B6A8, TODAY = 0xFF5E9E8A, LINE = 0xFFEEDFD0, CARD = 0xF2FFFDF8, TAGBG = 0xFFFBE2D2, TAGFG = 0xFFB0542E, GREEN = 0xFF5E7A5A;
    private static final String[] LMON = {"", "正月", "二月", "三月", "四月", "五月", "六月", "七月", "八月", "九月", "十月", "十一月", "十二月"};
    private static final String[] LDAY = {"", "初一", "初二", "初三", "初四", "初五", "初六", "初七", "初八", "初九", "初十", "十一", "十二", "十三", "十四", "十五", "十六", "十七", "十八", "十九", "二十", "廿一", "廿二", "廿三", "廿四", "廿五", "廿六", "廿七", "廿八", "廿九", "三十"};

    static String lunarText(long day) {
        int[] md = Lunar.monthDay(day);
        if (md == null) return "";
        return "農曆" + (md[0] < 0 ? "閏" : "") + LMON[Math.abs(md[0])] + LDAY[md[1]];
    }

    private static List<String> seps(String key) {
        List<String> v = new ArrayList<>();
        try {
            JSONObject day = new JSONObject(WidgetData.memTide).optJSONObject(key);
            JSONArray a = day == null ? null : day.optJSONArray("sep");
            if (a != null) for (int i = 0; i < a.length(); i++) v.add(a.optString(i).trim());
        } catch (Exception ignored) {}
        return v;
    }

    private static int minutes(String t) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(\\d{1,2})\\s*[:：]\\s*(\\d{2})").matcher(t);
        return m.find() ? Integer.parseInt(m.group(1)) * 60 + Integer.parseInt(m.group(2)) : -1;
    }

    /** 下一次分海：[標籤 今天／明天, 時間, 副標] */
    static String[] nextTide() {
        if (WidgetData.memTide == null) return new String[]{"", "正在讀取…", ""};
        long today = WidgetData.today();
        Calendar now = Calendar.getInstance(WidgetData.TPE);
        int nowMin = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE);
        List<String> t = seps(WidgetData.dateKey(today));
        for (String s : t) if (minutes(s) > nowMin) return new String[]{"今天", "緩慢分海 " + s, ""};
        List<String> n = seps(WidgetData.dateKey(today + 1));
        String sub = t.isEmpty() ? "今日無分海" : "超過分海時段";
        if (!n.isEmpty()) return new String[]{"明天", "緩慢分海 " + n.get(0), sub};
        return new String[]{"", "近兩日無分海", sub};
    }

    private static String clean(String n) {
        return n.replaceFirst("^[^\\p{IsHan}\\p{L}\\p{N}]+", "").trim();
    }

    /** 從今天起的提醒・活動（與原本同樣濾掉測試、節日） */
    private static List<JSONObject> upcoming(JSONArray list, String todayKey) {
        List<JSONObject> out = new ArrayList<>();
        if (list == null) return out;
        for (int i = 0; i < list.length(); i++) {
            JSONObject it = list.optJSONObject(i);
            if (it == null || it.optString("d").compareTo(todayKey) < 0) continue;
            String n = it.optString("n");
            if (n.contains("測試用") || n.contains("勿當真") || n.startsWith("🎉 ") || "節日".equals(it.optString("k"))) continue;
            out.add(it);
        }
        return out;
    }

    private static long dayOf(String d) {
        try { return WidgetData.dayNumber(Integer.parseInt(d.substring(0, 4)), Integer.parseInt(d.substring(5, 7)), Integer.parseInt(d.substring(8, 10))); }
        catch (Exception e) { return -1; }
    }

    private static String md(String d) { return d.length() >= 10 ? Integer.parseInt(d.substring(5, 7)) + "/" + d.substring(8, 10) : d; }

    private static void fitText(Canvas cv, String str, float x, float y, float size, float maxW, int color, boolean bold, Paint.Align al) {
        TextPaint t = text(size, color, bold);
        t.setTextAlign(al);
        while (size > 10 && t.measureText(str) > maxW) { size -= 1; t.setTextSize(size); }
        cv.drawText(str, x, y, t);
    }

    private static void card(Canvas cv, float l, float t, float r, float b, float rad, float s) {
        cv.drawRoundRect(new RectF(l, t, r, b), rad, rad, fill(CARD));
        Paint st = new Paint(Paint.ANTI_ALIAS_FLAG);
        st.setStyle(Paint.Style.STROKE); st.setStrokeWidth(Math.max(1.5f, 2 * s)); st.setColor(LINE);
        cv.drawRoundRect(new RectF(l, t, r, b), rad, rad, st);
    }

    private static void calIcon(Canvas cv, float x, float y, float sz, float s) {
        Paint st = new Paint(Paint.ANTI_ALIAS_FLAG);
        st.setStyle(Paint.Style.STROKE); st.setStrokeWidth(4 * s); st.setColor(ORG);
        cv.drawRoundRect(new RectF(x, y + sz * 0.12f, x + sz, y + sz), 6 * s, 6 * s, st);
        cv.drawLine(x, y + sz * 0.38f, x + sz, y + sz * 0.38f, st);
        cv.drawLine(x + sz * 0.28f, y, x + sz * 0.28f, y + sz * 0.24f, st);
        cv.drawLine(x + sz * 0.72f, y, x + sz * 0.72f, y + sz * 0.24f, st);
        Paint f = fill(ORG);
        for (int r = 0; r < 2; r++) for (int k = 0; k < 2; k++)
            cv.drawRoundRect(new RectF(x + sz * (0.26f + k * 0.34f), y + sz * (0.52f + r * 0.2f), x + sz * (0.40f + k * 0.34f), y + sz * (0.62f + r * 0.2f)), 2 * s, 2 * s, f);
    }

    /** 逐時氣溫（Open-Meteo，與天氣同一份資料，只在記憶體） */
    static java.util.Map<String, Double> hourlyTemps(String field) {
        java.util.Map<String, Double> m = new java.util.HashMap<>();
        try {
            JSONObject hr = new JSONObject(WidgetData.memWx).getJSONObject("fc").getJSONObject("hourly");
            JSONArray t = hr.getJSONArray("time"), v = hr.getJSONArray(field);
            for (int i = 0; i < t.length() && i < v.length(); i++) if (!v.isNull(i)) m.put(t.getString(i), v.getDouble(i));
        } catch (Exception ignored) {}
        return m;
    }

    /** 格內一行字：縮字放得下就整行，放不下截斷加… */
    private static void drawCellLine(Canvas cv, String str, float cx, float y, float maxW, float size, int color, float s) {
        TextPaint t = text(size, color, false);
        t.setTextAlign(Paint.Align.CENTER);
        while (size > 17 * s && t.measureText(str) > maxW) { size -= 0.5f * s; t.setTextSize(size); }
        if (t.measureText(str) > maxW) {
            while (str.length() > 1 && t.measureText(str + "…") > maxW) str = str.substring(0, str.length() - 1);
            str = str + "…";
        }
        cv.drawText(str, cx, y, t);
    }

    static Bitmap draw(Context c, int w, int h, int year, int month) {
        Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(out);
        /* 淺米色滿版底 */
        Paint bgp = new Paint();
        bgp.setShader(new android.graphics.LinearGradient(0, 0, w, h, new int[]{0xFFFDF8F1, 0xFFFCF4EA, 0xFFFCE9D6}, new float[]{0f, 0.6f, 1f}, android.graphics.Shader.TileMode.CLAMP));
        cv.drawRect(0, 0, w, h, bgp);
        /* OPPO 鎖屏會把桌布放大約 1.1 倍並裁掉四邊：內容整體縮到 1/1.1 置中，放大後剛好完整 */
        cv.save();
        cv.scale(1f / 1.1f, 1f / 1.1f, w / 2f, h / 2f);

        float s = w / 1152f;
        float L = 25 * s, R = w - 24 * s;

        JSONObject cal = null;
        try { cal = new JSONObject(WidgetData.memCal == null ? "{}" : WidgetData.memCal); } catch (Exception ignored) {}
        JSONObject marks = cal == null ? null : cal.optJSONObject("marks");
        JSONArray list = cal == null ? null : cal.optJSONArray("list");
        long today = WidgetData.today();
        String todayKey = WidgetData.dateKey(today);
        List<JSONObject> ups = upcoming(list, todayKey);

        /* 月曆列數決定剩餘高度怎麼分 */
        GregorianCalendar g = new GregorianCalendar(TimeZone.getTimeZone("UTC"));
        g.clear();
        g.set(year, month - 1, 1);
        int lead = g.get(Calendar.DAY_OF_WEEK) - 1;
        int days = g.getActualMaximum(Calendar.DAY_OF_MONTH);
        int rows = 6;
        float bottomKeep = 332 * s;                       /* 底部指紋、相機區 */
        float extra = Math.max(0, h - bottomKeep - 1683 * s - (rows - 5) * 86 * s);
        float gapX = extra * 0.02f;                       /* 卡片間距只加一點，其餘給月曆格 */
        float rowH = 86 * s + (extra - gapX * 4) / rows;

        /* 頂部：日期、農曆 */
        String[] wk = {"日", "一", "二", "三", "四", "五", "六"};
        Calendar now = Calendar.getInstance(WidgetData.TPE);
        String dateTxt = String.format(Locale.ROOT, "%d/%02d/%02d (週%s)", now.get(Calendar.YEAR), now.get(Calendar.MONTH) + 1, now.get(Calendar.DAY_OF_MONTH), wk[now.get(Calendar.DAY_OF_WEEK) - 1]);
        float y0 = gapX;
        cv.drawText(dateTxt, 30 * s, y0 + 97 * s, text(42 * s, INK, true));
        cv.drawText(lunarText(today), 30 * s, y0 + 149 * s, text(34 * s, MID, false));

        /* 天氣卡 */
        float wt = y0 + 200 * s + gapX;
        card(cv, L, wt, R, wt + 410 * s, 40 * s, s);
        cv.drawCircle(114 * s, wt + 58 * s, 17 * s, fill(0xFFF0B45E));
        Paint cl = fill(0xFFEFE4D8);
        cv.drawRoundRect(new RectF(52 * s, wt + 62 * s, 108 * s, wt + 88 * s), 13 * s, 13 * s, cl);
        cv.drawCircle(78 * s, wt + 62 * s, 15 * s, cl);
        cv.drawText("天氣", 136 * s, wt + 90 * s, text(44 * s, INK, true));
        TextPaint rt = text(26 * s, MID, false); rt.setTextAlign(Paint.Align.RIGHT);
        cv.drawText("每 3 小時", R - 52 * s, wt + 84 * s, rt);
        /* 今天 00、03…21 時氣溫（同一地區、同一天的預報才用） */
        String[] temps = new String[8];
        try {
            if (WidgetData.weather(c) != null) {
                JSONArray ht = new JSONObject(WidgetData.memWx).getJSONObject("fc").getJSONObject("hourly").getJSONArray("temperature_2m");
                for (int i = 0; i < 8; i++) if (ht.length() > i * 3 && !ht.isNull(i * 3)) temps[i] = Math.round(ht.getDouble(i * 3)) + "°C";
            }
        } catch (Exception ignored) {}
        /* 從現在所在的 3 小時時段開始，往後 8 格（跨午夜接明天） */
        Calendar slot = Calendar.getInstance(WidgetData.TPE);
        slot.set(Calendar.HOUR_OF_DAY, slot.get(Calendar.HOUR_OF_DAY) / 3 * 3);
        slot.set(Calendar.MINUTE, 0); slot.set(Calendar.SECOND, 0); slot.set(Calendar.MILLISECOND, 0);
        java.util.Map<String, Double> hourly = hourlyTemps("temperature_2m"), feels = hourlyTemps("apparent_temperature");
        float colW = (R - L - 40 * s) / 8f;
        for (int i = 0; i < 8; i++) {
            float cx = L + 20 * s + colW * (i + 0.5f);
            String key = String.format(Locale.ROOT, "%04d-%02d-%02dT%02d:00", slot.get(Calendar.YEAR), slot.get(Calendar.MONTH) + 1, slot.get(Calendar.DAY_OF_MONTH), slot.get(Calendar.HOUR_OF_DAY));
            TextPaint a = text(31 * s, INK, true); a.setTextAlign(Paint.Align.CENTER);
            cv.drawText(String.format(Locale.ROOT, "%02d:00", slot.get(Calendar.HOUR_OF_DAY)), cx, wt + 162 * s, a);
            Double tv = hourly.get(key);
            TextPaint b = text(29 * s, tv == null ? SOFT : MID, false); b.setTextAlign(Paint.Align.CENTER);
            cv.drawText(tv == null ? "— °C" : Math.round(tv) + "°C", cx, wt + 220 * s, b);
            Double fv = feels.get(key);
            TextPaint fp = text(23 * s, SOFT, false); fp.setTextAlign(Paint.Align.CENTER);
            cv.drawText("體感 " + (fv == null ? "—" : Math.round(fv) + "°"), cx, wt + 262 * s, fp);
            if (i < 7) cv.drawRect(L + 20 * s + colW * (i + 1) - 1, wt + 128 * s, L + 20 * s + colW * (i + 1) + 1, wt + 274 * s, fill(LINE));
            slot.add(Calendar.HOUR_OF_DAY, 3);
        }
        cv.drawRect(68 * s, wt + 293 * s, w - 68 * s, wt + 295 * s, fill(LINE));
        WidgetData.Weather wx = WidgetData.weather(c);
        String wline;
        if (wx == null) wline = "正在讀取天氣…";
        else {
            List<String> ps = new ArrayList<>();
            String tp = ((wx.temp == null ? "" : wx.temp) + " " + (wx.sky == null ? "" : wx.sky)).trim();
            if (!tp.isEmpty()) ps.add(tp);
            if (wx.wind != null && !wx.wind.isEmpty()) ps.add(wx.wind);
            if (wx.hasWave && wx.wave != null && !wx.wave.isEmpty()) ps.add("浪高 " + wx.wave.replace("浪高", "").trim());
            wline = TextUtils.join(" ・ ", ps);
        }
        fitText(cv, wline, 72 * s, wt + 353 * s, 32 * s, R - L - 90 * s, MID, false, Paint.Align.LEFT);

        /* 奎壁山、最新消息 */
        float mt = wt + 432 * s + gapX, mb = mt + 279 * s, midX = w / 2f;
        card(cv, L, mt, midX - 18 * s, mb, 40 * s, s);
        RectF ic = new RectF(68 * s, mt + 51 * s, 140 * s, mt + 119 * s);
        cv.drawRoundRect(ic, 18 * s, 18 * s, fill(0xFFE8DCC4));
        android.graphics.Path mtn = new android.graphics.Path();
        mtn.moveTo(70 * s, mt + 92 * s); mtn.lineTo(92 * s, mt + 70 * s); mtn.lineTo(104 * s, mt + 78 * s); mtn.lineTo(116 * s, mt + 64 * s); mtn.lineTo(138 * s, mt + 92 * s); mtn.close();
        cv.drawPath(mtn, fill(0xFF7E8C6A));
        cv.drawRoundRect(new RectF(68 * s, mt + 92 * s, 140 * s, mt + 119 * s), 10 * s, 10 * s, fill(0xFFB5D1CB));
        cv.drawRect(72 * s, mt + 99 * s, 136 * s, mt + 103 * s, fill(0xFFF4ECD8));
        cv.drawText("奎壁山", 165 * s, mt + 98 * s, text(48 * s, INK, true));
        String[] tide = nextTide();
        if (!tide[2].isEmpty()) cv.drawText(tide[2], 322 * s, mt + 98 * s, text(27 * s, MID, false));
        float tx = 66 * s;
        if (!tide[0].isEmpty()) {
            cv.drawRoundRect(new RectF(66 * s, mt + 151 * s, 174 * s, mt + 207 * s), 14 * s, 14 * s, fill(0xFFF1E6D8));
            TextPaint tg = text(30 * s, MID, false); tg.setTextAlign(Paint.Align.CENTER);
            cv.drawText(tide[0], 120 * s, mt + 190 * s, tg);
            tx = 196 * s;
        }
        fitText(cv, tide[1], tx, mt + 193 * s, 40 * s, midX - 30 * s - tx, INK, true, Paint.Align.LEFT);

        float nl = midX + 9 * s;
        card(cv, nl, mt, R, mb, 40 * s, s);
        calIcon(cv, nl + 47 * s, mt + 48 * s, 40 * s, s);
        cv.drawText("最新消息", nl + 127 * s, mt + 92 * s, text(44 * s, INK, true));
        if (!ups.isEmpty()) {
            /* 最新消息：標題右邊放日期標籤（紅字），下一行放事項；不顯示筆數 */
            JSONObject f = ups.get(0);
            long diff = dayOf(f.optString("d")) - today;
            String rel = diff == 0 ? "今天 " : diff == 1 ? "明天 " : diff == 2 ? "後天 " : "";
            String tag = rel + md(f.optString("d")) + (f.optString("tm").isEmpty() ? "" : " " + f.optString("tm"));
            float tx0 = nl + 127 * s + text(44 * s, INK, true).measureText("最新消息") + 22 * s;
            float tsz = 31 * s;
            TextPaint tg = text(tsz, TAGFG, true);
            while (tsz > 18 * s && tg.measureText(tag) + 32 * s > R - 30 * s - tx0) { tsz -= 0.5f * s; tg.setTextSize(tsz); }
            float tw = tg.measureText(tag) + 32 * s;
            cv.drawRoundRect(new RectF(tx0, mt + 50 * s, tx0 + tw, mt + 102 * s), 14 * s, 14 * s, fill(TAGBG));
            cv.drawText(tag, tx0 + 16 * s, mt + 87 * s, tg);
            /* 同一天一筆以上：全部列出，依筆數自動縮小字體放進卡片 */
            List<String> same = new ArrayList<>();
            for (JSONObject u : ups) if (u.optString("d").equals(f.optString("d"))) same.add(clean(u.optString("n")) + (u == f || u.optString("tm").isEmpty() ? "" : " " + u.optString("tm")));
            float areaTop = mt + 120 * s, areaBot = mb - 26 * s;
            float fs = Math.min(46 * s, (areaBot - areaTop) / (same.size() * 1.22f));
            for (int k = 0; k < same.size(); k++) {
                float base = areaTop + (areaBot - areaTop - same.size() * fs * 1.22f) / 2f + fs * 1.22f * k + fs;
                fitText(cv, same.get(k), nl + 43 * s, base, fs, R - nl - 80 * s, INK, true, Paint.Align.LEFT);
            }
        } else {
            cv.drawText(cal == null || list == null ? "正在讀取…" : "近期沒有提醒或活動", nl + 43 * s, mt + 200 * s, text(34 * s, MID, false));
        }

        /* 月曆 */
        float ct = mb + 22 * s + gapX;
        float gridTop = ct + 110 * s + 55 * s;           /* 星期列下方 */
        float footTop = gridTop + rows * rowH + 18 * s;
        float cb = footTop + 92 * s;
        card(cv, L, ct, R, cb, 40 * s, s);
        calIcon(cv, 74 * s, ct + 37 * s, 40 * s, s);
        cv.drawText(year + "年" + month + "月", 142 * s, ct + 73 * s, text(44 * s, INK, true));
        TextPaint va = text(31 * s, MID, false); va.setTextAlign(Paint.Align.RIGHT);
        cv.drawText("查看全部 ›", R - 46 * s, ct + 70 * s, va);
        cv.drawRect(L, ct + 109 * s, R, ct + 111 * s, fill(LINE));
        float cw = (R - L - 30 * s) / 7f, gx = L + 15 * s;
        for (int i = 0; i < 7; i++) {
            TextPaint t = text(30 * s, i == 0 || i == 6 ? RED : MID, false); t.setTextAlign(Paint.Align.CENTER);
            cv.drawText(wk[i], gx + cw * (i + 0.5f), ct + 168 * s, t);
        }
        long first = WidgetData.dayNumber(year, month, 1);
        /* 每格：上日期、下一行資訊（提醒／節日／節氣＞農曆），前後月份淡色補滿 6 列 */
        for (int i = 0; i < rows * 7; i++) {
            int col = i % 7, row = i / 7;
            long dayNo = first + (i - lead);
            int d = (int) (dayNo - first) + 1;
            boolean inMonth = d >= 1 && d <= days;
            java.time.LocalDate ld = java.time.LocalDate.ofEpochDay(dayNo);
            float cx = gx + cw * (col + 0.5f), cy = gridTop + row * rowH + rowH * 0.40f;
            boolean isToday = dayNo == today;
            if (isToday) cv.drawRoundRect(new RectF(cx - 36 * s, cy - 40 * s, cx + 36 * s, cy + 50 * s), 20 * s, 20 * s, fill(TODAY));
            int numCol = isToday ? Color.WHITE : !inMonth ? FAINT : (col == 0 || col == 6 ? RED : INK);
            TextPaint t = text(36 * s, numCol, false);
            t.setTextAlign(Paint.Align.CENTER);
            cv.drawText(String.valueOf(ld.getDayOfMonth()), cx, cy + 4 * s, t);
            JSONArray mk = marks == null ? null : marks.optJSONArray(WidgetData.dateKey(dayNo));
            List<CalDraw.InfoLine> info = CalDraw.lines(dayNo, mk, new int[1]);
            if (!info.isEmpty()) {
                CalDraw.InfoLine ln = info.get(0);
                int lc = isToday ? Color.WHITE : !inMonth ? FAINT : ln.lunar ? SOFT : ln.color;
                drawCellLine(cv, ln.s, cx, cy + 38 * s, cw - 10 * s, 22 * s, lc, s);
            }
        }
        cv.drawRect(L, footTop, R, footTop + 2, fill(LINE));
        float fy = footTop + 58 * s;
        if (!ups.isEmpty()) {
            cv.drawCircle(75 * s, fy - 11 * s, 6 * s, fill(GREEN));
            List<String> ns = new ArrayList<>();
            JSONObject target = ups.get(0);
            for (int i = 0; i < Math.min(2, ups.size()); i++) {
                JSONObject it = ups.get(i);
                ns.add(md(it.optString("d")) + (it.optString("tm").isEmpty() ? "" : " " + it.optString("tm")) + " " + clean(it.optString("n")));
                if ("機票搶票".equals(it.optString("k")) || it.optString("n").contains("搶票")) target = it;
            }
            long left = dayOf(target.optString("d")) - today;
            String badge = left <= 0 ? "今天" : "剩 " + left + " 天";
            TextPaint bp = text(31 * s, TAGFG, true);
            float bw = bp.measureText(badge) + 44 * s;
            cv.drawRoundRect(new RectF(R - 40 * s - bw, fy - 39 * s, R - 40 * s, fy + 17 * s), 28 * s, 28 * s, fill(TAGBG));
            bp.setTextAlign(Paint.Align.CENTER);
            cv.drawText(badge, R - 40 * s - bw / 2f, fy - 0 * s, bp);
            fitText(cv, "下一個：" + TextUtils.join(" ・ ", ns), 102 * s, fy, 30 * s, R - 102 * s - bw - 60 * s, MID, false, Paint.Align.LEFT);
        } else {
            cv.drawText(cal == null || list == null ? "正在讀取…" : "近期沒有提醒或活動", 102 * s, fy, text(30 * s, MID, false));
        }
        cv.restore();
        return out;
    }
}
