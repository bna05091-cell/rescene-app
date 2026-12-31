package com.yejun.rescene;

import java.util.Locale;

/**
 * v1.2.1 — pure-Java rules for the offline HTML snapshot.
 *
 * <p>The live site answers {@code https://ji1313.pythonanywhere.com/} with
 * {@code Cache-Control: no-store, no-cache, must-revalidate, max-age=0}, so WebView's own HTTP
 * cache never keeps the homepage: {@code LOAD_CACHE_ELSE_NETWORK} always fell through to the
 * network and ended on {@code net::ERR_INTERNET_DISCONNECTED}. v1.2.1 therefore stores the last
 * successfully loaded HTML inside the app ({@code filesDir/offline_page.html}) and serves that
 * snapshot to the WebView when a load fails.</p>
 */
public final class OfflineLogic {

    /** Re-download the snapshot after this long (only on a real online page load). */
    public static final long SNAPSHOT_MAX_AGE_MS = 10 * 60 * 1000L;

    /** Anything smaller than this cannot be the real homepage. */
    public static final int MIN_HTML_BYTES = 2000;

    /** Upper guard so a strange response can never fill the app's storage. */
    public static final int MAX_HTML_BYTES = 4 * 1024 * 1024;

    private static final String[] ASSET_EXTENSIONS = {
            ".js", ".css", ".png", ".jpg", ".jpeg", ".gif", ".webp", ".svg", ".ico", ".bmp",
            ".mp3", ".m4a", ".aac", ".ogg", ".wav", ".mp4", ".webm", ".zip", ".apk", ".pdf",
            ".json", ".xml", ".txt", ".csv", ".woff", ".woff2", ".ttf"
    };

    private OfflineLogic() {}

    /**
     * True for an https page on the site host (root, /arcade/ …) that is worth saving as the
     * offline HTML snapshot — excludes API endpoints and static asset files.
     */
    public static boolean isCacheablePageUrl(String url, String internalHost) {
        if (url == null || internalHost == null) return false;
        String u = url.trim();
        if (!u.startsWith("https://")) return false;
        String rest = u.substring("https://".length());
        int hash = rest.indexOf('#');
        if (hash >= 0) rest = rest.substring(0, hash);
        int q = rest.indexOf('?');
        if (q >= 0) rest = rest.substring(0, q);
        int slash = rest.indexOf('/');
        String host = (slash < 0 ? rest : rest.substring(0, slash)).toLowerCase(Locale.US);
        String h = internalHost.toLowerCase(Locale.US);
        if (!(host.equals(h) || host.equals("www." + h))) return false;
        String path = slash < 0 ? "/" : rest.substring(slash).toLowerCase(Locale.US);
        if (path.startsWith("/api/") || path.equals("/api")) return false;
        for (String ext : ASSET_EXTENSIONS) {
            if (path.endsWith(ext)) return false;
        }
        return true;
    }

    /** True when the fetched body looks like the real HTML document (not JSON or an error body). */
    public static boolean looksLikeHtmlDocument(String body) {
        if (body == null) return false;
        int len = body.length();
        if (len < MIN_HTML_BYTES || len > MAX_HTML_BYTES) return false;
        String head = body.substring(0, Math.min(len, 4096)).toLowerCase(Locale.US);
        return head.contains("<!doctype html") || head.contains("<html");
    }

    /** The snapshot should be (re)downloaded when missing, for another URL, or too old. */
    public static boolean shouldRefreshSnapshot(boolean snapshotExists, String savedUrl, long savedAt,
                                                String pageUrl, long now, long maxAgeMs) {
        if (!snapshotExists) return true;
        if (pageUrl == null || savedUrl == null || !savedUrl.equals(pageUrl)) return true;
        if (savedAt <= 0L || now < savedAt) return true;
        return now - savedAt >= maxAgeMs;
    }

    /** Whether a failed main-frame load should retry once with the saved HTML snapshot. */
    public static boolean canServeSnapshot(boolean snapshotExists, String savedUrl, boolean alreadyTried) {
        return snapshotExists && !alreadyTried && savedUrl != null && savedUrl.startsWith("https://");
    }

    /**
     * Banner rule (v1.2.1): visible whenever there is offline evidence or offline content is on
     * screen — independent of what ConnectivityManager claims (Wi-Fi without internet, or a
     * NetworkCallback that has not arrived yet, must not hide the banner).
     */
    public static boolean shouldShowOfflineBanner(boolean networkOnline, boolean offlineEvidence,
                                                  boolean snapshotVisible, boolean fallbackVisible,
                                                  boolean splashVisible, boolean fullscreen) {
        if (splashVisible || fullscreen) return false;
        return !networkOnline || offlineEvidence || snapshotVisible || fallbackVisible;
    }
}
