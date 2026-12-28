package com.yejun.rescene;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Environment;
import android.os.ParcelFileDescriptor;

import java.io.File;
import java.io.FileNotFoundException;
import java.util.List;

/**
 * Minimal, dependency-free FileProvider (v1.1.0) for the downloaded update APK.
 *
 * <p>{@link UpdateChecker} downloads the release APK into the app's external Download directory
 * with {@code DownloadManager} ({@code Android/data/com.yejun.rescene/files/Download/...}) and
 * hands the system package installer a {@code content://} URI with
 * {@code FLAG_GRANT_READ_URI_PERMISSION}. Only files directly inside that directory are exposed
 * (see {@code res/xml/file_paths.xml}), so no other app data can be read.</p>
 */
public class ApkFileProvider extends ContentProvider {

    public static final String AUTHORITY_SUFFIX = ".fileprovider";
    public static final String DOWNLOAD_SEGMENT = "download";

    private static final String APK_MIME = "application/vnd.android.package-archive";

    /** content://<package>.fileprovider/download/<file name> */
    public static Uri uriFor(Context ctx, File file) {
        return new Uri.Builder()
                .scheme("content")
                .authority(ctx.getPackageName() + AUTHORITY_SUFFIX)
                .appendPath(DOWNLOAD_SEGMENT)
                .appendPath(file.getName())
                .build();
    }

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public String getType(Uri uri) {
        return APK_MIME;
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection, String[] selectionArgs, String sortOrder) {
        return null;
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        return null;
    }

    @Override
    public int delete(Uri uri, String selection, String[] selectionArgs) {
        return 0;
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) {
        return 0;
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        File f = resolve(uri);
        if (f == null || !f.isFile()) throw new FileNotFoundException("not found: " + uri);
        return ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY);
    }

    private File resolve(Uri uri) {
        try {
            List<String> seg = uri.getPathSegments();
            if (seg == null || seg.size() != 2 || !DOWNLOAD_SEGMENT.equals(seg.get(0))) return null;
            String name = seg.get(1);
            if (name == null || name.isEmpty()) return null;
            if (name.contains("..") || name.contains("/") || name.contains("\\")) return null;
            Context ctx = getContext();
            if (ctx == null) return null;
            File dir = ctx.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);
            if (dir == null) return null;
            File candidate = new File(dir, name);
            String base = dir.getCanonicalPath();
            String path = candidate.getCanonicalPath();
            if (!path.startsWith(base + File.separator)) return null;
            return candidate;
        } catch (Exception e) {
            return null;
        }
    }
}
