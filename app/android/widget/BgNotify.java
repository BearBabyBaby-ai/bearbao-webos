package com.bearbaby.webos;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/** 熊寶WebOS 背景通知（不用開 APP）：每天早上 7 點摘要、航班延誤取消、天氣風浪不宜出海。
    資料直接讀雲端只放記憶體；手機只記「今天已經通知過哪些」避免重複跳。 */
final class BgNotify {
    static final String CH = "bear_bg";
    private static final String HUB = "1LOr4_3ugTHvTIi4UIfgVz2atVFh2K32zh7YKrrHxTwk";
    private static final Pattern BAD = Pattern.compile("延誤|延後|延遲|取消|停飛|改降|返航|轉降|(?i)cancel|delay");
    private static final Pattern BAD_WX = Pattern.compile("豪雨|大雨|颱風|暴雨|雷");

    private BgNotify() {}

    private static SharedPreferences sp(Context c) { return c.getSharedPreferences("com.bearbaby.webos.bgnotify", Context.MODE_PRIVATE); }

    private static int flags() { return PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0); }

    /** 下一個早上 7 點叫醒一次（裝置休眠也會叫） */
    static void scheduleMorning(Context c) {
        try {
            AlarmManager alarm = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
            if (alarm == null) return;
            Calendar next = Calendar.getInstance(WidgetData.TPE);
            next.set(Calendar.HOUR_OF_DAY, 7);
            next.set(Calendar.MINUTE, 0);
            next.set(Calendar.SECOND, 0);
            next.set(Calendar.MILLISECOND, 0);
            if (next.getTimeInMillis() <= System.currentTimeMillis()) next.add(Calendar.DAY_OF_MONTH, 1);
            Intent i = new Intent(c, LockCalReceiver.class).setAction("com.bearbaby.webos.MORNING");
            PendingIntent pi = PendingIntent.getBroadcast(c, 31, i, flags());
            if (Build.VERSION.SDK_INT >= 23) alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next.getTimeInMillis(), pi);
            else alarm.set(AlarmManager.RTC_WAKEUP, next.getTimeInMillis(), pi);
        } catch (Exception ignored) {}
    }

    private static void channel(Context c) {
        if (Build.VERSION.SDK_INT < 26) return;
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null && nm.getNotificationChannel(CH) == null)
            nm.createNotificationChannel(new NotificationChannel(CH, "熊寶摘要與異常通知", NotificationManager.IMPORTANCE_HIGH));
    }

    private static void post(Context c, int id, String title, String body, String view) {
        try {
            channel(c);
            NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) return;
            Intent open = new Intent(c, MainActivity.class);
            open.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            open.putExtra("xbView", view);
            PendingIntent pi = PendingIntent.getActivity(c, 40 + id, open, flags());
            Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(c, CH) : new Notification.Builder(c);
            b.setSmallIcon(android.R.drawable.ic_dialog_info).setContentTitle(title).setContentText(body.split("\n")[0])
                .setStyle(new Notification.BigTextStyle().bigText(body)).setAutoCancel(true).setContentIntent(pi);
            nm.notify(9000 + id, b.build());
        } catch (Exception ignored) {}
    }

    /** 今天這個 key 已通知過就不再跳 */
    private static boolean once(Context c, String key) {
        SharedPreferences p = sp(c);
        String today = WidgetData.dateKey(WidgetData.today());
        String day = p.getString("day", "");
        String sent = today.equals(day) ? p.getString("sent", "") : "";
        String h = Integer.toHexString(key.hashCode());
        if (("," + sent + ",").contains("," + h + ",")) return false;
        p.edit().putString("day", today).putString("sent", sent.isEmpty() ? h : sent + "," + h).apply();
        return true;
    }

    /** 在背景執行緒呼叫 */
    static void check(Context c, boolean morningAlarm) {
        scheduleMorning(c);
        int h = Calendar.getInstance(WidgetData.TPE).get(Calendar.HOUR_OF_DAY);
        try { if (WidgetData.needFetch(c)) WidgetData.fetchWeather(c); } catch (Throwable ignored) {}
        List<String> bad = flightsBad();
        /* 1. 早上 7 點摘要（7～11 點之間第一次檢查時補發） */
        if ((morningAlarm || (h >= 7 && h < 11)) && once(c, "morning")) post(c, 1, "熊寶早安摘要 " + WidgetData.monthDay(WidgetData.today()), morning(c, bad), "home");
        /* 2. 航班延誤、取消 */
        List<String> fresh = new ArrayList<>();
        for (String f : bad) if (once(c, "fl|" + f)) fresh.add(f);
        if (!fresh.isEmpty()) post(c, 2, "航班異常 " + fresh.size() + " 班", join(fresh, "\n"), "flight");
        /* 3. 天氣、風浪 */
        WidgetData.Weather w = WidgetData.weather(c);
        if (w != null) {
            if (w.riskLevel == 2 && once(c, "wave")) post(c, 3, "風浪大・不宜出海", WidgetData.area(c) + " " + w.wave + "\n" + w.wind, "wx");
            if (w.sky != null && BAD_WX.matcher(w.sky).find() && once(c, "sky|" + w.sky)) post(c, 4, "天氣注意：" + w.sky, WidgetData.area(c) + " " + w.temp + (w.rain >= 0 ? "・降雨機率 " + w.rain + "%" : ""), "wx");
        }
    }

    private static String join(List<String> l, String sep) {
        StringBuilder b = new StringBuilder();
        for (String s : l) { if (b.length() > 0) b.append(sep); b.append(s); }
        return b.toString();
    }

    private static String morning(Context c, List<String> bad) {
        List<String> out = new ArrayList<>();
        List<List<String>> t = WidgetData.tide(c);
        if (t != null && !(t.get(0).isEmpty() && t.get(1).isEmpty())) {
            String s = "分海";
            if (!t.get(0).isEmpty()) s += " 緩慢分海 " + join(t.get(0), "、");
            if (!t.get(1).isEmpty()) s += " 緩慢合海 " + join(t.get(1), "、");
            if (!t.get(2).isEmpty()) s += " 安全通行 " + join(t.get(2), " ");
            out.add(s);
        }
        WidgetData.Weather w = WidgetData.weather(c);
        if (w != null) out.add("天氣 " + WidgetData.area(c) + " " + w.sky + " " + w.temp + (w.rain >= 0 ? " 降雨" + w.rain + "%" : "") + "・" + w.wave + "・" + w.riskText.replaceAll("^[^一-鿿]+", ""));
        out.add(bad.isEmpty() ? "抵達航班 目前沒有延誤或取消" : "抵達航班 異常 " + bad.size() + " 班：" + join(bad, "、"));
        List<WidgetData.Item> rem = WidgetData.reminders(c);
        List<String> today = new ArrayList<>();
        long d = WidgetData.today();
        if (rem != null) for (WidgetData.Item it : rem) if (it.day == d) today.add(it.title.replaceAll("^\\S+\\s", "") + (it.minutes >= 0 ? String.format(Locale.ROOT, " %02d:%02d", it.minutes / 60, it.minutes % 60) : ""));
        out.add(today.isEmpty() ? "今天沒有提醒" : "今天提醒：" + join(today, "、"));
        return join(out, "\n");
    }

    private static List<String> flightsBad() {
        List<String> out = new ArrayList<>();
        try {
            for (int k = 0; k < 1; k++) {   /* 只看抵達澎湖的班次 */
                String t = get("https://docs.google.com/spreadsheets/d/" + HUB + "/export?format=csv&gid=" + (k == 0 ? "536522867" : "1862901921"));
                if (t == null) continue;
                List<List<String>> rows = BgSync.csv(t);
                for (int i = 2; i < rows.size(); i++) {
                    List<String> r = rows.get(i);
                    String no = cell(r, 1), rm = cell(r, k == 0 ? 10 : 6);
                    if (no.isEmpty() || !BAD.matcher(rm).find()) continue;
                    out.add((k == 0 ? "抵達 " : "起飛 ") + cell(r, 0).replaceAll("[A-Za-z]+$", "") + no + " " + rm);
                }
            }
        } catch (Exception ignored) {}
        return out;
    }

    private static String cell(List<String> r, int i) { return i < r.size() ? r.get(i).trim() : ""; }

    private static String get(String url) {
        try {
            java.net.HttpURLConnection con = (java.net.HttpURLConnection) new java.net.URL(url).openConnection();
            con.setConnectTimeout(10000);
            con.setReadTimeout(15000);
            try {
                if (con.getResponseCode() != 200) return null;
                java.io.InputStream in = con.getInputStream();
                java.io.ByteArrayOutputStream b = new java.io.ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) b.write(buf, 0, n);
                in.close();
                String s = b.toString("UTF-8");
                return s.trim().startsWith("<") ? null : s;
            } finally { con.disconnect(); }
        } catch (Exception e) { return null; }
    }
}
