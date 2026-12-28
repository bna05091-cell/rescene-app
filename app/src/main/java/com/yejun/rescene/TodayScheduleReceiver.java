package com.yejun.rescene;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Daily ~08:30 KST alarm: checks today's schedule and notifies. */
public class TodayScheduleReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(final Context context, Intent intent) {
        final PendingResult pending = goAsync();
        final Context app = context.getApplicationContext();
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    TodayScheduleNotifier.run(app, false);
                } catch (Throwable ignored) {
                } finally {
                    try { pending.finish(); } catch (Exception ignored) {}
                }
            }
        }, "rescene-schedule").start();
    }
}
