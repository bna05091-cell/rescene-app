package com.yejun.rescene;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;

import java.util.Calendar;
import java.util.TimeZone;

/** Keeps the morning schedule alarm and the 6-hour update job in sync with the user's toggles. */
public final class ScheduleAlarmScheduler {

    private static final int REQ_DAILY = 8301;

    private ScheduleAlarmScheduler() {}

    /** Call on app start and after boot: (re)registers alarm/job according to preferences. */
    public static void sync(Context ctx) {
        SharedPreferences sp = AppPrefs.get(ctx);
        if (sp.getBoolean(AppPrefs.KEY_SCHEDULE_ENABLED, true)) scheduleDaily(ctx);
        else cancelDaily(ctx);

        if (sp.getBoolean(AppPrefs.KEY_UPDATES_ENABLED, true)) {
            UpdatesJobService.schedulePeriodic(ctx);
            UpdatesJobService.scheduleInitIfNeeded(ctx);
        } else {
            UpdatesJobService.cancelAll(ctx);
        }
    }

    /** Daily inexact repeating alarm around 08:30 KST (no exact-alarm permission needed). */
    public static void scheduleDaily(Context ctx) {
        try {
            AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
            if (am == null) return;
            PendingIntent pi = dailyPendingIntent(ctx);
            if (pi == null) return;
            long first = nextDailyTriggerMs();
            if (Build.VERSION.SDK_INT >= 23) {
                am.setInexactRepeating(AlarmManager.RTC_WAKEUP, first, AlarmManager.INTERVAL_DAY, pi);
            } else {
                am.setRepeating(AlarmManager.RTC_WAKEUP, first, AlarmManager.INTERVAL_DAY, pi);
            }
        } catch (Exception ignored) {}
    }

    public static void cancelDaily(Context ctx) {
        try {
            AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
            PendingIntent pi = dailyPendingIntent(ctx);
            if (am != null && pi != null) am.cancel(pi);
        } catch (Exception ignored) {}
    }

    private static PendingIntent dailyPendingIntent(Context ctx) {
        try {
            Intent i = new Intent(ctx, TodayScheduleReceiver.class);
            int flags = PendingIntent.FLAG_UPDATE_CURRENT;
            if (Build.VERSION.SDK_INT >= 23) flags |= PendingIntent.FLAG_IMMUTABLE;
            return PendingIntent.getBroadcast(ctx, REQ_DAILY, i, flags);
        } catch (Exception e) {
            return null;
        }
    }

    /** Next 08:30 in Asia/Seoul (today if still ahead, otherwise tomorrow). */
    public static long nextDailyTriggerMs() {
        Calendar cal = Calendar.getInstance(TimeZone.getTimeZone("Asia/Seoul"));
        cal.set(Calendar.HOUR_OF_DAY, 8);
        cal.set(Calendar.MINUTE, 30);
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 0);
        if (cal.getTimeInMillis() <= System.currentTimeMillis()) {
            cal.add(Calendar.DAY_OF_YEAR, 1);
        }
        return cal.getTimeInMillis();
    }

    /** "12월 29일 (화) 오전 8:30" for the settings dialog. */
    public static String nextDailyTriggerText() {
        Calendar cal = Calendar.getInstance(TimeZone.getTimeZone("Asia/Seoul"));
        cal.setTimeInMillis(nextDailyTriggerMs());
        String[] dow = {"일", "월", "화", "수", "목", "금", "토"};
        int dayOfWeek = cal.get(Calendar.DAY_OF_WEEK) - 1;
        return (cal.get(Calendar.MONTH) + 1) + "월 " + cal.get(Calendar.DAY_OF_MONTH) + "일 ("
                + dow[(dayOfWeek + 7) % 7] + ") 오전 8:30";
    }
}
