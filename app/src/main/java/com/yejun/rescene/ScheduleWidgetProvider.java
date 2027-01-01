package com.yejun.rescene;

import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;

/**
 * v1.2.0 — RESCENE home-screen schedule widget provider.
 *
 * <ul>
 *   <li>System refresh (updatePeriodMillis = 30 min), widget added, app foregrounded
 *       ({@link WidgetUpdater#refreshIfStaleAsync}) → re-fetch the latest schedule,</li>
 *   <li>v1.2.3: network becomes available again ({@link #ACTION_NETWORK_AVAILABLE} via the
 *       ConnectivityManager PendingIntent callback on API 26+, or the manifest
 *       CONNECTIVITY_CHANGE broadcast on API 24–25) → refresh so a stale "오프라인" clears
 *       without waiting for the next 30-minute update,</li>
 *   <li>Tap ↻ ({@link #ACTION_REFRESH}) → background refresh + toast, keeping the cached
 *       schedule; the toast distinguishes true offline from a failed request while online,</li>
 *   <li>Tap the card → {@link MainActivity} opened on the calendar tab.</li>
 * </ul>
 */
public class ScheduleWidgetProvider extends AppWidgetProvider {

    /** Sent by the ↻ button on the widget (explicit broadcast inside the app). */
    public static final String ACTION_REFRESH = "com.yejun.rescene.widget.ACTION_REFRESH";

    /** v1.2.3: fired when a network with internet becomes available (see WidgetUpdater). */
    public static final String ACTION_NETWORK_AVAILABLE = "com.yejun.rescene.widget.ACTION_NETWORK_AVAILABLE";

    /** API 24–25 manifest connectivity broadcast (not delivered to manifest receivers on 26+). */
    private static final String ACTION_CONNECTIVITY_CHANGE = "android.net.conn.CONNECTIVITY_CHANGE";

    @Override
    public void onReceive(final Context context, Intent intent) {
        final String action = intent == null ? null : intent.getAction();
        final boolean refreshAction = ACTION_REFRESH.equals(action);
        final boolean networkAction = ACTION_NETWORK_AVAILABLE.equals(action)
                || ACTION_CONNECTIVITY_CHANGE.equals(action);
        final boolean widgetAction = AppWidgetManager.ACTION_APPWIDGET_UPDATE.equals(action)
                || AppWidgetManager.ACTION_APPWIDGET_ENABLED.equals(action);

        if (refreshAction || networkAction || widgetAction) {
            final Context app = context.getApplicationContext();
            if (widgetAction) {
                // Make sure the network-regain trigger exists (idempotent; survives reinstalls
                // via the next widget update and re-registered after reboot by BootReceiver).
                try { WidgetUpdater.registerNetworkTrigger(app); } catch (Throwable ignored) {}
            }
            if (networkAction) {
                // Don't attempt anything when the device is still offline, and throttle bursts.
                if (!WidgetUpdater.isDeviceOnline(app)) return;
                try {
                    long last = AppPrefs.get(app).getLong(AppPrefs.KEY_WIDGET_LAST_ATTEMPT, 0L);
                    if (!WidgetLogic.shouldRefreshOnNetworkAvailable(last, System.currentTimeMillis(),
                            WidgetUpdater.NETWORK_TRIGGER_MIN_GAP_MS)) {
                        return;
                    }
                } catch (Throwable ignored) {}
            }
            final PendingResult pending = goAsync();
            Thread t = new Thread(new Runnable() {
                @Override
                public void run() {
                    int outcome = WidgetLogic.RESULT_OFFLINE;
                    try {
                        // Paint the cached schedule at once (also rolls the date over at midnight),
                        // then refresh from the site.
                        try { WidgetUpdater.renderAll(app); } catch (Throwable ignored) {}
                        outcome = WidgetUpdater.refreshSync(app);
                    } catch (Throwable ignored) {
                    } finally {
                        if (refreshAction) toastResult(app, outcome);
                        try { pending.finish(); } catch (Exception ignored) {}
                    }
                }
            }, "rescene-widget-refresh");
            t.setDaemon(true);
            t.start();
            return;
        }
        super.onReceive(context, intent);
    }

    private static void toastResult(final Context app, final int outcome) {
        // v1.2.3: "오프라인" only when the device really is offline; a failed request on an
        // online device gets its own message instead of the false offline claim.
        final String msg = WidgetLogic.refreshToast(outcome);
        try {
            new Handler(Looper.getMainLooper()).post(new Runnable() {
                @Override
                public void run() {
                    try {
                        Toast.makeText(app, msg, Toast.LENGTH_SHORT).show();
                    } catch (Exception ignored) {}
                }
            });
        } catch (Exception ignored) {}
    }
}
