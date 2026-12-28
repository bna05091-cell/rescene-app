package com.yejun.rescene;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;

/** Creates the notification channels and posts RESCENE notifications (pure framework). */
public final class NotificationHelper {

    public static final String CHANNEL_SCHEDULE = "rescene_schedule";
    public static final String CHANNEL_UPDATES = "rescene_updates";
    /** v1.0.1: silent media-style notification shown while site audio plays in the background. */
    public static final String CHANNEL_PLAYBACK = "rescene_playback";

    public static final int ID_SCHEDULE = 1001;
    public static final int ID_TEST = 1009;
    public static final int ID_UPDATES = 2001;
    public static final int ID_PLAYBACK = 3001;

    private static final int ACCENT_COLOR = 0xFF3D6CB9;

    private NotificationHelper() {}

    public static boolean hasPermission(Context ctx) {
        if (Build.VERSION.SDK_INT >= 33) {
            return ctx.checkSelfPermission("android.permission.POST_NOTIFICATIONS")
                    == PackageManager.PERMISSION_GRANTED;
        }
        return true;
    }

    /** Permission granted AND the user has not turned the app's notifications off in system settings. */
    public static boolean areNotificationsEnabled(Context ctx) {
        if (!hasPermission(ctx)) return false;
        try {
            NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
            return nm != null && nm.areNotificationsEnabled();
        } catch (Exception e) {
            return true;
        }
    }

    public static void ensureChannels(Context ctx) {
        if (Build.VERSION.SDK_INT < 26) return;
        try {
            NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) return;
            NotificationChannel schedule = new NotificationChannel(
                    CHANNEL_SCHEDULE, "오늘의 일정 알림", NotificationManager.IMPORTANCE_DEFAULT);
            schedule.setDescription("매일 오전 8:30에 오늘의 리센느 일정을 알려드려요.");
            schedule.setShowBadge(true);

            NotificationChannel updates = new NotificationChannel(
                    CHANNEL_UPDATES, "새 공지 · 새 일정 소식", NotificationManager.IMPORTANCE_DEFAULT);
            updates.setDescription("리센느 아카이브에 새 일정이나 새 공지가 올라오면 알려드려요.");
            updates.setShowBadge(true);

            NotificationChannel playback = new NotificationChannel(
                    CHANNEL_PLAYBACK, "백그라운드 재생", NotificationManager.IMPORTANCE_LOW);
            playback.setDescription("노래를 재생하는 동안 상단바에 재생·일시정지 컨트롤을 조용히 표시해요.");
            playback.setShowBadge(false);
            playback.setSound(null, null);
            playback.enableVibration(false);
            playback.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);

            nm.createNotificationChannel(schedule);
            nm.createNotificationChannel(updates);
            nm.createNotificationChannel(playback);
        } catch (Exception ignored) {}
    }

    public static boolean post(Context ctx, int id, String channelId, String title, String content, String bigText) {
        try {
            if (!areNotificationsEnabled(ctx)) return false;
            ensureChannels(ctx);
            NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) return false;

            Intent open = new Intent(ctx, MainActivity.class);
            open.setAction(MainActivity.ACTION_OPEN_HOME);
            open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP
                    | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            int pFlags = PendingIntent.FLAG_UPDATE_CURRENT;
            if (Build.VERSION.SDK_INT >= 23) pFlags |= PendingIntent.FLAG_IMMUTABLE;
            PendingIntent pi = PendingIntent.getActivity(ctx, id, open, pFlags);

            Notification.Builder b;
            if (Build.VERSION.SDK_INT >= 26) b = new Notification.Builder(ctx, channelId);
            else b = new Notification.Builder(ctx);

            String big = (bigText != null && !bigText.isEmpty()) ? bigText : content;
            b.setSmallIcon(R.drawable.ic_stat_rescene)
                    .setColor(ACCENT_COLOR)
                    .setContentTitle(title)
                    .setContentText(content)
                    .setStyle(new Notification.BigTextStyle().bigText(big))
                    .setAutoCancel(true)
                    .setContentIntent(pi)
                    .setWhen(System.currentTimeMillis())
                    .setShowWhen(true);
            if (Build.VERSION.SDK_INT < 26) b.setPriority(Notification.PRIORITY_DEFAULT);
            nm.notify(id, b.build());
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    public static boolean postSchedule(Context ctx, String title, String content, String bigText) {
        return post(ctx, ID_SCHEDULE, CHANNEL_SCHEDULE, title, content, bigText);
    }

    public static boolean postTest(Context ctx, String title, String content, String bigText) {
        return post(ctx, ID_TEST, CHANNEL_SCHEDULE, title, content, bigText);
    }

    public static boolean postUpdates(Context ctx, String title, String content, String bigText) {
        return post(ctx, ID_UPDATES, CHANNEL_UPDATES, title, content, bigText);
    }
}
