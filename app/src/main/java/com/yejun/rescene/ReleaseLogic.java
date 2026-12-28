package com.yejun.rescene;

import java.util.List;
import java.util.Map;

/**
 * Pure Java GitHub release parsing + semantic version comparison.
 * No Android imports, so it runs in plain JVM unit tests.
 */
public final class ReleaseLogic {

    private ReleaseLogic() {}

    public static final class ReleaseInfo {
        public final String tagName;
        public final String version;
        public final String body;
        public final String apkUrl;
        public final String htmlUrl;

        public ReleaseInfo(String tagName, String version, String body, String apkUrl, String htmlUrl) {
            this.tagName = tagName == null ? "" : tagName;
            this.version = version == null ? "" : version;
            this.body = body == null ? "" : body;
            this.apkUrl = apkUrl;
            this.htmlUrl = htmlUrl;
        }
    }

    /** Parses GitHub's /releases/latest JSON. Returns null if it has no usable tag_name. */
    public static ReleaseInfo parseLatestRelease(String json) {
        Map<String, Object> root = MiniJson.parseObject(json);
        if (root == null) return null;
        String tag = asString(root.get("tag_name"));
        if (tag == null || tag.trim().isEmpty()) return null;
        String body = asString(root.get("body"));
        String htmlUrl = asString(root.get("html_url"));
        String apkUrl = null;
        Object assets = root.get("assets");
        if (assets instanceof List) {
            for (Object item : (List<?>) assets) {
                if (!(item instanceof Map)) continue;
                Map<?, ?> m = (Map<?, ?>) item;
                String url = asString(m.get("browser_download_url"));
                String name = asString(m.get("name"));
                if (url == null || url.isEmpty()) continue;
                boolean isApk = (name != null && name.toLowerCase().endsWith(".apk"))
                        || stripQuery(url).toLowerCase().endsWith(".apk");
                if (isApk) { apkUrl = url; break; }
            }
        }
        String version = normalizeVersion(tag);
        return new ReleaseInfo(tag.trim(), version, body == null ? "" : body, apkUrl, htmlUrl);
    }

    private static String stripQuery(String url) {
        int q = url.indexOf('?');
        return q < 0 ? url : url.substring(0, q);
    }

    private static String asString(Object o) {
        return o instanceof String ? (String) o : null;
    }

    /** "v1.0.0" / " 1.0.0 " -> "1.0.0" */
    public static String normalizeVersion(String v) {
        if (v == null) return "";
        String s = v.trim();
        if (s.startsWith("v") || s.startsWith("V")) s = s.substring(1).trim();
        return s;
    }

    /**
     * True only when {@code latest} is a strictly higher dotted numeric version than {@code current}.
     * Invalid strings ("", "abc", "1.0.x") return false. "v" prefixes are accepted.
     */
    public static boolean isNewerVersion(String current, String latest) {
        long[] a = parseVersion(current);
        long[] b = parseVersion(latest);
        if (a == null || b == null) return false;
        int n = Math.max(a.length, b.length);
        for (int i = 0; i < n; i++) {
            long x = i < a.length ? a[i] : 0;
            long y = i < b.length ? b[i] : 0;
            if (y > x) return true;
            if (y < x) return false;
        }
        return false;
    }

    private static long[] parseVersion(String v) {
        String s = normalizeVersion(v);
        if (s.isEmpty()) return null;
        // Ignore pre-release/build suffix after '-' or '+'
        int cut = s.length();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '-' || c == '+' || c == ' ') { cut = i; break; }
        }
        s = s.substring(0, cut).trim();
        if (s.isEmpty()) return null;
        String[] parts = s.split("\\.", -1);
        long[] out = new long[parts.length];
        for (int i = 0; i < parts.length; i++) {
            String p = parts[i].trim();
            if (p.isEmpty()) { out[i] = 0; continue; }
            int d = 0;
            while (d < p.length() && Character.isDigit(p.charAt(d))) d++;
            if (d == 0) return null; // non-numeric segment
            // trailing text like "1rc" is ignored, digits are used
            long val = 0;
            for (int k = 0; k < d; k++) {
                val = val * 10 + (p.charAt(k) - '0');
                if (val > 1_000_000_000_000L) return null;
            }
            out[i] = val;
        }
        return out;
    }

    /** First {@code maxChars} characters of the release notes, trimmed with an ellipsis. */
    public static String summarizeBody(String body, int maxChars) {
        if (body == null) return "";
        String s = body.replace("\r\n", "\n").replace('\r', '\n').trim();
        if (maxChars <= 0) return "";
        if (s.length() <= maxChars) return s;
        String cut = s.substring(0, maxChars - 1).trim();
        return cut + "…";
    }
}
