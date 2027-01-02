package com.bearbaby.webos;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import java.io.File;
import java.io.FileOutputStream;
import android.graphics.Rect;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.RemoteViews;
import android.widget.TextView;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class WidgetLayoutTest {
    private Context context(float fontScale) {
        Context base = InstrumentationRegistry.getInstrumentation().getTargetContext();
        Configuration c = new Configuration(base.getResources().getConfiguration());
        c.fontScale = fontScale;
        return base.createConfigurationContext(c);
    }
    private int px(Context c, int dp) {
        return Math.round(dp * c.getResources().getDisplayMetrics().density);
    }
    private void layout(View view, int width, int height) {
        view.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(Math.max(0, height), height < 0 ? View.MeasureSpec.UNSPECIFIED : View.MeasureSpec.EXACTLY));
        view.layout(0, 0, view.getMeasuredWidth(), view.getMeasuredHeight());
    }
    private void ui(Runnable run) {
        InstrumentationRegistry.getInstrumentation().runOnMainSync(run);
    }
    private void saveView(Context context, View view, String name) {
        File dir = new File(context.getExternalFilesDir(null), "widget-tests");
        dir.mkdirs();
        Bitmap image = Bitmap.createBitmap(view.getWidth(), view.getHeight(), Bitmap.Config.ARGB_8888);
        view.draw(new Canvas(image));
        try (FileOutputStream out = new FileOutputStream(new File(dir, name + ".png"))) {
            image.compress(Bitmap.CompressFormat.PNG, 100, out);
        } catch (Exception e) { throw new AssertionError(e); }
        image.recycle();
    }
    private void assertTextFits(View root, int id) {
        TextView t = root.findViewById(id);
        assertNotNull(t.getLayout());
        assertEquals(t.getText().length(), t.getLayout().getLineEnd(t.getLayout().getLineCount() - 1));
        for (int i = 0; i < t.getLayout().getLineCount(); i++) assertEquals(0, t.getLayout().getEllipsisCount(i));
        assertTrue("text height clipped", t.getHeight() >= t.getLayout().getHeight() + t.getCompoundPaddingTop() + t.getCompoundPaddingBottom());
        Rect r = new Rect(0, 0, t.getWidth(), t.getHeight());
        if (root != t) ((ViewGroup) root).offsetDescendantRectToMyCoords(t, r);
        assertTrue("text below row", r.bottom <= root.getHeight());
    }
    @Test public void calendarUsesFullWidthForFourFiveSixWeekMonths() {
        ui(() -> {
            Context c = context(1f);
            for (int month : new int[]{2, 12, 8}) {
                int year = 2026;
                for (int widthDp : new int[]{226, 336, 576}) {
                    Bitmap bitmap = CalDraw.calendarBitmap(widthDp, month == 8 ? 60 : 200, 2f, year, month, null, WidgetData.dayNumber(year, month, 20), WidgetData.DAY);
                    RemoteViews rv = new RemoteViews(c.getPackageName(), R.layout.widget_calendar);
                    rv.setImageViewBitmap(R.id.calImg, bitmap);
                    ImageView image = (ImageView) rv.apply(c, new FrameLayout(c));
                    int width = px(c, widthDp);
                    layout(image, width, -1);
                    if (month == 12 && widthDp == 336) saveView(c, image, "calendar-336dp");
                    Rect bounds = image.getDrawable().getBounds();
                    float[] values = new float[9]; image.getImageMatrix().getValues(values);
                    assertEquals("calendar must fill width", width, bounds.width() * values[0], 2f);
                    assertEquals("calendar aspect ratio", width * bitmap.getHeight() / (float) bitmap.getWidth(), image.getHeight(), 2f);
                }
            }
        });
    }
    @Test public void narrowAndLargeFontRowsKeepAllText() {
        ui(() -> {
            for (float scale : new float[]{1f, 1.5f, 2f}) {
                Context c = context(scale);
                for (int width : new int[]{226, 336, 576}) {
                    RemoteViews rv = ReminderWidget.conditionsRow(c, WidgetData.DAY, ReminderWidget.wide(c, width));
                    rv.setTextViewText(R.id.tideBody, "緩慢分海 10:17\n緩慢合海 04:20、15:47\n安全通行 10:50–14:50\n安全通行 22:50–23:59");
                    rv.setTextViewText(R.id.wxBody, "多雲時晴 16～19°C\n東北風6級以上、陣風10級、降雨機率80%\n浪高2.5～4.0公尺\n風浪偏強，請留意船班公告與海邊安全");
                    View row = rv.apply(c, new FrameLayout(c)); layout(row, px(c, width), -1);
                    if (width == 336 && scale == 1f) saveView(c, row, "conditions-336dp");
                    for (int id : new int[]{R.id.tideBody, R.id.wxBody, R.id.wxTitle, R.id.tideDate}) assertTextFits(row, id);
                    RemoteViews reminder = new RemoteViews(c.getPackageName(), ReminderWidget.wide(c, width) ? R.layout.widget_item_wide : R.layout.widget_item);
                    reminder.setTextViewText(R.id.itemTitle, "重要資訊提醒：這是一筆很長的事項名稱，必須完整換行而且不能省略任何內容");
                    reminder.setTextViewText(R.id.itemWhen, "12/20（週日）17:30");
                    View item = reminder.apply(c, new FrameLayout(c)); layout(item, px(c, width), -1);
                    assertTextFits(item, R.id.itemTitle); assertTextFits(item, R.id.itemWhen);
                }
            }
        });
    }
    /* 桌面回報的高度比實際大（OPPO），月曆仍要填滿、分海風浪仍要完整 */
    @Test public void calendarFillsAndConditionsStayWholeAtRealSize() throws Exception {
        String month = WidgetData.dateKey(WidgetData.today()).substring(0, 8);
        WidgetData.memCal = new JSONObject().put("marks", new JSONObject()
            .put(month + "03", new JSONArray().put(new JSONObject().put("t", "🎂 測試").put("c", "#BE185D").put("r", 0)))).toString();
        WidgetData.memTide = null;
        ui(() -> {
            Context c = context(1f);
            for (int[] s : new int[][]{{505,358,311},{505,311,311},{505,400,311},{360,420,370},{360,360,360},{360,700,640}}) {
                android.appwidget.AppWidgetHostView host = new android.appwidget.AppWidgetHostView(c);
                layout(host, px(c, s[0]), px(c, s[2]));
                host.updateAppWidget(ReminderWidget.build(c, 0, s[0], s[1]));
                layout(host, px(c, s[0]), px(c, s[2]));
                String at = s[0] + "x" + s[2] + " reported " + s[1];
                View root = host.findViewById(R.id.root);
                ImageView cal = host.findViewById(R.id.calImg);
                View conditions = host.findViewById(R.id.conditions);
                saveView(c, host, "fixed-" + s[0] + "x" + s[2] + "-reported-" + s[1]);
                assertNotNull("fixed layout expected " + at, conditions);
                assertCalendarDrawn(host, at);
                assertEquals("widget filled " + at, px(c, s[2]), root.getHeight());
                assertEquals("conditions reach bottom " + at, root.getHeight() - root.getPaddingBottom(), conditions.getBottom(), 2);
                assertTrue("calendar above conditions " + at, cal.getBottom() <= conditions.getTop());
                for (int id : new int[]{R.id.tideBody, R.id.wxBody}) assertTextFits(conditions, id);
                float drawn = cal.getDrawable().getIntrinsicWidth() / (float) cal.getDrawable().getIntrinsicHeight();
                float shown = cal.getWidth() / (float) cal.getHeight();
                assertEquals("calendar not squashed " + at, 1f, shown / drawn, 0.12f);
            }
        });
        WidgetData.memCal = null;
    }
    private static double lum(int c) {
        double[] v = {android.graphics.Color.red(c) / 255.0, android.graphics.Color.green(c) / 255.0, android.graphics.Color.blue(c) / 255.0};
        for (int i = 0; i < 3; i++) v[i] = v[i] <= 0.03928 ? v[i] / 12.92 : Math.pow((v[i] + 0.055) / 1.055, 2.4);
        return 0.2126 * v[0] + 0.7152 * v[1] + 0.0722 * v[2];
    }
    private static void readable(String what, int a, int b) {
        double x = lum(a), y = lum(b), r = (Math.max(x, y) + 0.05) / (Math.min(x, y) + 0.05);
        assertTrue(what + " contrast " + r, r >= 4.5);
    }
    /* 四個時段的配色：字都要看得清楚，並各存一張畫面 */
    @Test public void everyPeriodIsReadable() throws Exception {
        String month = WidgetData.dateKey(WidgetData.today()).substring(0, 8);
        WidgetData.memCal = new JSONObject().put("marks", new JSONObject()
            .put(month + "03", new JSONArray().put(new JSONObject().put("t", "🎂 測試").put("c", "#BE185D").put("r", 0)))
            .put(month + "13", new JSONArray().put(new JSONObject().put("t", "搶票測試").put("c", "#C2410C").put("r", 4)))
            .put(month + "26", new JSONArray().put(new JSONObject().put("t", "活動").put("c", "#1D4ED8").put("r", 4)))).toString();
        ui(() -> {
            Context c = context(1f);
            int[] root = {R.drawable.widget_bg_dawn, R.drawable.widget_bg_day, R.drawable.widget_bg_dusk, R.drawable.widget_bg_night};
            int[] tide = {R.drawable.widget_tide_dawn, R.drawable.widget_tide_day, R.drawable.widget_tide_dusk, R.drawable.widget_tide_night};
            int[] wx = {R.drawable.widget_wx_dawn, R.drawable.widget_wx_day, R.drawable.widget_wx_dusk, R.drawable.widget_wx_night};
            for (int p = 0; p < 4; p++) {
                int bg = solid(c, root[p]), tb = solid(c, tide[p]), wb = solid(c, wx[p]);
                readable("head " + p, WidgetData.head(p), bg);
                readable("week " + p, WidgetData.sub(p), bg);
                readable("weekend head " + p, WidgetData.weekend(p), bg);
                readable("day " + p, WidgetData.text(p), WidgetData.cell(p));
                readable("lunar " + p, WidgetData.sub(p), WidgetData.cell(p));
                readable("weekend " + p, WidgetData.weekend(p), WidgetData.cell(p));
                readable("today " + p, WidgetData.todayText(p), WidgetData.todayBg(p));
                for (int b : new int[]{tb, wb}) { readable("text " + p, WidgetData.text(p), b); readable("sub " + p, WidgetData.sub(p), b); }
                readable("sep " + p, WidgetData.sep(p), tb);
                readable("mer " + p, WidgetData.mer(p), tb);
                for (int l = 0; l < 3; l++) readable("risk " + l + " " + p, WidgetData.risk(l, p), wb);
                for (String k : new String[]{"#BE185D", "#854D0E", "#C2410C", "#B91C1C", "#1D4ED8", "#6D28D9", "#0E7490", "#15803D", "#4D7C0F", "#A21CAF", "#1F2937", "#0F766E"}) {
                    int t = android.graphics.Color.parseColor(k);
                    readable("tag " + k + " " + p, WidgetData.tagText(t, p), WidgetData.tagBg(t, p));
                }
                android.appwidget.AppWidgetHostView host = new android.appwidget.AppWidgetHostView(c);
                layout(host, px(c, 360), px(c, 224));
                host.updateAppWidget(ReminderWidget.build(c, 0, 360, 240, p));
                layout(host, px(c, 360), px(c, 224));
                assertCalendarDrawn(host, "period " + p);
                saveView(c, host, "color-" + p);
            }
        });
        WidgetData.memCal = null;
    }
    private static int solid(Context c, int id) {
        return ((android.graphics.drawable.GradientDrawable) c.getDrawable(id)).getColor().getDefaultColor();
    }
    /* 月曆真的有畫出東西，不是一片空白 */
    private void assertCalendarDrawn(View root, String at) {
        ImageView cal = root.findViewById(R.id.calImg);
        assertNotNull("calendar exists " + at, cal);
        assertNotNull("calendar has picture " + at, cal.getDrawable());
        assertTrue("calendar visible " + at + " height " + cal.getHeight(), cal.getHeight() >= px(root.getContext(), 20));
        Bitmap image = Bitmap.createBitmap(cal.getWidth(), cal.getHeight(), Bitmap.Config.ARGB_8888);
        cal.draw(new Canvas(image));
        java.util.Set<Integer> colors = new java.util.HashSet<>();
        for (int x = 0; x < image.getWidth(); x += 3) for (int y = 0; y < image.getHeight(); y += 3) colors.add(image.getPixel(x, y));
        image.recycle();
        assertTrue("calendar not blank " + at, colors.size() > 8);
    }
    private void realData() throws Exception {
        WidgetData.memCal = "{}";
        WidgetData.memTide = new JSONObject().put(WidgetData.dateKey(WidgetData.today()), new JSONObject()
            .put("sep", new JSONArray().put("09:44")).put("mer", new JSONArray().put("04:01").put("15:08")).put("safe", new JSONArray().put("10:00-14:30"))).toString();
        Context c = InstrumentationRegistry.getInstrumentation().getTargetContext();
        JSONObject fc = new JSONObject(), ma = new JSONObject().put("wave_height_max", new JSONArray().put(2.5));
        Object[][] day = {{"weather_code", 2}, {"temperature_2m_min", 16}, {"temperature_2m_max", 18}, {"wind_speed_10m_max", 12}, {"wind_direction_10m_dominant", 45}, {"wind_gusts_10m_max", 18}, {"precipitation_probability_max", 10}};
        for (Object[] x : day) fc.put((String) x[0], new JSONArray().put(x[1]));
        WidgetData.memWx = new JSONObject().put("area", WidgetData.area(c)).put("date", WidgetData.dateKey(WidgetData.today())).put("at", System.currentTimeMillis())
            .put("fc", new JSONObject().put("daily", fc)).put("ma", new JSONObject().put("daily", ma)).toString();
        WidgetData.Weather wx = WidgetData.weather(c);
        assertNotNull("test weather", wx);
        assertTrue("test weather complete", wx.hasForecast && wx.hasWave);
    }
    private void clearData() { WidgetData.memCal = null; WidgetData.memTide = null; WidgetData.memWx = null; }

    /* 任何大小、回報的大小不準、沒有資料，都不可以空白 */
    @Test public void neverBlankAtAnySize() throws Exception {
        for (boolean data : new boolean[]{true, false}) {
            if (data) realData(); else clearData();
            ui(() -> {
                Context c = context(1f);
                for (int width : new int[]{300, 360, 505}) for (int real : new int[]{160, 200, 224, 260, 311, 480, 700}) for (int reported : new int[]{160, real, real * 3 / 2, real * 3}) {
                    android.appwidget.AppWidgetHostView host = new android.appwidget.AppWidgetHostView(c);
                    layout(host, px(c, width), px(c, real));
                    host.updateAppWidget(ReminderWidget.build(c, 0, width, reported));
                    layout(host, px(c, width), px(c, real));
                    String at = width + "x" + real + " reported " + reported + " data " + data;
                    if (data && reported == real && real < 480) saveView(c, host, "color-size-" + width + "x" + real);
                    assertCalendarDrawn(host, at);
                    for (int id : new int[]{R.id.tideBody, R.id.wxBody}) {
                        assertTrue("conditions have text " + at, ((TextView) host.findViewById(id)).length() > 0);
                        assertTextFits(host.findViewById(R.id.conditions), id);
                    }
                }
            });
        }
        clearData();
    }
    /* 桌面還沒量好大小、只收一張、改大小時也不可以空白 */
    @Test public void neverBlankBeforeSizeIsKnownOrAfterResize() throws Exception {
        realData();
        ui(() -> {
            Context c = context(1f);
            View first = ReminderWidget.build(c, 0, 505, 311).apply(c, new FrameLayout(c));
            layout(first, px(c, 505), px(c, 311));
            assertCalendarDrawn(first, "size unknown");
            assertEquals("full layout when size unknown", View.VISIBLE, first.findViewById(R.id.headRow).getVisibility());
            for (int h : new int[]{160, 224, 311, 700}) {
                View one = ReminderWidget.build(c, 505, h, WidgetData.NIGHT, false).apply(c, new FrameLayout(c));
                layout(one, px(c, 505), px(c, h));
                assertCalendarDrawn(one, "single " + h);
            }
            android.appwidget.AppWidgetHostView host = new android.appwidget.AppWidgetHostView(c);
            host.updateAppWidget(ReminderWidget.build(c, 0, 505, 311));
            for (int h : new int[]{311, 160, 224, 700, 311}) {
                layout(host, px(c, 505), px(c, h));
                layout(host, px(c, 505), px(c, h));
                assertCalendarDrawn(host, "resized " + h);
            }
        });
        clearData();
    }
}
