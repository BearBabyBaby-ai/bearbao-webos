package com.bearbaby.webos;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** 午夜、約每 30 分鐘、開機後、早上 7 點：背景抓資料，更新鎖屏月曆、桌面小工具，並檢查要不要跳通知 */
public class LockCalReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        final PendingResult pending = goAsync();
        final Context app = context.getApplicationContext();
        final String action = intent == null ? "" : String.valueOf(intent.getAction());
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    boolean changed = BgSync.run(app);   /* 先自己去抓最新資料（不用開 App） */
                    if (WidgetData.memCal != null) LockCalendar.refresh(app, false);
                    if (changed) ReminderWidget.render(app);
                    if (WidgetData.needFetch(app)) ReminderWidget.refresh(app);
                    if (Intent.ACTION_BOOT_COMPLETED.equals(action)) LockCalendar.schedule(app);
                    BgNotify.check(app, "com.bearbaby.webos.MORNING".equals(action));
                } catch (Throwable ignored) {
                } finally {
                    pending.finish();
                }
            }
        }).start();
    }
}
