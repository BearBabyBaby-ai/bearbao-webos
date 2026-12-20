package com.bearbaby.webos;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

final class LockRainForecast {
    static final long HOUR = 3600000L;
    private static final TimeZone TAIPEI = TimeZone.getTimeZone("Asia/Taipei");

    static final class Slot {
        final long time;
        final String sky;
        Slot(long time, String sky) { this.time = time; this.sky = sky; }
    }

    private LockRainForecast() {}

    private static SimpleDateFormat format(String pattern) {
        SimpleDateFormat f = new SimpleDateFormat(pattern, Locale.TAIWAN);
        f.setLenient(false);
        f.setTimeZone(TAIPEI);
        return f;
    }

    static long slotTime(String day, String clock) {
        if (!day.matches("[0-9]{4}/[0-9]{2}/[0-9]{2}") || !clock.matches("[0-9]{2}:[0-9]{2}")) return -1;
        try { return format("yyyy/MM/dd HH:mm").parse(day + " " + clock).getTime(); }
        catch (Exception ignored) { return -1; }
    }

    static boolean isRain(String sky) {
        if (sky == null) return false;
        String text = sky.replace("無降雨", "").replace("無雨", "").replace("不下雨", "");
        return text.replace("降雨機率", "").contains("雨");
    }

    // Forecast category only. Never infer rain from the probability percentage.
    static String warning(List<Slot> input, long now) {
        List<Slot> slots = new ArrayList<>(input);
        Collections.sort(slots, Comparator.comparingLong(s -> s.time));
        long end = now + 12 * HOUR;
        for (int i = 0; i < slots.size(); i++) {
            Slot s = slots.get(i);
            if (s.time < 0) continue;
            if (s.time > end) break;
            if (!isRain(s.sky)) continue;
            if (s.time <= now) {
                // Prefer the actual interval between adjoining one-/three-hour forecast slots.
                long gap = i + 1 < slots.size() ? slots.get(i + 1).time - s.time : HOUR;
                if (gap <= 0 || gap > 3 * HOUR) gap = HOUR;
                if (now < s.time + gap) return "目前時段預報有雨";
                continue;
            }
            Date start = new Date(s.time);
            SimpleDateFormat day = format("yyyy/MM/dd");
            String prefix = day.format(start).equals(day.format(new Date(now))) ? "" : "明天 ";
            return "預估 " + prefix + format("HH:mm").format(start) + " 開始下雨";
        }
        return "";
    }
}
