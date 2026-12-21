package com.bearbaby.webos;

import android.content.Context;
import android.text.TextUtils;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;

/** The same CWA forecast feed used by the WebOS weather page. */
final class LockWeather {
    private static final String FEED = "https://bearbabybaby-ai.github.io/bearbao-webos/wx/cwa.json";
    private static final long RETRY_MS = 5 * 60000L, REFRESH_MS = 30 * 60000L;
    private static final long MAX_CACHE_MS = 3 * LockRainForecast.HOUR;
    private static volatile Cache cache;
    private static long lastAttempt;
    private static boolean loading;

    private static final class Cache {
        final JSONObject towns;
        final long at;
        Cache(JSONObject towns, long at) { this.towns = towns; this.at = at; }
    }

    static final class Line {
        final String text;
        final boolean red;
        final String[] temperatures;
        Line(String text, boolean red) { this(text, red, new String[8]); }
        Line(String text, boolean red, String[] temperatures) {
            this.text = text; this.red = red; this.temperatures = temperatures;
        }
    }

    private LockWeather() {}

    static synchronized void request(Context context, long now) {
        if (loading || (lastAttempt != 0 && now >= lastAttempt && now - lastAttempt < RETRY_MS)) return;
        Cache previous = cache;
        if (previous != null && now >= previous.at && now - previous.at < REFRESH_MS) return;
        loading = true;
        lastAttempt = now;
        Context app = context.getApplicationContext();
        new Thread(() -> {
            try {
                JSONObject towns = new JSONObject(download());
                if (!towns.has("1001601")) return;
                cache = new Cache(towns, System.currentTimeMillis());
                LockCalendar.refresh(app, false);
            } catch (Exception ignored) {
                // Keep a recent forecast if the network is temporarily unavailable.
            } finally {
                synchronized (LockWeather.class) { loading = false; }
            }
        }, "webos-lock-forecast").start();
    }

    private static String download() throws Exception {
        HttpURLConnection con = (HttpURLConnection) new URL(FEED).openConnection();
        con.setConnectTimeout(4000);
        con.setReadTimeout(4500);
        try (InputStream in = con.getInputStream()) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            for (int n; (n = in.read(buf)) != -1;) {
                if (out.size() + n > 2_000_000) throw new IllegalStateException("Forecast response too large");
                out.write(buf, 0, n);
            }
            return out.toString("UTF-8");
        } finally {
            con.disconnect();
        }
    }

    static Line line(Context context, long now) {
        Cache c = cache;
        if (c == null || now < c.at || now - c.at > MAX_CACHE_MS) return new Line("天氣預報暫無資料", false);
        return fromTown(c.towns.optJSONObject(townId(WidgetData.area(context))), now);
    }

    static Line fromTown(JSONObject town, long now) {
        JSONArray h = town == null ? null : town.optJSONArray("h");
        List<LockRainForecast.Slot> slots = new ArrayList<>();
        String[] temperatures = new String[8];
        java.text.SimpleDateFormat date = new java.text.SimpleDateFormat("yyyy/MM/dd", java.util.Locale.TAIWAN);
        date.setTimeZone(WidgetData.TPE);
        String today = date.format(new java.util.Date(now));
        JSONObject current = null, hazard = null;
        long hazardAt = Long.MAX_VALUE;
        String hazardDetail = "";
        long currentAt = -1;
        for (int i = 0; h != null && i < h.length(); i++) {
            JSONObject row = h.optJSONObject(i);
            if (row == null) continue;
            long at = time(row);
            if (at < 0) continue;
            String sky = val(row, "wx"), temperature = val(row, "temp");
            slots.add(new LockRainForecast.Slot(at, sky));
            String clock = row.optString("t");
            if (row.optString("d").equals(today) && clock.endsWith(":00")) {
                int hr = Integer.parseInt(clock.substring(0, 2));
                if (hr % 3 == 0 && !temperature.isEmpty()) temperatures[hr / 3] = temperature + "°C";
            }
            if (at >= now - LockRainForecast.HOUR && at <= now + 12 * LockRainForecast.HOUR && at < hazardAt) {
                String detail = otherHazard(row, sky);
                if (!detail.isEmpty()) {
                    hazard = row;
                    hazardAt = at;
                    hazardDetail = detail;
                }
            }
            if (at <= now && now - at < 3 * LockRainForecast.HOUR && at > currentAt) {
                current = row;
                currentAt = at;
            }
        }
        String warning = LockRainForecast.warning(slots, now);
        if (!warning.isEmpty()) return new Line(warning, true, temperatures);
        if (hazard != null) return new Line("預估 " + (hazard.optString("d").equals(today) ? "" : "明天 ")
            + hazard.optString("t") + " " + hazardDetail, true, temperatures);
        if (current == null) return new Line("天氣預報暫無資料", false, temperatures);
        List<String> parts = new ArrayList<>();
        String temp = val(current, "temp"), sky = val(current, "wx");
        String condition = ((temp.isEmpty() ? "" : temp + "°C ") + sky).trim();
        if (!condition.isEmpty()) parts.add(condition);
        String wind = val(current, "wd"), scale = val(current, "bf");
        String windLine = (wind + " " + (scale.isEmpty() ? "" : scale + " 級")).trim();
        if (!windLine.isEmpty()) parts.add(windLine);
        String wave = currentWave(town.optJSONArray("c"), now);
        if (!wave.isEmpty()) parts.add("浪高 " + wave + " 公尺");
        return new Line(parts.isEmpty() ? "天氣預報暫無資料" : TextUtils.join("・", parts), false, temperatures);
    }

    private static String otherHazard(JSONObject row, String sky) {
        for (String keyword : new String[]{"颱風", "暴風", "豪大雨", "豪雨", "暴雨", "雷雨"}) {
            if (sky.contains(keyword)) return keyword;
        }
        double apparent = row.optDouble("at", Double.NaN);
        if (apparent < 12) return "體感 " + val(row, "at") + "°C";
        String scale = val(row, "bf");
        if (scale.matches("(≥|>=)?[0-9]{1,2}") && Integer.parseInt(scale.replace("≥", "").replace(">=", "")) > 6)
            return "風力 " + scale + " 級";
        return "";
    }

    private static String currentWave(JSONArray rows, long now) {
        String wave = "";
        long chosen = -1;
        for (int i = 0; rows != null && i < rows.length(); i++) {
            JSONObject row = rows.optJSONObject(i);
            if (row == null) continue;
            long at = time(row);
            String value = val(row, "wh");
            if (at > chosen && at <= now && now - at < 3 * LockRainForecast.HOUR && !value.isEmpty()) {
                chosen = at;
                wave = value;
            }
        }
        return wave;
    }

    private static long time(JSONObject row) {
        return LockRainForecast.slotTime(row.optString("d"), row.optString("t"));
    }

    private static String val(JSONObject o, String key) {
        String raw = o.optString(key, "").trim();
        return o.isNull(key) || raw.equals("-") || raw.equals("—") ? "" : raw;
    }

    private static String townId(String area) {
        switch (area) {
            case "湖西鄉": return "1001602";
            case "白沙鄉": return "1001603";
            case "西嶼鄉": return "1001604";
            case "望安鄉": return "1001605";
            case "七美鄉": return "1001606";
            default: return "1001601";
        }
    }
}
