package com.yejun.rescene;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Re-registers the morning alarm and the periodic update job after reboot / app update. */
public class BootReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        Context app = context.getApplicationContext();
        try {
            ScheduleAlarmScheduler.sync(app);
        } catch (Exception ignored) {}
        // v1.2.3: network callbacks do not survive a reboot → register the widget's
        // network-regain trigger again and refresh the widget if its cache is stale.
        try {
            WidgetUpdater.registerNetworkTrigger(app);
        } catch (Throwable ignored) {}
        try {
            WidgetUpdater.refreshIfStaleAsync(app);
        } catch (Throwable ignored) {}
    }
}
