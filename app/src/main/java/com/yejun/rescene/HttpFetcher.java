package com.yejun.rescene;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.zip.GZIPInputStream;

/** Small HttpURLConnection helper (pure java.net, runs on background threads only). */
public final class HttpFetcher {

    public static final String SITE_URL = "https://ji1313.pythonanywhere.com/";
    public static final String LOAD_API = "https://ji1313.pythonanywhere.com/api/load";
    public static final String RELEASES_API = "https://api.github.com/repos/bna05091-cell/rescene-app/releases/latest";
    public static final String RELEASES_PAGE = "https://github.com/bna05091-cell/rescene-app/releases/latest";

    public static final String UA = "Mozilla/5.0 (Linux; Android) RESCENE-App/1.2.1";

    /** v1.1.0: generous 10s default (the site is ~540KB raw / ~120KB gzipped). */
    public static final int DEFAULT_TIMEOUT_MS = 10000;

    private static final int MAX_RESPONSE_BYTES = 8 * 1024 * 1024;

    private HttpFetcher() {}

    /** GET returning the UTF-8 body (only 2xx). Throws IOException otherwise. */
    public static String get(String url, int connectTimeoutMs, int readTimeoutMs, String accept) throws IOException {
        return new String(getBytes(url, connectTimeoutMs, readTimeoutMs, accept), StandardCharsets.UTF_8);
    }

    /** GET returning raw bytes (gzip is transparently decoded when the server compresses). */
    public static byte[] getBytes(String url, int connectTimeoutMs, int readTimeoutMs, String accept) throws IOException {
        return getBytes(url, connectTimeoutMs, readTimeoutMs, accept, null);
    }

    /**
     * v1.2.1: same as {@link #getBytes(String, int, int, String)} with an optional Cookie header
     * (used to save the offline HTML snapshot with the WebView's own site cookie).
     */
    public static byte[] getBytes(String url, int connectTimeoutMs, int readTimeoutMs, String accept,
                                  String cookie) throws IOException {
        HttpURLConnection conn = null;
        InputStream in = null;
        try {
            conn = (HttpURLConnection) new URL(url).openConnection();
            conn.setConnectTimeout(connectTimeoutMs);
            conn.setReadTimeout(readTimeoutMs);
            conn.setInstanceFollowRedirects(true);
            conn.setRequestMethod("GET");
            conn.setRequestProperty("User-Agent", UA);
            conn.setRequestProperty("Accept", accept != null ? accept : "*/*");
            conn.setRequestProperty("Accept-Language", "ko-KR,ko;q=0.9,en;q=0.8");
            if (cookie != null && !cookie.isEmpty()) conn.setRequestProperty("Cookie", cookie);
            // v1.1.0: the homepage is 540KB raw but ~120KB gzipped — big saving on mobile data.
            conn.setRequestProperty("Accept-Encoding", "gzip");
            conn.setRequestProperty("Cache-Control", "no-cache");
            int code = conn.getResponseCode();
            if (code < 200 || code >= 300) throw new IOException("HTTP " + code);
            in = maybeGunzip(conn.getInputStream(), conn.getContentEncoding());
            return readAll(in, MAX_RESPONSE_BYTES);
        } finally {
            if (in != null) try { in.close(); } catch (IOException ignored) {}
            if (conn != null) conn.disconnect();
        }
    }

    /**
     * Wraps the response stream in {@link GZIPInputStream} when the server answered with
     * {@code Content-Encoding: gzip}. Pure-Java so the JVM tests can exercise it directly.
     */
    public static InputStream maybeGunzip(InputStream raw, String contentEncoding) throws IOException {
        if (raw == null) throw new IOException("empty stream");
        String enc = contentEncoding == null ? "" : contentEncoding.toLowerCase(Locale.US);
        if (enc.contains("gzip")) {
            try {
                return new GZIPInputStream(raw);
            } catch (IOException e) {
                try { raw.close(); } catch (IOException ignored) {}
                throw e;
            }
        }
        return raw;
    }

    /** Reads the stream up to {@code maxBytes} (<= 0 means unlimited). */
    public static byte[] readAll(InputStream in, int maxBytes) throws IOException {
        if (in == null) throw new IOException("empty stream");
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        int total = 0;
        while ((n = in.read(buf)) > 0) {
            total += n;
            if (maxBytes > 0 && total > maxBytes) throw new IOException("response too large");
            out.write(buf, 0, n);
        }
        return out.toByteArray();
    }

    /** GET that returns null instead of throwing (offline, timeout, 404/503, ...). */
    public static String getOrNull(String url, int connectTimeoutMs, int readTimeoutMs, String accept) {
        try {
            return get(url, connectTimeoutMs, readTimeoutMs, accept);
        } catch (Exception e) {
            return null;
        }
    }

    /** Byte GET that returns null instead of throwing (used for album art + update checks). */
    public static byte[] getBytesOrNull(String url, int connectTimeoutMs, int readTimeoutMs, String accept) {
        try {
            return getBytes(url, connectTimeoutMs, readTimeoutMs, accept);
        } catch (Exception e) {
            return null;
        }
    }
}
