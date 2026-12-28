package com.yejun.rescene;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/** Small HttpURLConnection helper (pure java.net, runs on background threads only). */
public final class HttpFetcher {

    public static final String SITE_URL = "https://ji1313.pythonanywhere.com/";
    public static final String LOAD_API = "https://ji1313.pythonanywhere.com/api/load";
    public static final String RELEASES_API = "https://api.github.com/repos/bna05091-cell/rescene-app/releases/latest";
    public static final String RELEASES_PAGE = "https://github.com/bna05091-cell/rescene-app/releases/latest";

    private static final String UA = "Mozilla/5.0 (Linux; Android) RESCENE-App/1.0.0";

    private HttpFetcher() {}

    /** GET returning the UTF-8 body (only 2xx). Throws IOException otherwise. */
    public static String get(String url, int connectTimeoutMs, int readTimeoutMs, String accept) throws IOException {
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
            conn.setRequestProperty("Cache-Control", "no-cache");
            int code = conn.getResponseCode();
            if (code < 200 || code >= 300) throw new IOException("HTTP " + code);
            in = conn.getInputStream();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        } finally {
            if (in != null) try { in.close(); } catch (IOException ignored) {}
            if (conn != null) conn.disconnect();
        }
    }

    /** GET that returns null instead of throwing (offline, timeout, 404/503, ...). */
    public static String getOrNull(String url, int connectTimeoutMs, int readTimeoutMs, String accept) {
        try {
            return get(url, connectTimeoutMs, readTimeoutMs, accept);
        } catch (Exception e) {
            return null;
        }
    }
}
