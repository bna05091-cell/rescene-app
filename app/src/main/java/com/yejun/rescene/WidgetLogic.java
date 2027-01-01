package com.yejun.rescene;

/**
 * v1.2.3 — pure-Java rules for the home-screen schedule widget's online/offline state.
 *
 * <p>v1.2.0~v1.2.2 showed the header tag "오프라인" whenever the widget's own HTTP refresh
 * failed — even while the phone was online (timeout on a slow/throttled line, radio waking up
 * from Doze, background data restricted, Wi-Fi↔mobile handover, server 5xx, HTML parse change).
 * From v1.2.3 the tag is a statement about the device's connectivity only: a failed request on an
 * online device is treated as a transient refresh failure (no "오프라인" tag, retried sooner),
 * and a stale offline flag from an earlier failure is cleared as soon as the app sees the device
 * online.</p>
 *
 * <p>No Android imports, so it runs in plain-JVM unit tests.</p>
 */
public final class WidgetLogic {

    /** Refresh reached the site and the new snapshot was saved. */
    public static final int RESULT_OK = 0;
    /** Refresh failed AND the device itself had no usable network at that moment. */
    public static final int RESULT_OFFLINE = 1;
    /** Refresh failed while the device was online (timeout, server error, data saver, …). */
    public static final int RESULT_FAILED_ONLINE = 2;

    /** A fast failure (DNS / reset / radio not ready yet) is worth one immediate retry. */
    public static final long FAST_RETRY_MAX_ELAPSED_MS = 5000L;

    private WidgetLogic() {}

    /**
     * v1.2.3: "오프라인" is a claim about the device's network, not about one HTTP request.
     * A failed fetch only counts as offline when ConnectivityManager also reports no network.
     */
    public static int classifyRefresh(boolean fetchSucceeded, boolean deviceOnline) {
        if (fetchSucceeded) return RESULT_OK;
        return deviceOnline ? RESULT_FAILED_ONLINE : RESULT_OFFLINE;
    }

    /**
     * The header "오프라인" tag may only appear while the device really has no network right now.
     * It is never derived from a stored "last fetch failed" flag.
     */
    public static boolean shouldShowOfflineTag(boolean deviceOnlineNow) {
        return !deviceOnlineNow;
    }

    /** Only a genuine offline failure persists the offline flag; a transient online failure clears it. */
    public static boolean shouldPersistOffline(int outcome) {
        return outcome == RESULT_OFFLINE;
    }

    /** A failure while online is transient: retry sooner rather than waiting the full 30 minutes. */
    public static boolean isTransientFailure(int outcome) {
        return outcome == RESULT_FAILED_ONLINE;
    }

    /** Whether a failed fetch attempt should be retried right away (one retry, only if fast). */
    public static boolean shouldRetryFetch(boolean deviceOnline, int attempt, long elapsedMs) {
        return attempt == 0 && deviceOnline && elapsedMs >= 0L && elapsedMs < FAST_RETRY_MAX_ELAPSED_MS;
    }

    /** Toast shown after the user taps ↻ on the widget. */
    public static String refreshToast(int outcome) {
        switch (outcome) {
            case RESULT_OK:
                return "일정을 새로고침했어요";
            case RESULT_OFFLINE:
                return "오프라인 상태예요 · 저장된 일정을 표시해요";
            default:
                return "서버에 연결하지 못했어요 · 저장된 일정을 표시해요";
        }
    }

    /**
     * Whether the app coming to the foreground should refresh the widget:
     * offline → never; a leftover offline flag → verify now; otherwise respect the interval.
     */
    public static boolean shouldRefreshOnResume(boolean deviceOnline, boolean offlineFlag,
                                                long lastAttemptMs, long nowMs, long minIntervalMs) {
        if (!deviceOnline) return false;
        if (offlineFlag) return true;
        if (lastAttemptMs <= 0L || nowMs < lastAttemptMs) return true;
        return nowMs - lastAttemptMs >= minIntervalMs;
    }

    /** Network-regain trigger throttle — ignore callbacks right after another attempt. */
    public static boolean shouldRefreshOnNetworkAvailable(long lastAttemptMs, long nowMs, long minGapMs) {
        if (lastAttemptMs <= 0L || nowMs < lastAttemptMs) return true;
        return nowMs - lastAttemptMs >= minGapMs;
    }
}
