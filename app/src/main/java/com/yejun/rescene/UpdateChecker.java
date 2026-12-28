package com.yejun.rescene;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Build;
import android.widget.Toast;

/**
 * GitHub Releases based update check (no SDK): reads
 * https://api.github.com/repos/bna05091-cell/rescene-app/releases/latest
 * and shows the "✨ 새 버전이 나왔어요!" dialog only when the tag is newer than BuildConfig.VERSION_NAME.
 * Any 404 / network error is silently ignored for the automatic check.
 */
public final class UpdateChecker {

    public interface Listener {
        void onResult(ReleaseLogic.ReleaseInfo info, boolean newer);
    }

    private UpdateChecker() {}

    public static void checkAsync(final Activity activity, final Listener listener) {
        Thread t = new Thread(new Runnable() {
            @Override
            public void run() {
                ReleaseLogic.ReleaseInfo info = null;
                try {
                    String json = HttpFetcher.getOrNull(HttpFetcher.RELEASES_API, 6000, 6000,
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
        new AlertDialog.Builder(activity, R.style.DialogTheme)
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
        String url;
        if (info.apkUrl != null && !info.apkUrl.isEmpty()) url = info.apkUrl;
        else if (info.htmlUrl != null && !info.htmlUrl.isEmpty()) url = info.htmlUrl;
        else url = HttpFetcher.RELEASES_PAGE;
        try {
            Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            activity.startActivity(i);
        } catch (Exception e) {
            Toast.makeText(activity, "브라우저를 열 수 없어요", Toast.LENGTH_SHORT).show();
        }
    }
}
