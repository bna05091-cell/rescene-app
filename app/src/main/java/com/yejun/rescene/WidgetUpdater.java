package com.yejun.rescene;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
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
 */
public final class WidgetUpdater {

    /** Minimum gap between app-resume refreshes (rotation / quick resumes do not refetch). */
    static final long APP_RESUME_MIN_INTERVAL_MS = 3L * 60L * 1000L;

    /** How many items (today + upcoming) the snapshot keeps. */
    private static final int SNAPSHOT_MAX_ITEMS = 16;

    private static final int CONNECT_TIMEOUT_MS = 5000;
    private static final int READ_TIMEOUT_MS = 7000;

    private static final int REQ_WIDGET_REFRESH = 4201;
    private static final int REQ_WIDGET_OPEN = 4202;

    private WidgetUpdater() {}

    // ------------------------------------------------------------------ network refresh

    /**
     * Blocking refresh — call on a background thread. On success saves the snapshot and clears
     * the offline flag; on failure keeps the previous snapshot, sets the offline flag and still
     * re-renders the widget from cache. Returns true when the refresh reached the site.
     */
    public static boolean refreshSync(Context ctx) {
        Context app = ctx.getApplicationContext();
        SharedPreferences sp = AppPrefs.get(app);
        long now = System.currentTimeMillis();
        try {
            String html = HttpFetcher.getOrNull(HttpFetcher.SITE_URL,
                    CONNECT_TIMEOUT_MS, READ_TIMEOUT_MS, "text/html");
            ResceneData.EventsData data = html == null ? null : ResceneData.parseEvents(html);
            if (data == null) {
                sp.edit()
                        .putLong(AppPrefs.KEY_WIDGET_LAST_ATTEMPT, now)
                        .putBoolean(AppPrefs.KEY_WIDGET_OFFLINE, true)
                        .apply();
                renderAll(app);
                return false;
            }
            String loadJson = HttpFetcher.getOrNull(HttpFetcher.LOAD_API,
                    CONNECT_TIMEOUT_MS, READ_TIMEOUT_MS, "application/json");
            List<WidgetData.CustomEvent> customs = WidgetData.parseCustomEvents(loadJson);
            String today = ResceneData.dateKeyKst(now);
            List<WidgetData.Item> items = WidgetData.buildUpcoming(data, customs, today, SNAPSHOT_MAX_ITEMS);
            String snapshot = WidgetData.encodeSnapshot(items);
            sp.edit()
                    .putString(AppPrefs.KEY_WIDGET_SNAPSHOT, snapshot)
                    .putLong(AppPrefs.KEY_WIDGET_UPDATED_AT, now)
                    .putLong(AppPrefs.KEY_WIDGET_LAST_ATTEMPT, now)
                    .putBoolean(AppPrefs.KEY_WIDGET_OFFLINE, false)
                    .apply();
            renderAll(app);
            return true;
        } catch (Throwable t) {
            try {
                sp.edit()
                        .putLong(AppPrefs.KEY_WIDGET_LAST_ATTEMPT, now)
                        .putBoolean(AppPrefs.KEY_WIDGET_OFFLINE, true)
                        .apply();
            } catch (Exception ignored) {}
            renderAll(app);
            return false;
        }
    }

    /** Called from MainActivity.onResume: refresh in the background when the cache is stale. */
    public static void refreshIfStaleAsync(Context ctx) {
        final Context app = ctx.getApplicationContext();
        long now = System.currentTimeMillis();
        long last = AppPrefs.get(app).getLong(AppPrefs.KEY_WIDGET_LAST_ATTEMPT, 0L);
        if (now - last >= APP_RESUME_MIN_INTERVAL_MS) {
            Thread t = new Thread(new Runnable() {
                @Override
                public void run() {
                    try { refreshSync(app); } catch (Throwable ignored) {}
                }
            }, "rescene-widget-app");
            t.setDaemon(true);
            t.start();
        } else {
            try { renderAll(app); } catch (Throwable ignored) {}
        }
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
        boolean offline = sp.getBoolean(AppPrefs.KEY_WIDGET_OFFLINE, false);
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
