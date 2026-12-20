package com.bearbaby.webos;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.text.TextPaint;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.GregorianCalendar;
import java.util.List;
import java.util.TimeZone;

/** 月曆格共用版型（WebOS／桌面小工具／鎖屏同一版型）：
 *  上區置中日期、下區置中多行資訊、格間分開；
 *  資訊依優先順序：生日＞國曆節慶＞農曆節慶＞24節氣＞搶票／特殊＞農曆。
 *  顏色全部還原改版前原配色：一般格白底、今天藍格、週末紅字、農曆灰字、標籤用原本類別色底白字，不新創顏色。 */
final class CalDraw {
    private CalDraw() {}

    private static int col(String hex, int fallback) {
        try { return Color.parseColor(hex); } catch (Exception e) { return fallback; }
    }

    private static TextPaint text(float size, int color, boolean bold) {
        TextPaint t = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        t.setTextSize(size);
        t.setColor(color);
        t.setTypeface(bold ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        t.setTextAlign(Paint.Align.CENTER);
        return t;
    }

    private static Paint fill(int color) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(color);
        return p;
    }

    static final class InfoLine {
        final String s; final int rank; final int color; final boolean lunar;
        InfoLine(String s, int rank, int color, boolean lunar) { this.s = s; this.rank = rank; this.color = color; this.lunar = lunar; }
    }

    /** 一天的資訊行（依優先順序），回傳同時帶下區底色（最高優先類別原色） */
    static List<InfoLine> lines(long dayNo, JSONArray marks, int[] bgOut) {
        List<InfoLine> out = new ArrayList<>();
        List<String> seen = new ArrayList<>();
        if (marks != null) {
            for (int i = 0; i < marks.length(); i++) {
                JSONObject m = marks.optJSONObject(i);
                if (m == null) continue;
                String t = m.optString("t").trim();
                if (t.isEmpty() || seen.contains(t)) continue;
                seen.add(t);
                out.add(new InfoLine(t, m.optInt("r", 4), col(m.optString("c"), Color.GRAY), false));
            }
        }
        String fest = Lunar.festival(dayNo);
        if (!fest.isEmpty() && !seen.contains(fest) && !seen.contains(fest + "節")) {
            out.add(new InfoLine(fest, 2, col("#A21CAF", Color.GRAY), false));
        }
        String term = Lunar.term(dayNo);
        if (!term.isEmpty() && !seen.contains(term) && !seen.contains(term + "節")) {
            out.add(new InfoLine(term, 3, col("#0F766E", Color.GRAY), false));
        }
        out.sort((a, b) -> Integer.compare(a.rank, b.rank));
        String lun = Lunar.labelFull(dayNo);
        if (!lun.isEmpty()) out.add(new InfoLine(lun, 5, col("#64748B", Color.GRAY), true));
        return out;
    }

    /** 畫月曆格（不含標題／星期列）：回傳格區總高 */
    static float grid(Canvas cv, float x0, float y0, float w, float cellH, float gap, float s,
                      int year, int month, JSONObject marks, long today) {
        long first = WidgetData.dayNumber(year, month, 1);
        GregorianCalendar g = new GregorianCalendar(TimeZone.getTimeZone("UTC"));
        g.clear();
        g.set(year, month - 1, 1);
        int lead = g.get(Calendar.DAY_OF_WEEK) - 1;
        int days = g.getActualMaximum(Calendar.DAY_OF_MONTH);
        int rows = (lead + days + 6) / 7;
        float cellW = (w - gap * 6) / 7f;
        float rad = 14 * s, dateH = cellH * 0.30f;
        for (int i = 0; i < rows * 7; i++) {
            float x = x0 + (i % 7) * (cellW + gap), y = y0 + (i / 7) * (cellH + gap);
            int d = i - lead + 1;
            if (d < 1 || d > days) {
                /* 空格：原配色半透明白格，同高 */
                cv.drawRoundRect(new RectF(x, y, x + cellW, y + cellH), rad, rad, fill(Color.argb(140, 255, 255, 255)));
                continue;
            }
            long dayNo = first + d - 1;
            boolean isToday = dayNo == today, weekend = (i % 7) == 0 || (i % 7) == 6;
            JSONArray mk = marks == null ? null : marks.optJSONArray(WidgetData.dateKey(dayNo));
            int[] bg = new int[1];
            List<InfoLine> lines = lines(dayNo, mk, bg);
            /* 整格原配色：一般格白底、今天藍格；上區日期、下區多行資訊 */
            cv.drawRoundRect(new RectF(x, y, x + cellW, y + cellH), rad, rad,
                fill(isToday ? col("#0A6FB3", Color.BLUE) : Color.argb(238, 255, 255, 255)));
            TextPaint num = text(28 * s, isToday ? Color.WHITE : col(weekend ? "#DC2626" : "#1F2937", Color.BLACK), true);
            cv.drawText(String.valueOf(d), x + cellW / 2f, y + dateH / 2f + 10 * s, num);
            float areaH = cellH - dateH - 6 * s;
            int n = Math.max(1, lines.size());
            float slotH = areaH / n;
            for (int j = 0; j < lines.size(); j++) {
                drawInfo(cv, lines.get(j), isToday, x + cellW / 2f, y + dateH + 3 * s + j * slotH, cellW - 6 * s, slotH, s);
            }
        }
        return rows * (cellH + gap) - gap;
    }

