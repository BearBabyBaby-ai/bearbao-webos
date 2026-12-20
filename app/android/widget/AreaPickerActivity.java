package com.bearbaby.webos;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.os.Bundle;

import java.util.ArrayList;
import java.util.List;

/** 小工具的風浪地區下拉選單 */
public class AreaPickerActivity extends Activity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // A collection has one activity PendingIntent; route each row's fill-in intent.
        String view = getIntent() == null ? null : getIntent().getStringExtra("xbWidgetView");
        if ("calendar".equals(view) || "split".equals(view) || "wx".equals(view)) {
            Intent open = new Intent(this, MainActivity.class);
            open.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            open.putExtra("xbView", view);
            startActivity(open);
            finish();
            return;
        }
        final List<String> keys = new ArrayList<>();
        final List<String> labels = new ArrayList<>();
        boolean auto = WidgetData.autoArea(this);
        String current = WidgetData.area(this);
        keys.add("");
        labels.add((auto ? "✔ " : "") + "📍 依定位自動判斷");
        for (String k : WidgetData.AREAS.keySet()) {
            keys.add(k);
            labels.add((!auto && k.equals(current) ? "✔ " : "") + k);
        }
        new AlertDialog.Builder(this)
            .setTitle("選擇風浪地區")
            .setItems(labels.toArray(new String[0]), new DialogInterface.OnClickListener() {
                @Override
                public void onClick(DialogInterface dialog, int which) {
                    WidgetData.prefs(AreaPickerActivity.this).edit().putString("xb.widgetArea", keys.get(which)).apply();
                    ReminderWidget.refresh(AreaPickerActivity.this);
                    finish();
                }
            })
            .setOnCancelListener(new DialogInterface.OnCancelListener() {
                @Override
                public void onCancel(DialogInterface dialog) { finish(); }
            })
            .show();
    }
}

