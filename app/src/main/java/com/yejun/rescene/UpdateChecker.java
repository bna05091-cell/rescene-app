package com.yejun.rescene;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.DownloadManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.Settings;
import android.widget.Toast;

import java.io.File;
import java.lang.ref.WeakReference;
import java.util.Locale;

/**
 * GitHub Releases based update check (no SDK): reads
 * https://api.github.com/repos/bna05091-cell/rescene-app/releases/latest
 * and shows the "✨ 새 버전이 나왔어요!" dialog only when the tag is newer than BuildConfig.VERSION_NAME.
 * Any 404 / network error is silently ignored for the automatic check.
 *
 * <p>v1.1.0: pressing <b>업데이트</b> now downloads the APK inside the app with {@link DownloadManager}
 * (into the app's external Download folder), and when it finishes opens the system install screen
 * with a {@code content://} URI from {@link ApkFileProvider} ({@code FLAG_GRANT_READ_URI_PERMISSION}).
 * If "install unknown apps" is not allowed yet the user is sent to that toggle and the install
 * screen opens automatically on return. Any failure falls back to the old browser {@code ACTION_VIEW}.</p>
 */
public final class UpdateChecker {

    public interface Listener {
        void onResult(ReleaseLogic.ReleaseInfo info, boolean newer);
    }

    private static final long NO_DOWNLOAD = -1L;

    private static WeakReference<Activity> sActivityRef;
    private static BroadcastReceiver sDownloadReceiver;
    private static Context sReceiverContext;

    private UpdateChecker() {}