    private static void drawInfo(Canvas cv, InfoLine line, boolean isToday, float cx, float ty, float tw, float slotH, float s) {
        String tag = line.s;
        if (!line.lunar) {
            /* 標籤原配色：類別色底、白字（改版前鎖屏標籤樣式） */
            cv.drawRoundRect(new RectF(cx - tw / 2f, ty, cx + tw / 2f, ty + slotH - 3 * s), 6 * s, 6 * s, fill(line.color));
        }
        float fs = Math.min(17 * s, slotH * 0.72f);
        TextPaint tp = text(fs, line.lunar ? (isToday ? col("#DBEAFE", Color.WHITE) : col("#64748B", Color.GRAY)) : Color.WHITE, !line.lunar);
        while (fs > 11 * s && tp.measureText(tag) > tw - 6 * s) { fs -= 0.5f * s; tp.setTextSize(fs); }
        if (tp.measureText(tag) <= tw - 6 * s) {
            cv.drawText(tag, cx, ty + slotH / 2f + fs * 0.36f, tp);
            return;
        }
        int cut = tag.length() / 2;
        for (int k = cut; k < tag.length(); k++) if ("-－・ ".indexOf(tag.charAt(k)) >= 0) { cut = k + 1; break; }
        String a = tag.substring(0, cut), b = tag.substring(cut);
        float fs2 = Math.min(15 * s, slotH * 0.42f);
        tp.setTextSize(fs2);
        while (fs2 > 8.5f * s && Math.max(tp.measureText(a), tp.measureText(b)) > tw - 6 * s) { fs2 -= 0.5f * s; tp.setTextSize(fs2); }
        float mid = ty + slotH / 2f;
        cv.drawText(a, cx, mid - fs2 * 0.18f, tp);
        cv.drawText(b, cx, mid + fs2 * 0.92f, tp);
    }

    /** 小工具用：指定寬高，格子高度自動撐滿（月曆填滿小工具寬度） */
    static Bitmap calendarBitmap(int w, int h, int year, int month, JSONObject marks, long today) {
        float s = w / 910f;
        float pad = 12 * s, gap = 6 * s, headH = 44 * s, weekH = 44 * s;
        GregorianCalendar g = new GregorianCalendar(TimeZone.getTimeZone("UTC"));
        g.clear(); g.set(year, month - 1, 1);
        int lead = g.get(Calendar.DAY_OF_WEEK) - 1;
        int rows = (lead + g.getActualMaximum(Calendar.DAY_OF_MONTH) + 6) / 7;
        float cellH = Math.max(56 * s, (h - pad * 2 - headH - weekH - gap * (rows - 1)) / rows);
        int H = (int) Math.max(h, pad * 2 + headH + weekH + rows * (cellH + gap) - gap);
        Bitmap out = Bitmap.createBitmap(w, H, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(out);
        TextPaint title = text(38 * s, col("#075985", Color.BLUE), true);
        cv.drawText("國曆 " + year + " 年 " + month + " 月", w / 2f, pad + 34 * s, title);
        String[] wk = {"日", "一", "二", "三", "四", "五", "六"};
        float cellW = (w - pad * 2 - gap * 6) / 7f;
        for (int i = 0; i < 7; i++) {
            TextPaint t = text(25 * s, col(i == 0 || i == 6 ? "#DC2626" : "#334155", Color.BLACK), true);
            cv.drawText(wk[i], pad + i * (cellW + gap) + cellW / 2f, pad + headH + 26 * s, t);
        }
        grid(cv, pad, pad + headH + weekH, w - pad * 2, cellH, gap, s, year, month, marks, today);
        return out;
    }

    /** 小工具用整張月曆圖（標題＋星期列＋格） */
    static Bitmap calendarBitmap(int w, int year, int month, JSONObject marks, long today) {
        float s = w / 910f;
        float pad = 16 * s, gap = 6 * s, cellH = 118 * s, headH = 52 * s, weekH = 38 * s;
        GregorianCalendar g = new GregorianCalendar(TimeZone.getTimeZone("UTC"));
        g.clear(); g.set(year, month - 1, 1);
        int lead = g.get(Calendar.DAY_OF_WEEK) - 1;
        int rows = (lead + g.getActualMaximum(Calendar.DAY_OF_MONTH) + 6) / 7;
        int h = (int) (pad * 2 + headH + weekH + rows * (cellH + gap) - gap);
        Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(out);
        TextPaint title = text(38 * s, col("#075985", Color.BLUE), true);
        cv.drawText("國曆 " + year + " 年 " + month + " 月", w / 2f, pad + 38 * s, title);
        String[] wk = {"日", "一", "二", "三", "四", "五", "六"};
        float cellW = (w - pad * 2 - gap * 6) / 7f;
        for (int i = 0; i < 7; i++) {
            TextPaint t = text(25 * s, col(i == 0 || i == 6 ? "#DC2626" : "#334155", Color.BLACK), true);
            cv.drawText(wk[i], pad + i * (cellW + gap) + cellW / 2f, pad + headH + 28 * s, t);
        }
        grid(cv, pad, pad + headH + weekH, w - pad * 2, cellH, gap, s, year, month, marks, today);
        return out;
    }
}
