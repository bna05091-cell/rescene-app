package com.yejun.rescene;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;

/** Central SharedPreferences keys for the RESCENE app. */
public final class AppPrefs {

    public static final String NAME = "rescene_prefs";

    public static final String KEY_SCHEDULE_ENABLED = "notif_schedule_enabled";
    public static final String KEY_UPDATES_ENABLED = "notif_updates_enabled";
    public static final String KEY_NOTIF_ASKED = "notif_asked";
    public static final String KEY_LAST_SCHEDULE_DATE = "last_schedule_date";
    public static final String KEY_SNAP_EVENTS = "snap_events";
    public static final String KEY_SNAP_NOTICES = "snap_notices";
    public static final String KEY_LAST_UPDATE_CHECK = "last_update_check";
    public static final String KEY_SKIPPED_VERSION = "skipped_update_version";
    public static final String KEY_DARK = "last_theme_dark";
    public static final String KEY_BELL_Y = "bell_y";
    /** v1.0.1: keep site audio (bgm.mp3 / track previews) playing in the background (default ON). */
    public static final String KEY_BG_PLAYBACK = "bg_playback_enabled";

    /** v1.1.0: background update check attempt/status ("ok" / "offline" / "error"). */
    public static final String KEY_LAST_UPDATE_ATTEMPT = "last_update_attempt";
    public static final String KEY_LAST_UPDATE_STATUS = "last_update_status";

    /** v1.1.0: in-app APK download (DownloadManager) + pending install hand-off. */
    public static final String KEY_PENDING_DOWNLOAD_ID = "pending_update_download_id";
    public static final String KEY_PENDING_DOWNLOAD_PATH = "pending_update_download_path";
    public static final String KEY_PENDING_APK_INSTALL = "pending_apk_install_path";

    /** v1.2.0: home-screen schedule widget snapshot + refresh bookkeeping. */
    public static final String KEY_WIDGET_SNAPSHOT = "widget_snapshot";
    public static final String KEY_WIDGET_UPDATED_AT = "widget_updated_at";
    public static final String KEY_WIDGET_LAST_ATTEMPT = "widget_last_attempt";
    public static final String KEY_WIDGET_OFFLINE = "widget_offline";
    /** v1.2.3: last refresh outcome (WidgetLogic.RESULT_*) and last successful refresh time. */
    public static final String KEY_WIDGET_LAST_RESULT = "widget_last_result";
    public static final String KEY_WIDGET_LAST_OK = "widget_last_ok";

    /** v1.2.1: saved offline HTML snapshot — URL of the saved page and when it was fetched. */
    public static final String KEY_OFFLINE_PAGE_URL = "offline_page_url";
    public static final String KEY_OFFLINE_PAGE_SAVED_AT = "offline_page_saved_at";

    private AppPrefs() {}

    public static SharedPreferences get(Context ctx) {
        return ctx.getApplicationContext().getSharedPreferences(NAME, Context.MODE_PRIVATE);
    }

    /** Device is in system dark mode. */
    public static boolean isSystemNight(Context ctx) {
        try {
            int mode = ctx.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
            return mode == Configuration.UI_MODE_NIGHT_YES;
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * Dialog theme follows the site theme the page last reported AND the device dark mode
     * (v1.1.0 dark-mode dialogs): either one being dark shows the dark dialog style.
     */
    public static boolean isDarkUi(Context ctx) {
        boolean siteDark = false;
        try {
            siteDark = get(ctx).getBoolean(KEY_DARK, false);
        } catch (Exception ignored) {}
        return siteDark || isSystemNight(ctx);
    }

    public static int dialogThemeRes(Context ctx) {
        return isDarkUi(ctx) ? R.style.DialogThemeDark : R.style.DialogTheme;
    }
}