    public static void checkAsync(final Activity activity, final Listener listener) {
        Thread t = new Thread(new Runnable() {
            @Override
            public void run() {
                ReleaseLogic.ReleaseInfo info = null;
                try {
                    String json = HttpFetcher.getOrNull(HttpFetcher.RELEASES_API,
                            HttpFetcher.DEFAULT_TIMEOUT_MS, HttpFetcher.DEFAULT_TIMEOUT_MS,
                            "application/vnd.github+json");
                    if (json != null) info = ReleaseLogic.parseLatestRelease(json);
                } catch (Throwable ignored) {}
                final ReleaseLogic.ReleaseInfo fInfo = info;
                final boolean newer = fInfo != null
                        && ReleaseLogic.isNewerVersion(BuildConfig.VERSION_NAME, fInfo.version);
                activity.runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (activity.isFinishing()) return;
                        if (Build.VERSION.SDK_INT >= 17 && activity.isDestroyed()) return;
                        listener.onResult(fInfo, newer);
                    }
                });
            }
        }, "rescene-update-check");
        t.setDaemon(true);
        t.start();
    }

    /** Automatic cold-start check: shows the dialog unless this version was skipped with "나중에". */
    public static void checkOnLaunch(final Activity activity) {
        checkAsync(activity, new Listener() {
            @Override
            public void onResult(ReleaseLogic.ReleaseInfo info, boolean newer) {
                if (info == null || !newer) return;
                SharedPreferences sp = AppPrefs.get(activity);
                String skipped = sp.getString(AppPrefs.KEY_SKIPPED_VERSION, "");
                if (info.version.equals(skipped)) return;
                showUpdateDialog(activity, info);
            }
        });
    }

    /** Manual check from the notification settings dialog: always answers with a toast or the dialog. */
    public static void checkManual(final Activity activity) {
        checkAsync(activity, new Listener() {
            @Override
            public void onResult(ReleaseLogic.ReleaseInfo info, boolean newer) {
                if (info == null) {
                    Toast.makeText(activity, "업데이트 정보를 확인할 수 없어요", Toast.LENGTH_SHORT).show();
                    return;
                }
                if (!newer) {
                    Toast.makeText(activity, "최신 버전이에요 (v" + BuildConfig.VERSION_NAME + ")",
                            Toast.LENGTH_SHORT).show();
                    return;
                }
                showUpdateDialog(activity, info);
            }
        });
    }

    private static void showUpdateDialog(final Activity activity, final ReleaseLogic.ReleaseInfo info) {
        if (activity.isFinishing()) return;
        String title = "✨ 새 버전이 나왔어요! (v" + info.version + ")";
        String summary = ReleaseLogic.summarizeBody(info.body, 400);
        String message = summary.isEmpty()
                ? "새 버전이 출시됐어요. 업데이트해서 최신 기능을 받아 보세요."
                : summary;
        new AlertDialog.Builder(activity, AppPrefs.dialogThemeRes(activity))
                .setTitle(title)
                .setMessage(message)
                .setPositiveButton("업데이트", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        openDownload(activity, info);
                    }
                })
                .setNegativeButton("나중에", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        AppPrefs.get(activity).edit()
                                .putString(AppPrefs.KEY_SKIPPED_VERSION, info.version)
                                .apply();
                    }
                })
                .show();
    }

    private static void openDownload(Activity activity, ReleaseLogic.ReleaseInfo info) {
        if (info != null && info.apkUrl != null && !info.apkUrl.isEmpty()) {
            if (startApkDownload(activity, info.apkUrl, info.version)) return;
            openInBrowser(activity, info.apkUrl);
            return;
        }
        String url;
        if (info != null && info.htmlUrl != null && !info.htmlUrl.isEmpty()) url = info.htmlUrl;
        else url = HttpFetcher.RELEASES_PAGE;
        openInBrowser(activity, url);
    }

    private static void openInBrowser(Activity activity, String url) {
        try {
            Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            activity.startActivity(i);
        } catch (Exception e) {
            Toast.makeText(activity, "브라우저를 열 수 없어요", Toast.LENGTH_SHORT).show();
        }
    }

    // ------------------------------------------------------------------ in-app APK download (v1.1.0)

    /**
     * Starts a DownloadManager download into the app's external Download folder.
     *
     * @return true when the download was enqueued; false on any problem so the caller can fall back
     *         to the browser.
     */
    private static boolean startApkDownload(final Activity activity, final String url, final String version) {
        try {
            Uri u = Uri.parse(url);
            String scheme = u.getScheme() == null ? "" : u.getScheme().toLowerCase(Locale.US);
            if (!"https".equals(scheme) && !"http".equals(scheme)) return false;
            Context app = activity.getApplicationContext();
            File dir = app.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);
            if (dir == null) return false;
            DownloadManager dm = (DownloadManager) app.getSystemService(Context.DOWNLOAD_SERVICE);
            if (dm == null) return false;

            String safeVersion = (version == null ? "new" : version).replaceAll("[^0-9A-Za-z._-]", "");
            if (safeVersion.isEmpty()) safeVersion = "new";
            final String fileName = "RESCENE-App-v" + safeVersion + ".apk";
            File target = new File(dir, fileName);
            try { if (target.exists()) target.delete(); } catch (Exception ignored) {}

            DownloadManager.Request req = new DownloadManager.Request(u);
            req.setTitle("RESCENE v" + safeVersion + " 업데이트");
            req.setDescription("새 버전을 내려받는 중…");
            req.setMimeType("application/vnd.android.package-archive");
            req.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
            req.setDestinationInExternalFilesDir(app, Environment.DIRECTORY_DOWNLOADS, fileName);
            long id = dm.enqueue(req);

            AppPrefs.get(app).edit()
                    .putLong(AppPrefs.KEY_PENDING_DOWNLOAD_ID, id)
                    .putString(AppPrefs.KEY_PENDING_DOWNLOAD_PATH, target.getAbsolutePath())
                    .apply();
            registerDownloadReceiver(activity);
            Toast.makeText(activity, "새 버전을 다운로드하고 있어요…", Toast.LENGTH_SHORT).show();
            return true;
        } catch (Throwable t) {
            return false; // browser fallback
        }
    }

    private static void registerDownloadReceiver(final Activity activity) {
        unregisterDownloadReceiver();
        sActivityRef = new WeakReference<Activity>(activity);
        final Context app = activity.getApplicationContext();
        BroadcastReceiver receiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                try {
                    if (intent == null || !DownloadManager.ACTION_DOWNLOAD_COMPLETE.equals(intent.getAction())) return;
                    long id = intent.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, NO_DOWNLOAD);
                    long expected = AppPrefs.get(app).getLong(AppPrefs.KEY_PENDING_DOWNLOAD_ID, NO_DOWNLOAD);
                    if (expected == NO_DOWNLOAD || id != expected) return;
                    final Activity act = sActivityRef != null ? sActivityRef.get() : null;
                    unregisterDownloadReceiver();
                    if (act == null || act.isFinishing()) return;
                    if (Build.VERSION.SDK_INT >= 17 && act.isDestroyed()) return;
                    resumePendingInstall(act);
                } catch (Throwable ignored) {
                    // never crash the app from a broadcast
                }
            }
        };
        sDownloadReceiver = receiver;
        sReceiverContext = app;
        try {
            IntentFilter f = new IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE);
            if (Build.VERSION.SDK_INT >= 33) {
                app.registerReceiver(receiver, f, Context.RECEIVER_EXPORTED);
            } else {
                app.registerReceiver(receiver, f);
            }
        } catch (Throwable t) {
            sDownloadReceiver = null;
            sReceiverContext = null;
        }
    }

    /** Safe to call any time (also from MainActivity.onDestroy). */
    public static void unregisterDownloadReceiver() {
        try {
            if (sDownloadReceiver != null && sReceiverContext != null) {
                sReceiverContext.unregisterReceiver(sDownloadReceiver);
            }
        } catch (Throwable ignored) {
        }
        sDownloadReceiver = null;
        sReceiverContext = null;
    }

    /**
     * Called from MainActivity.onResume (and the download-complete receiver): checks the in-app
     * download state and opens the install screen when the APK is ready and installs are allowed.
     */
    public static void resumePendingInstall(final Activity activity) {
        try {
            if (activity == null || activity.isFinishing()) return;
            final SharedPreferences sp = AppPrefs.get(activity);
            final long dlId = sp.getLong(AppPrefs.KEY_PENDING_DOWNLOAD_ID, NO_DOWNLOAD);
            if (dlId != NO_DOWNLOAD) {
                DownloadManager dm = (DownloadManager) activity.getApplicationContext()
                        .getSystemService(Context.DOWNLOAD_SERVICE);
                int status = dm == null ? DownloadManager.STATUS_FAILED : downloadStatus(dm, dlId);
                if (status == DownloadManager.STATUS_RUNNING || status == DownloadManager.STATUS_PENDING
                        || status == DownloadManager.STATUS_PAUSED) {
                    return; // still downloading
                }
                String path = sp.getString(AppPrefs.KEY_PENDING_DOWNLOAD_PATH, null);
                sp.edit()
                        .remove(AppPrefs.KEY_PENDING_DOWNLOAD_ID)
                        .remove(AppPrefs.KEY_PENDING_DOWNLOAD_PATH)
                        .apply();
                if (status == DownloadManager.STATUS_SUCCESSFUL && path != null && !path.isEmpty()) {
                    sp.edit().putString(AppPrefs.KEY_PENDING_APK_INSTALL, path).apply();
                } else {
                    Toast.makeText(activity, "업데이트 다운로드에 실패했어요. 다시 시도해 주세요",
                            Toast.LENGTH_LONG).show();
                    return;
                }
            }
            final String pendingPath = sp.getString(AppPrefs.KEY_PENDING_APK_INSTALL, null);
            if (pendingPath == null || pendingPath.isEmpty()) return;
            final File apk = new File(pendingPath);
            if (!apk.isFile()) {
                sp.edit().remove(AppPrefs.KEY_PENDING_APK_INSTALL).apply();
                return;
            }
            if (Build.VERSION.SDK_INT >= 26) {
                boolean canInstall;
                try {
                    canInstall = activity.getPackageManager().canRequestPackageInstalls();
                } catch (Throwable t) {
                    canInstall = false;
                }
                if (!canInstall) return; // waiting for the user to allow "install unknown apps"
            }
            activity.getWindow().getDecorView().postDelayed(new Runnable() {
                @Override
                public void run() {
                    if (activity.isFinishing()) return;
                    if (Build.VERSION.SDK_INT >= 17 && activity.isDestroyed()) return;
                    launchInstaller(activity, apk);
                }
            }, 350L);
        } catch (Throwable ignored) {
        }
    }

    private static int downloadStatus(DownloadManager dm, long id) {
        Cursor c = null;
        try {
            c = dm.query(new DownloadManager.Query().setFilterById(id));
            if (c != null && c.moveToFirst()) {
                int idx = c.getColumnIndex(DownloadManager.COLUMN_STATUS);
                if (idx >= 0) return c.getInt(idx);
            }
            return DownloadManager.STATUS_FAILED;
        } catch (Throwable t) {
            return DownloadManager.STATUS_FAILED;
        } finally {
            if (c != null) try { c.close(); } catch (Exception ignored) {}
        }
    }

    private static void launchInstaller(final Activity activity, final File apk) {
        SharedPreferences sp = AppPrefs.get(activity);
        try {
            if (Build.VERSION.SDK_INT >= 26) {
                boolean canInstall;
                try {
                    canInstall = activity.getPackageManager().canRequestPackageInstalls();
                } catch (Throwable t) {
                    canInstall = false;
                }
                if (!canInstall) {
                    // Keep pending so the install screen opens automatically on return from settings.
                    sp.edit().putString(AppPrefs.KEY_PENDING_APK_INSTALL, apk.getAbsolutePath()).apply();
                    Toast.makeText(activity, "설치 권한을 허용하면 바로 설치 화면이 열려요",
                            Toast.LENGTH_LONG).show();
                    try {
                        Intent settings = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                Uri.parse("package:" + activity.getPackageName()));
                        settings.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                        activity.startActivity(settings);
                    } catch (Exception ignored) {}
                    return;
                }
            }
            Uri apkUri = ApkFileProvider.uriFor(activity, apk);
            Intent i = new Intent(Intent.ACTION_VIEW);
            i.setDataAndType(apkUri, "application/vnd.android.package-archive");
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
            activity.startActivity(i);
            sp.edit().remove(AppPrefs.KEY_PENDING_APK_INSTALL).apply();
        } catch (Exception e) {
            sp.edit().remove(AppPrefs.KEY_PENDING_APK_INSTALL).apply();
            Toast.makeText(activity, "설치 화면을 열 수 없어요. 브라우저에서 APK를 다시 받아 주세요",
                    Toast.LENGTH_LONG).show();
        }
    }
}
