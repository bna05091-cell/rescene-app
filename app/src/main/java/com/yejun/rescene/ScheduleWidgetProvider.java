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
 *   <li>Tap ↻ ({@link #ACTION_REFRESH}) → background refresh + toast, keeping the cached
 *       schedule and flagging "오프라인" when the network is unreachable,</li>
 *   <li>Tap the card → {@link MainActivity} opened on the calendar tab.</li>
 * </ul>
 */
public class ScheduleWidgetProvider extends AppWidgetProvider {

    /** Sent by the ↻ button on the widget (explicit broadcast inside the app). */
    public static final String ACTION_REFRESH = "com.yejun.rescene.widget.ACTION_REFRESH";

    @Override
    public void onReceive(final Context context, Intent intent) {
        final String action = intent == null ? null : intent.getAction();
        if (ACTION_REFRESH.equals(action)
                || AppWidgetManager.ACTION_APPWIDGET_UPDATE.equals(action)) {
            final boolean userTriggered = ACTION_REFRESH.equals(action);
            final PendingResult pending = goAsync();
            final Context app = context.getApplicationContext();
            Thread t = new Thread(new Runnable() {
                @Override
                public void run() {
                    boolean ok = false;
                    try {
                        // Paint the cached schedule at once (also rolls the date over at midnight),
                        // then refresh from the site.
                        try { WidgetUpdater.renderAll(app); } catch (Throwable ignored) {}
                        ok = WidgetUpdater.refreshSync(app);
                    } catch (Throwable ignored) {
                    } finally {
                        if (userTriggered) toastResult(app, ok);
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

    private static void toastResult(final Context app, final boolean ok) {
        final String msg = ok ? "일정을 새로고침했어요" : "오프라인 상태예요 · 저장된 일정을 표시해요";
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
