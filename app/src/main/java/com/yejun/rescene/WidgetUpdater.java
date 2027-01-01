package com.yejun.rescene;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.os.Build;
import android.view.View;
import android.widget.RemoteViews;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * v1.2.0 — refreshes and renders the home-screen schedule widget.
 *
 * <p>Data path (no server change needed):</p>
 * <ol>
 *   <li>GET {@code https://ji1313.pythonanywhere.com/} (gzip, ~190KB) → parse
 *       {@code FIXED_EVENTS} / {@code RECURRING_EVENTS} with {@link ResceneData},</li>
 *   <li>GET {@code /api/load} (tiny) → merge admin {@code config.custom_events},</li>
 *   <li>build the KST today + upcoming list with {@link WidgetData} and cache it in
 *       SharedPreferences ({@code widget_snapshot}) — the widget and the app's offline
 *       fallback screen read this cache when there is no network.</li>
 * </ol>
 *
 * <p>v1.2.3 — the "오프라인" tag is no longer "the last fetch failed". It is shown only while
 * {@link #isDeviceOnline(Context)} says the device itself has no network
 * ({@link WidgetLogic#shouldShowOfflineTag(boolean)}); a failed fetch on an online device is a
 * transient refresh failure that keeps the saved schedule and is retried sooner. A stale offline
 * flag is cleared immediately when the app is online, when a network becomes available
 * ({@link #registerNetworkTrigger(Context)}), or when ↻ is tapped.</p>
 */
public final class WidgetUpdater {

    /** Minimum gap between app-resume refreshes (rotation / quick resumes do not refetch). */
    static final long APP_RESUME_MIN_INTERVAL_MS = 3L * 60L * 1000L;

    /** v1.2.3: network-regain trigger ignores callbacks closer than this to the last attempt. */
    static final long NETWORK_TRIGGER_MIN_GAP_MS = 60L * 1000L;

    /** v1.2.3: a live page load from the site refreshes a widget snapshot older than this. */
    static final long STALE_SNAPSHOT_MS = 15L * 60L * 1000L;

    /** How many items (today + upcoming) the snapshot keeps. */
    private static final int SNAPSHOT_MAX_ITEMS = 16;

    // v1.2.3: roomier than 5s/7s — the homepage is ~190KB gzipped and the user's line can be
    // throttled to 1Mbps, where a 5s connect during radio wake-up is easy to miss.
    private static final int CONNECT_TIMEOUT_MS = 6000;
    private static final int READ_TIMEOUT_MS = 9000;
    private static final int API_CONNECT_TIMEOUT_MS = 5000;
    private static final int API_READ_TIMEOUT_MS = 6000;

    /** Delays before the one fast retry of the homepage fetch. */
    private static final long RETRY_PAUSE_MS = 500L;

    private static final int REQ_WIDGET_REFRESH = 4201;
    private static final int REQ_WIDGET_OPEN = 4202;
    private static final int REQ_WIDGET_NETWORK = 4203;

    private WidgetUpdater() {}

    // ------------------------------------------------------------------ connectivity

    /**
     * v1.2.3: true when Android reports an active network with internet capability.
     *
     * <p>Deliberately checks {@code NET_CAPABILITY_INTERNET} only — NOT
     * {@code NET_CAPABILITY_VALIDATED}. VALIDATED depends on the OS's captive-portal probe and
     * can stay false on carrier / private-DNS / firewall setups while the phone has working
     * internet, which is exactly the false "오프라인" this release removes. When we cannot tell
     * (no ConnectivityManager, exception), assume online so the tag is never a false alarm.</p>
     */
    public static boolean isDeviceOnline(Context ctx) {
        try {
            ConnectivityManager cm = (ConnectivityManager) ctx.getApplicationContext()
                    .getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) return true;
            Network n = cm.getActiveNetwork();
            if (n == null) return false;
            NetworkCapabilities caps = cm.getNetworkCapabilities(n);
            if (caps == null) return false;
            return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET);
        } catch (Throwable t) {
            return true;
        }
    }

    /**
     * v1.2.3: asks the system to run {@link ScheduleWidgetProvider} when a network with internet
     * becomes available, so a widget that went "오프라인" while the phone was in Doze or out of
     * coverage recovers on its own instead of waiting for the next 30-minute update.
     * API 26+ (PendingIntent callback); API 24–25 use the manifest CONNECTIVITY_CHANGE receiver.
     * Idempotent: an earlier registration is released first.
     */
    public static void registerNetworkTrigger(Context ctx) {
        if (Build.VERSION.SDK_INT < 26) return;
        try {
            Context app = ctx.getApplicationContext();
            ConnectivityManager cm = (ConnectivityManager) app
                    .getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) return;
            Intent i = new Intent(app, ScheduleWidgetProvider.class);
            i.setAction(ScheduleWidgetProvider.ACTION_NETWORK_AVAILABLE);
            PendingIntent pi = PendingIntent.getBroadcast(app, REQ_WIDGET_NETWORK, i,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            try { cm.unregisterNetworkCallback(pi); } catch (Throwable ignored) {}
            NetworkRequest req = new NetworkRequest.Builder()
                    .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                    .build();
            cm.registerNetworkCallback(req, pi);
        } catch (Throwable ignored) {}
    }

    // ------------------------------------------------------------------ network refresh

    /**
     * Blocking refresh — call on a background thread. Returns one of
     * {@link WidgetLogic#RESULT_OK}, {@link WidgetLogic#RESULT_OFFLINE},
     * {@link WidgetLogic#RESULT_FAILED_ONLINE}. On success saves the snapshot and clears the
     * offline flag; on failure keeps the previous snapshot and re-renders the widget from cache.
     */
    public static int refreshSync(Context ctx) {
        Context app = ctx.getApplicationContext();
        SharedPreferences sp = AppPrefs.get(app);
        long now = System.currentTimeMillis();
        try {
            // Truly offline: the network attempt would fail anyway — don't wait on timeouts.
            if (!isDeviceOnline(app)) {
                return recordFailure(app, sp, now, WidgetLogic.RESULT_OFFLINE);
            }
            ResceneData.EventsData data = null;
            for (int attempt = 0; attempt < 2 && data == null; attempt++) {
                if (attempt > 0) {
                    try { Thread.sleep(RETRY_PAUSE_MS); } catch (InterruptedException ignored) {}
                }
                long t0 = System.currentTimeMillis();
                String html = HttpFetcher.getOrNull(HttpFetcher.SITE_URL,
                        CONNECT_TIMEOUT_MS, READ_TIMEOUT_MS, "text/html");
                data = html == null ? null : ResceneData.parseEvents(html);
                if (data != null) break;
                // Retry only a fast failure once; a full timeout is not worth another 15 seconds.
                long elapsed = System.currentTimeMillis() - t0;
                if (!WidgetLogic.shouldRetryFetch(isDeviceOnline(app), attempt, elapsed)) break;
            }
            if (data == null) {
                boolean onlineNow = isDeviceOnline(app);
                return recordFailure(app, sp, now,
                        WidgetLogic.classifyRefresh(false, onlineNow));
            }
            String loadJson = HttpFetcher.getOrNull(HttpFetcher.LOAD_API,
                    API_CONNECT_TIMEOUT_MS, API_READ_TIMEOUT_MS, "application/json");
            List<WidgetData.CustomEvent> customs = WidgetData.parseCustomEvents(loadJson);
            String today = ResceneData.dateKeyKst(now);
            List<WidgetData.Item> items = WidgetData.buildUpcoming(data, customs, today, SNAPSHOT_MAX_ITEMS);
            String snapshot = WidgetData.encodeSnapshot(items);
            sp.edit()
                    .putString(AppPrefs.KEY_WIDGET_SNAPSHOT, snapshot)
                    .putLong(AppPrefs.KEY_WIDGET_UPDATED_AT, now)
                    .putLong(AppPrefs.KEY_WIDGET_LAST_ATTEMPT, now)
                    .putLong(AppPrefs.KEY_WIDGET_LAST_OK, now)
                    .putBoolean(AppPrefs.KEY_WIDGET_OFFLINE, false)
                    .putInt(AppPrefs.KEY_WIDGET_LAST_RESULT, WidgetLogic.RESULT_OK)
                    .apply();
            renderAll(app);
            return WidgetLogic.RESULT_OK;
        } catch (Throwable t) {
            return recordFailure(app, sp, now, WidgetLogic.classifyRefresh(false, isDeviceOnline(app)));
        }
    }

    private static int recordFailure(Context app, SharedPreferences sp, long now, int outcome) {
        try {
            sp.edit()
                    .putLong(AppPrefs.KEY_WIDGET_LAST_ATTEMPT, now)
                    .putBoolean(AppPrefs.KEY_WIDGET_OFFLINE, WidgetLogic.shouldPersistOffline(outcome))
                    .putInt(AppPrefs.KEY_WIDGET_LAST_RESULT, outcome)
                    .apply();
        } catch (Exception ignored) {}
        renderAll(app);
        return outcome;
    }

    /**
     * Called from MainActivity.onResume: clears a stale offline flag while the device is online,
     * paints the widget with the current connectivity, and refreshes in the background when the
     * cache is stale (or when a leftover offline flag needs verifying).
     */
    public static void refreshIfStaleAsync(Context ctx) {
        final Context app = ctx.getApplicationContext();
        try {
            long now = System.currentTimeMillis();
            SharedPreferences sp = AppPrefs.get(app);
            boolean deviceOnline = isDeviceOnline(app);
            boolean wasOffline = sp.getBoolean(AppPrefs.KEY_WIDGET_OFFLINE, false);
            if (deviceOnline && wasOffline) {
                // v1.2.3: the app is demonstrably online → the old "오프라인" flag is stale.
                sp.edit()
                        .putBoolean(AppPrefs.KEY_WIDGET_OFFLINE, false)
                        .apply();
            }
            renderAll(app);
            long last = sp.getLong(AppPrefs.KEY_WIDGET_LAST_ATTEMPT, 0L);
            if (!WidgetLogic.shouldRefreshOnResume(deviceOnline, wasOffline, last, now,
                    APP_RESUME_MIN_INTERVAL_MS)) {
                return;
            }
            startRefreshThread(app, "rescene-widget-app");
        } catch (Throwable ignored) {}
    }

    /**
     * v1.2.3: called when the app has just rendered a live page from the site (proof that the
     * device is online). Clears any stale offline flag at once and refreshes the snapshot when
     * it is older than {@link #STALE_SNAPSHOT_MS}.
     */
    public static void onLivePageLoaded(Context ctx) {
        final Context app = ctx.getApplicationContext();
        try {
            SharedPreferences sp = AppPrefs.get(app);
            boolean wasOffline = sp.getBoolean(AppPrefs.KEY_WIDGET_OFFLINE, false);
            if (wasOffline) {
                sp.edit().putBoolean(AppPrefs.KEY_WIDGET_OFFLINE, false).apply();
                renderAll(app);
            }
            long updatedAt = sp.getLong(AppPrefs.KEY_WIDGET_UPDATED_AT, 0L);
            long now = System.currentTimeMillis();
            if (updatedAt <= 0L || now - updatedAt >= STALE_SNAPSHOT_MS) {
                long last = sp.getLong(AppPrefs.KEY_WIDGET_LAST_ATTEMPT, 0L);
                if (WidgetLogic.shouldRefreshOnResume(true, wasOffline, last, now,
                        APP_RESUME_MIN_INTERVAL_MS)) {
                    startRefreshThread(app, "rescene-widget-page");
                }
            }
        } catch (Throwable ignored) {}
    }

    private static void startRefreshThread(final Context app, String name) {
        Thread t = new Thread(new Runnable() {
            @Override
            public void run() {
                try { refreshSync(app); } catch (Throwable ignored) {}
            }
        }, name);
        t.setDaemon(true);
        t.start();
    }

    // ------------------------------------------------------------------ rendering

    public static void renderAll(Context ctx) {
        try {
            AppWidgetManager mgr = AppWidgetManager.getInstance(ctx);
            if (mgr == null) return;
            int[] ids = mgr.getAppWidgetIds(new ComponentName(ctx, ScheduleWidgetProvider.class));
            if (ids == null || ids.length == 0) return;
            RemoteViews rv = buildRemoteViews(ctx);
            for (int id : ids) mgr.updateAppWidget(id, rv);
        } catch (Throwable ignored) {}
    }

    public static RemoteViews buildRemoteViews(Context ctx) {
        Context app = ctx.getApplicationContext();
        SharedPreferences sp = AppPrefs.get(app);
        String snapshot = sp.getString(AppPrefs.KEY_WIDGET_SNAPSHOT, "");
        long updatedAt = sp.getLong(AppPrefs.KEY_WIDGET_UPDATED_AT, 0L);
        // v1.2.3: the tag reflects the device's connectivity right now, never a stored
        // "last fetch failed" flag (the source of the false "오프라인" in v1.2.0~v1.2.2).
        boolean offline = WidgetLogic.shouldShowOfflineTag(isDeviceOnline(app));
        List<WidgetData.Item> items = WidgetData.decodeSnapshot(snapshot);
        WidgetData.Model model = WidgetData.buildModel(items, updatedAt, System.currentTimeMillis());

        RemoteViews rv = new RemoteViews(app.getPackageName(), R.layout.widget_schedule);

        String header = model.dateLabel;
        if (model.updatedLabel != null && !model.updatedLabel.isEmpty()) {
            header = header.isEmpty() ? model.updatedLabel : (header + " · " + model.updatedLabel);
        }
        rv.setTextViewText(R.id.widget_date, header);
        rv.setViewVisibility(R.id.widget_offline_tag, offline ? View.VISIBLE : View.GONE);

        rv.setTextViewText(R.id.widget_today_text, model.todayText);

        int[] rowIds = {R.id.widget_row_1, R.id.widget_row_2, R.id.widget_row_3};
        int[] ddayIds = {R.id.widget_row_1_dday, R.id.widget_row_2_dday, R.id.widget_row_3_dday};
        int[] dateIds = {R.id.widget_row_1_date, R.id.widget_row_2_date, R.id.widget_row_3_date};
        int[] textIds = {R.id.widget_row_1_text, R.id.widget_row_2_text, R.id.widget_row_3_text};

        for (int i = 0; i < rowIds.length; i++) {
            if (i < model.rows.size()) {
                WidgetData.Row r = model.rows.get(i);
                rv.setViewVisibility(rowIds[i], View.VISIBLE);
                rv.setTextViewText(ddayIds[i], r.dday);
                rv.setTextViewText(dateIds[i], r.date);
                rv.setTextViewText(textIds[i], r.title);
            } else if (i == 0) {
                rv.setViewVisibility(rowIds[i], View.VISIBLE);
                rv.setTextViewText(ddayIds[i], "");
                rv.setTextViewText(dateIds[i], "");
                rv.setTextViewText(textIds[i], "다가오는 일정이 없어요");
            } else {
                rv.setViewVisibility(rowIds[i], View.GONE);
            }
        }

        int flags = PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE;

        Intent refresh = new Intent(app, ScheduleWidgetProvider.class);
        refresh.setAction(ScheduleWidgetProvider.ACTION_REFRESH);
        PendingIntent refreshPi = PendingIntent.getBroadcast(app, REQ_WIDGET_REFRESH, refresh, flags);
        rv.setOnClickPendingIntent(R.id.widget_refresh, refreshPi);

        Intent open = new Intent(app, MainActivity.class);
        open.setAction(MainActivity.ACTION_OPEN_CALENDAR);
        open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP
                | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent openPi = PendingIntent.getActivity(app, REQ_WIDGET_OPEN, open, flags);
        rv.setOnClickPendingIntent(R.id.widget_root, openPi);

        return rv;
    }

    // ------------------------------------------------------------------ offline snapshot (app)

    /**
     * Snapshot model for the app's offline fallback screen: the last widget snapshot if we have
     * one, otherwise the tiny default snapshot shipped in assets (first install while offline).
     */
    public static WidgetData.Model loadOfflineModel(Context ctx) {
        Context app = ctx.getApplicationContext();
        SharedPreferences sp = AppPrefs.get(app);
        String snapshot = sp.getString(AppPrefs.KEY_WIDGET_SNAPSHOT, "");
        long updatedAt = sp.getLong(AppPrefs.KEY_WIDGET_UPDATED_AT, 0L);
        List<WidgetData.Item> items = WidgetData.decodeSnapshot(snapshot);
        if (items.isEmpty()) {
            items = WidgetData.decodeSnapshot(readAsset(app, "offline_schedule.txt"));
            updatedAt = 0L;
        }
        return WidgetData.buildModel(items, updatedAt, System.currentTimeMillis());
    }

    private static String readAsset(Context app, String name) {
        InputStream in = null;
        try {
            in = app.getAssets().open(name);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        } catch (Throwable t) {
            return "";
        } finally {
            if (in != null) try { in.close(); } catch (Exception ignored) {}
        }
    }
}
