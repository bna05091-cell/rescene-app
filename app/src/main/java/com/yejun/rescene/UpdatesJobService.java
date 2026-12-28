package com.yejun.rescene;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.content.SharedPreferences;

import java.util.Collections;
import java.util.List;

/**
 * Periodic (~6h, network available) background check for new events / new notices.
 * The first run stores the current state as a baseline and never notifies for existing data.
 */
public class UpdatesJobService extends JobService {

    static final int JOB_ID_PERIODIC = 7101;
    static final int JOB_ID_INIT = 7102;
    static final long PERIOD_MS = 6L * 60L * 60L * 1000L;

    @Override
    public boolean onStartJob(final JobParameters params) {
        final Context app = getApplicationContext();
        Thread t = new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    runCheck(app);
                } catch (Throwable ignored) {
                } finally {
                    try { jobFinished(params, false); } catch (Exception ignored) {}
                }
            }
        }, "rescene-updates-job");
        t.start();
        return true;
    }

    @Override
    public boolean onStopJob(JobParameters params) {
        return false;
    }

    public static void schedulePeriodic(Context ctx) {
        try {
            JobScheduler js = (JobScheduler) ctx.getSystemService(Context.JOB_SCHEDULER_SERVICE);
            if (js == null) return;
            for (JobInfo ji : js.getAllPendingJobs()) {
                if (ji.getId() == JOB_ID_PERIODIC) return; // already registered
            }
            JobInfo info = new JobInfo.Builder(JOB_ID_PERIODIC, new ComponentName(ctx, UpdatesJobService.class))
                    .setPeriodic(PERIOD_MS)
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                    .setPersisted(true)
                    .build();
            js.schedule(info);
        } catch (Exception ignored) {}
    }

    /** One-shot silent baseline capture right after the first launch (so later alerts only show new items). */
    public static void scheduleInitIfNeeded(Context ctx) {
        try {
            SharedPreferences sp = AppPrefs.get(ctx);
            if (sp.getString(AppPrefs.KEY_SNAP_EVENTS, null) != null) return;
            JobScheduler js = (JobScheduler) ctx.getSystemService(Context.JOB_SCHEDULER_SERVICE);
            if (js == null) return;
            for (JobInfo ji : js.getAllPendingJobs()) {
                if (ji.getId() == JOB_ID_INIT) return;
            }
            JobInfo info = new JobInfo.Builder(JOB_ID_INIT, new ComponentName(ctx, UpdatesJobService.class))
                    .setMinimumLatency(2000)
                    .setOverrideDeadline(15000)
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                    .build();
            js.schedule(info);
        } catch (Exception ignored) {}
    }

    public static void cancelAll(Context ctx) {
        try {
            JobScheduler js = (JobScheduler) ctx.getSystemService(Context.JOB_SCHEDULER_SERVICE);
            if (js == null) return;
            js.cancel(JOB_ID_PERIODIC);
            js.cancel(JOB_ID_INIT);
        } catch (Exception ignored) {}
    }

    static void runCheck(Context ctx) {
        SharedPreferences sp = AppPrefs.get(ctx);
        if (!sp.getBoolean(AppPrefs.KEY_UPDATES_ENABLED, true)) return;

        // 1) Official schedule (FIXED_EVENTS / RECURRING_EVENTS) from the homepage HTML
        String html = HttpFetcher.getOrNull(HttpFetcher.SITE_URL, 10000, 10000, "text/html");
        if (html == null || !html.contains("FIXED_EVENTS")) return; // offline / maintenance page
        ResceneData.EventsData cur = ResceneData.parseEvents(html);
        if (cur == null) return;
        String oldEvents = sp.getString(AppPrefs.KEY_SNAP_EVENTS, null);
        String newEventsSnap = ResceneData.encodeEventSnapshot(cur);
        List<String> newEvents = oldEvents == null
                ? Collections.<String>emptyList()
                : ResceneData.diffEvents(oldEvents, cur);

        // 2) Public notices from /api/load (only when the endpoint responds 200 JSON)
        String loadJson = HttpFetcher.getOrNull(HttpFetcher.LOAD_API, 10000, 10000, "application/json");
        List<ResceneData.Notice> allNotices = loadJson == null ? null : ResceneData.parseNotices(loadJson);
        String oldNotices = sp.getString(AppPrefs.KEY_SNAP_NOTICES, null);
        List<ResceneData.Notice> newNotices = (allNotices == null || oldNotices == null)
                ? Collections.<ResceneData.Notice>emptyList()
                : ResceneData.diffNotices(oldNotices, allNotices);

        // 3) Save snapshots (first run = baseline only, no notification)
        SharedPreferences.Editor ed = sp.edit();
        ed.putString(AppPrefs.KEY_SNAP_EVENTS, newEventsSnap);
        if (allNotices != null) ed.putString(AppPrefs.KEY_SNAP_NOTICES, ResceneData.encodeNoticeIds(allNotices));
        ed.putLong(AppPrefs.KEY_LAST_UPDATE_CHECK, System.currentTimeMillis());
        ed.apply();

        if (newEvents.isEmpty() && newNotices.isEmpty()) return;
        if (!NotificationHelper.areNotificationsEnabled(ctx)) return;

        boolean hasEv = !newEvents.isEmpty();
        boolean hasNo = !newNotices.isEmpty();
        String title;
        String content;
        String big;

        if (hasEv && hasNo) {
            title = "📢 리센느 새 소식이 올라왔어요";
            content = "새 일정 " + newEvents.size() + "건 · 새 공지 " + newNotices.size() + "건";
            StringBuilder sb = new StringBuilder(ResceneData.formatDiffEventsBigText(newEvents));
            int limit = Math.min(2, newNotices.size());
            for (int i = 0; i < limit; i++) {
                if (sb.length() > 0) sb.append('\n');
                sb.append("• 📢 ").append(ResceneData.truncate(newNotices.get(i).text, 90));
            }
            if (newNotices.size() > limit) {
                if (sb.length() > 0) sb.append('\n');
                sb.append("• 📢 외 ").append(newNotices.size() - limit).append("건");
            }
            big = sb.toString();
        } else if (hasEv) {
            title = "📅 새 일정이 등록됐어요";
            content = ResceneData.formatDiffEventsContent(newEvents);
            big = ResceneData.formatDiffEventsBigText(newEvents);
        } else {
            title = "📢 새 공지가 올라왔어요";
            content = ResceneData.truncate(newNotices.get(0).text, 70);
            StringBuilder sb = new StringBuilder();
            int limit = Math.min(3, newNotices.size());
            for (int i = 0; i < limit; i++) {
                if (sb.length() > 0) sb.append('\n');
                sb.append("• ").append(ResceneData.truncate(newNotices.get(i).text, 90));
            }
            if (newNotices.size() > limit) {
                if (sb.length() > 0) sb.append('\n');
                sb.append("• 외 ").append(newNotices.size() - limit).append("건");
            }
            big = sb.toString();
        }
        NotificationHelper.postUpdates(ctx, title, content, big);
    }
}
