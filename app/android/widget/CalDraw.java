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
 *  顏色全部還原改版前原配色：一般格白底、今天藍格、週末紅字、農曆灰字、標籤用原本類別色底白字，不新創顏色（鎖屏）；
 *  桌面小工具的顏色在 WidgetData，依時段跟外框一起換。 */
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

    /** 小工具月曆的最小／最大格高（dp） */
    private static final float MIN_CELL = 12f, MAX_CELL = 200f, TITLE_H = 15f, WEEK_H = 11f, GAP = 2f;

    private static int weeks(int year, int month) {
        GregorianCalendar g = new GregorianCalendar(TimeZone.getTimeZone("UTC"));
        g.clear(); g.set(year, month - 1, 1);
        return (g.get(Calendar.DAY_OF_WEEK) - 1 + g.getActualMaximum(Calendar.DAY_OF_MONTH) + 6) / 7;
    }

    /** 這個月的月曆最少要多高（dp） */
    static float minHeight(int year, int month) { return TITLE_H + WEEK_H + weeks(year, month) * (MIN_CELL + GAP); }

    /** 只畫今天這一週時最少要多高（dp），不放年月標題 */
    static float minWeekHeight() { return WEEK_H + MIN_CELL + GAP; }

    /** 小工具用整張月曆圖（標題＋星期列＋格）：寬度一定填滿 wDp，格高依可用高度 hDp 調整；s 是每 dp 幾個像素 */
    static Bitmap calendarBitmap(float wDp, float hDp, float s, int year, int month, JSONObject marks, long today, int p) {
        return calendarBitmap(wDp, hDp, s, year, month, marks, today, p, false);
    }

    /** week＝true 時只畫今天這一週（小工具很矮時用） */
    static Bitmap calendarBitmap(float wDp, float hDp, float s, int year, int month, JSONObject marks, long today, int p, boolean week) {
        int rows = week ? 1 : weeks(year, month);
        float titleH = week ? 0 : TITLE_H;
        float cell = (hDp - titleH - WEEK_H - GAP * rows) / rows;
        cell = Math.max(MIN_CELL, Math.min(MAX_CELL, cell));
        int w = Math.round(wDp * s), h = Math.round((titleH + WEEK_H + rows * (cell + GAP)) * s);
        Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(out);
        if (!week) cv.drawText("國曆 " + year + " 年 " + month + " 月", w / 2f, 12 * s, text(12.5f * s, WidgetData.head(p), true));
        String[] wk = {"日", "一", "二", "三", "四", "五", "六"};
        float gap = GAP * s, cellW = (w - gap * 6) / 7f, cellH = cell * s;
        for (int i = 0; i < 7; i++) {
            TextPaint t = text(9.5f * s, i == 0 || i == 6 ? WidgetData.weekend(p) : WidgetData.sub(p), true);
            cv.drawText(wk[i], i * (cellW + gap) + cellW / 2f, (titleH + 9) * s, t);
        }
        GregorianCalendar g = new GregorianCalendar(TimeZone.getTimeZone("UTC"));
        g.clear(); g.set(year, month - 1, 1);
        int lead = g.get(Calendar.DAY_OF_WEEK) - 1, days = g.getActualMaximum(Calendar.DAY_OF_MONTH);
        long first = WidgetData.dayNumber(year, month, 1);
        int skip = week ? (int) Math.max(0, today - first + lead) / 7 * 7 : 0;
        for (int i = 0; i < rows * 7; i++) {
            float x = (i % 7) * (cellW + gap), y = (titleH + WEEK_H) * s + (i / 7) * (cellH + gap);
            int d = i + skip - lead + 1;
            RectF box = new RectF(x, y, x + cellW, y + cellH);
            if (d < 1 || d > days) {
                cv.drawRoundRect(box, 4 * s, 4 * s, fill(WidgetData.blank(p)));
                continue;
            }
            long dayNo = first + d - 1;
            JSONArray mk = marks == null ? null : marks.optJSONArray(WidgetData.dateKey(dayNo));
            widgetCell(cv, box, d, dayNo == today, i % 7 == 0 || i % 7 == 6, lines(dayNo, mk, new int[1]), s, p);
        }
        return out;
    }

    /** 小工具的一格：上排日期＋農曆，下面放標籤；格子矮到放不下標籤時，標籤排在日期右邊 */
    private static void widgetCell(Canvas cv, RectF r, int day, boolean isToday, boolean weekend, List<InfoLine> info, float s, int p) {
        cv.drawRoundRect(r, 4 * s, 4 * s, fill(isToday ? WidgetData.todayBg(p) : WidgetData.cell(p)));
        List<InfoLine> tags = new ArrayList<>();
        String lunar = "";
        for (InfoLine l : info) { if (l.lunar) lunar = l.s; else tags.add(l); }
        float headH = Math.min(r.height(), Math.max(MIN_CELL * s, Math.min(18 * s, r.height() * 0.52f)));
        int slots = Math.min(tags.size(), (int) ((r.height() - headH) / (9 * s)));
        boolean inline = slots == 0 && !tags.isEmpty();
        TextPaint num = text(Math.min(14 * s, headH * 0.82f), isToday ? WidgetData.todayText(p) : weekend ? WidgetData.weekend(p) : WidgetData.text(p), true);
        TextPaint lun = text(Math.min(10 * s, headH * 0.64f), isToday ? WidgetData.todayText(p) : WidgetData.sub(p), false);
        num.setTextAlign(Paint.Align.LEFT);
        lun.setTextAlign(Paint.Align.LEFT);
        String ds = String.valueOf(day);
        float pad = 2 * s, sp = 2.5f * s, room = r.width() - pad * 2, nw = num.measureText(ds), lw = lun.measureText(lunar);
        float base = r.top + headH / 2f + num.getTextSize() * 0.36f;
        if (inline) {
            /* 寬度夠就日期、農曆、標籤都放；不夠就留日期與標籤 */
            InfoLine tag = tags.get(0);
            boolean both = room - nw - lw - sp * 2 >= 24 * s;
            float x = r.left + pad;
            cv.drawText(ds, x, base, num);
            x += nw + sp;
            if (both) { cv.drawText(lunar, x, base, lun); x += lw + sp; }
            tag(cv, tag, new RectF(x, r.top + 1.5f * s, r.right - pad, r.bottom - 1.5f * s), s, p);
            return;
        }
        if (nw + sp + lw > room) { lun.setTextScaleX(Math.max(0.6f, (room - nw - sp) / lw)); lw = lun.measureText(lunar); }
        float x = r.centerX() - (nw + sp + lw) / 2f;
        cv.drawText(ds, x, base, num);
        cv.drawText(lunar, x + nw + sp, base, lun);
        if (slots == 0) return;
        float slotH = Math.min(13 * s, (r.height() - headH - s) / slots);
        for (int j = 0; j < slots; j++) {
            float ty = r.top + headH + j * slotH;
            tag(cv, tags.get(j), new RectF(r.left + pad, ty, r.right - pad, ty + slotH - s), s, p);
        }
    }

    /** 標籤：類別同色系底與字；字太長先縮字，再橫向壓進格子，不截斷 */
    private static void tag(Canvas cv, InfoLine line, RectF r, float s, int p) {
        cv.drawRoundRect(r, 3 * s, 3 * s, fill(WidgetData.tagBg(line.color, p)));
        TextPaint tp = text(Math.min(10 * s, r.height() * 0.78f), WidgetData.tagText(line.color, p), true);
        float room = r.width() - 2 * s;
        while (tp.getTextSize() > 7 * s && tp.measureText(line.s) > room) tp.setTextSize(tp.getTextSize() - 0.5f * s);
        float w = tp.measureText(line.s);
        if (w > room) tp.setTextScaleX(room / w);
        cv.drawText(line.s, r.centerX(), r.centerY() + tp.getTextSize() * 0.36f, tp);
    }
}
