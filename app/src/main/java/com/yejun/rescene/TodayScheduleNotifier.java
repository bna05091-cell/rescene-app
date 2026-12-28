package com.yejun.rescene;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.List;

/** Fetches the homepage and posts the "오늘의 리센느 일정" notification. */
public final class TodayScheduleNotifier {

    private TodayScheduleNotifier() {}

    /**
     * @param test when true, always posts a notification (even if today has no events) for the
     *             "테스트 알림" button, and never touches the once-per-day marker.
     * @return true if a notification was posted.
     */
    public static boolean run(Context ctx, boolean test) {
        try {
            Context app = ctx.getApplicationContext();
            SharedPreferences sp = AppPrefs.get(app);
            if (!test) {
                if (!sp.getBoolean(AppPrefs.KEY_SCHEDULE_ENABLED, true)) return false;
                if (!NotificationHelper.areNotificationsEnabled(app)) return false;
                String today = ResceneData.todayKstKey();
                if (today.equals(sp.getString(AppPrefs.KEY_LAST_SCHEDULE_DATE, ""))) return false;

                String html = HttpFetcher.getOrNull(HttpFetcher.SITE_URL,
                        HttpFetcher.DEFAULT_TIMEOUT_MS, HttpFetcher.DEFAULT_TIMEOUT_MS, "text/html");
                if (html == null) return false;
                List<String> events = ResceneData.eventsOn(html, today);
                if (events.isEmpty()) return false;

                boolean ok = NotificationHelper.postSchedule(
                        app,
                        "📅 오늘의 리센느 일정",
                        ResceneData.formatScheduleContent(events),
                        ResceneData.formatScheduleBigText(events));
                if (ok) sp.edit().putString(AppPrefs.KEY_LAST_SCHEDULE_DATE, today).apply();
                return ok;
            }

            // ---- test notification ----
            if (!NotificationHelper.areNotificationsEnabled(app)) return false;
            String html = HttpFetcher.getOrNull(HttpFetcher.SITE_URL,
                    HttpFetcher.DEFAULT_TIMEOUT_MS, HttpFetcher.DEFAULT_TIMEOUT_MS, "text/html");
            List<String> events = html == null
                    ? new ArrayList<String>()
                    : ResceneData.eventsOn(html, ResceneData.todayKstKey());
            if (events.isEmpty()) {
                String why = html == null
                        ? "지금은 사이트에 연결하지 못했지만, 알림은 정상적으로 도착해요! 🔔"
                        : "오늘은 등록된 리센느 일정이 없지만, 알림은 정상적으로 도착해요! 🔔";
                return NotificationHelper.postTest(app, "🔔 알림 테스트", why, why);
            }
            return NotificationHelper.postTest(
                    app,
                    "📅 오늘의 리센느 일정",
                    ResceneData.formatScheduleContent(events),
                    ResceneData.formatScheduleBigText(events));
        } catch (Throwable t) {
            return false;
        }
    }
}
