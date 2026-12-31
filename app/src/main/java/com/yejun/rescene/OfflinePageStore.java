package com.yejun.rescene;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * v1.2.1 — stores the last successfully loaded site HTML in the app's private files directory
 * ({@code filesDir/offline_page.html}). Pure java.io so the JVM tests can exercise it with a temp
 * directory.
 */
public final class OfflinePageStore {

    public static final String FILE_NAME = "offline_page.html";
    public static final String TMP_NAME = "offline_page.html.tmp";

    private OfflinePageStore() {}

    public static File file(File dir) {
        return new File(dir, FILE_NAME);
    }

    /** True when a plausible HTML snapshot is on disk. */
    public static boolean hasSavedPage(File dir) {
        if (dir == null) return false;
        try {
            File f = file(dir);
            if (!f.isFile()) return false;
            long len = f.length();
            return len >= OfflineLogic.MIN_HTML_BYTES && len <= OfflineLogic.MAX_HTML_BYTES;
        } catch (Throwable t) {
            return false;
        }
    }

    /** The snapshot bytes, or null when missing / unreadable. */
    public static byte[] readBytes(File dir) {
        if (!hasSavedPage(dir)) return null;
        FileInputStream in = null;
        try {
            in = new FileInputStream(file(dir));
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            byte[] bytes = out.toByteArray();
            return bytes.length >= OfflineLogic.MIN_HTML_BYTES ? bytes : null;
        } catch (Throwable t) {
            return null;
        } finally {
            if (in != null) try { in.close(); } catch (IOException ignored) {}
        }
    }

    /** The snapshot as UTF-8 text, or null. */
    public static String read(File dir) {
        byte[] b = readBytes(dir);
        return b == null ? null : new String(b, StandardCharsets.UTF_8);
    }

    /**
     * Writes the snapshot atomically (temp file → rename) so a killed process can never leave a
     * half-written page behind. Returns true when the snapshot is on disk.
     */
    public static boolean save(File dir, String html) {
        if (dir == null || html == null) return false;
        byte[] bytes = html.getBytes(StandardCharsets.UTF_8);
        if (bytes.length < OfflineLogic.MIN_HTML_BYTES || bytes.length > OfflineLogic.MAX_HTML_BYTES) {
            return false;
        }
        File tmp = new File(dir, TMP_NAME);
        File out = file(dir);
        FileOutputStream fos = null;
        try {
            if (!dir.exists() && !dir.mkdirs()) return false;
            fos = new FileOutputStream(tmp);
            fos.write(bytes);
            fos.flush();
            try { fos.getFD().sync(); } catch (Throwable ignored) {}
            fos.close();
            fos = null;
            try { if (out.exists()) out.delete(); } catch (Throwable ignored) {}
            if (tmp.renameTo(out)) return true;
            // Some file systems refuse rename over an existing file → fall back to a direct write.
            fos = new FileOutputStream(out);
            fos.write(bytes);
            fos.flush();
            fos.close();
            fos = null;
            try { tmp.delete(); } catch (Throwable ignored) {}
            return out.isFile() && out.length() == bytes.length;
        } catch (Throwable t) {
            try { if (tmp.exists()) tmp.delete(); } catch (Throwable ignored) {}
            return false;
        } finally {
            if (fos != null) try { fos.close(); } catch (IOException ignored) {}
        }
    }
}
