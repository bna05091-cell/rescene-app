package com.yejun.rescene;

import java.util.Locale;

/**
 * v1.2.1 — pure-Java rules for the offline HTML snapshot.
 *
 * <p>The live site answers {@code https://ji1313.pythonanywhere.com/} with
 * {@code Cache-Control: no-store, no-cache, must-revalidate, max-age=0}, so WebView's own HTTP
 * cache never keeps the homepage: {@code LOAD_CACHE_ELSE_NETWORK} always fell through to the
 * network and ended on {@code net::ERR_INTERNET_DISCONNECTED}. v1.2.1 therefore stores the last
 * successfully loaded HTML inside the app ({@code filesDir/offline_page.html}).</p>
 *
 * <p>v1.2.2 — the snapshot is injected with {@code WebView.loadDataWithBaseURL(savedUrl, html, …)}
 * (zero network requests) instead of {@code shouldInterceptRequest}, and Chromium's own error
 * page is detected by URL scheme, title and body text so it can never be shown.</p>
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

    /**
     * v1.2.2: Chromium's internal error page URL ({@code chrome-error://chromewebdata/}). It must
     * never be treated as a successfully loaded page.
     */
    public static boolean isChromiumErrorUrl(String url) {
        if (url == null) return false;
        String u = url.trim().toLowerCase(Locale.US);
        return u.startsWith("chrome-error://") || u.startsWith("chrome://chromewebdata");
    }

    /**
     * v1.2.2: title Chromium gives its own error page ("웹페이지를 사용할 수 없음", "Webpage not
     * available", …). The live site's title is "RESCENE · PULSE — 리센느 팬 아카이브".
     */
    public static boolean isChromiumErrorTitle(String title) {
        if (title == null) return false;
        String t = title.trim().toLowerCase(Locale.US);
        if (t.isEmpty()) return false;
        return t.contains("웹페이지를 사용할 수 없음")
                || t.contains("웹 페이지를 사용할 수 없음")
                || t.contains("webpage not available")
                || t.contains("this site can’t be reached")
                || t.contains("this site can't be reached")
                || t.contains("사이트에 연결할 수 없음")
                || t.contains("err_internet_disconnected");
    }

    /**
     * v1.2.2: body text of Chromium's error page (it is short and carries an {@code ERR_…} code,
     * e.g. {@code net::ERR_INTERNET_DISCONNECTED}). A real site page is much longer than 4,000
     * characters, so a long page that merely mentions ERR_ is not flagged.
     */
    public static boolean looksLikeChromiumErrorBody(String bodyText) {
        if (bodyText == null) return false;
        String b = bodyText.trim();
        if (b.isEmpty() || b.length() > 4000) return false;
        String lower = b.toLowerCase(Locale.US);
        return b.contains("ERR_") || b.contains("웹페이지를 사용할 수 없음")
                || lower.contains("webpage not available");
    }
}
