package com.yejun.rescene;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Re-registers the morning alarm and the periodic update job after reboot / app update. */
public class BootReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        try {
            ScheduleAlarmScheduler.sync(context.getApplicationContext());
        } catch (Exception ignored) {}
    }
}
