package com.yejun.rescene;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.drawable.Icon;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.MediaMetadata;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.util.Log;

/**
 * Foreground service (type {@code mediaPlayback}) added in v1.0.1, upgraded with a real
 * {@link MediaSession} in v1.1.0.
 *
 * <p>Why it exists: the RESCENE site plays its music through HTML5 {@code <audio>} elements
 * inside the WebView ({@code bgm.mp3} + Apple Music previews). When the screen turned off or the
 * user left the app, v1.0.0 paused the WebView and the process was no longer allowed to run in the
 * background, so the music stopped. While the page is playing audio this service:</p>
 *
 * <ul>
 *   <li>keeps the process in the foreground with {@code FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK}
 *       and shows a quiet (IMPORTANCE_LOW) transport notification with the current track title and
 *       <b>일시정지/재생 · 앱 열기 · 종료</b> actions,</li>
 *   <li>holds a {@link PowerManager#PARTIAL_WAKE_LOCK} so the CPU keeps feeding the audio buffer
 *       while the screen is off,</li>
 *   <li>forwards notification / MediaSession buttons to the WebView through
 *       {@link ControlListener} (MainActivity evaluates the page's
 *       {@code window.__rescenePlayback.pause()/resume()/stop()/seek(sec)}),</li>
 *   <li><b>v1.1.0</b>: publishes a native {@link MediaSession} with {@link MediaMetadata}
 *       (title, artist/subtitle, duration, album art Bitmap loaded asynchronously from the cover
 *       URL the page reports) and {@link PlaybackState} (playing/paused, position, speed,
 *       {@code ACTION_PLAY/PAUSE/PLAY_PAUSE/STOP/SEEK_TO}). The notification's
 *       {@code Notification.MediaStyle#setMediaSession} links the two, so the lock-screen / quick
 *       settings media player shows the album art, progress bar and a working seek slider.</li>
 * </ul>
 *
 * <p><b>Audio focus:</b> Chromium's WebView already requests {@code AUDIOFOCUS_GAIN} for its own
 * HTML5 {@code <audio>} playback through its internal media session ({@code AudioFocusDelegate}):
 * on a call or another app playing it delivers {@code AUDIOFOCUS_LOSS_TRANSIENT} / {@code LOSS}
 * and suspends the player (resuming on {@code GAIN} after a transient loss). A second
 * {@code AUDIOFOCUS_GAIN} request from this service while the WebView holds focus would make the
 * framework deliver {@code AUDIOFOCUS_LOSS} to Chromium <i>in the same app</i> and pause the music,
 * so this service deliberately does <b>not</b> compete with the WebView for focus during normal
 * playback. Instead it takes focus only when the user explicitly presses ▶ in the notification or
 * lock screen (to win focus back from another music app before telling the page to play), then
 * hands focus over to the WebView when Chromium requests it for the resumed audio. The page's
 * play/pause state is mirrored back here through the JS bridge, so the notification, MediaSession
 * and wake lock follow interruptions.</p>
 */
public class PlaybackService extends Service {

    private static final String TAG = "RescenePlayback";

    public static final String ACTION_STATE = "com.yejun.rescene.playback.STATE";
    public static final String ACTION_PAUSE = "com.yejun.rescene.playback.PAUSE";
    public static final String ACTION_RESUME = "com.yejun.rescene.playback.RESUME";
    public static final String ACTION_STOP = "com.yejun.rescene.playback.STOP";
    public static final String ACTION_RELEASE = "com.yejun.rescene.playback.RELEASE";

    public static final String EXTRA_PLAYING = "playing";
    public static final String EXTRA_TITLE = "title";
    public static final String EXTRA_SUB = "sub";
    /** v1.1.0: current playback position in ms (-1 when unknown). */
    public static final String EXTRA_POS = "pos_ms";
    /** v1.1.0: track duration in ms (0 when unknown). */
    public static final String EXTRA_DUR = "dur_ms";
    /** v1.1.0: cover art URL reported by the page (https). */
    public static final String EXTRA_ART = "art_url";

    /** Commands sent to the WebView owner (MainActivity). */
    public static final String CTRL_PAUSE = "pause";
    public static final String CTRL_RESUME = "resume";
    public static final String CTRL_STOP = "stop";
    /** Prefix of seek commands: "seek:<positionMs>" (see {@link PlaybackLogic}). */
    public static final String CTRL_SEEK = "seek";

    private static final int NOTIFICATION_ID = NotificationHelper.ID_PLAYBACK;
    private static final String CHANNEL_ID = NotificationHelper.CHANNEL_PLAYBACK;
    private static final int ACCENT_COLOR = 0xFF3D6CB9;
    private static final String WAKE_TAG = "rescene:playback";
    /** Kept small (300px ≈ 360KB ARGB) so the MediaMetadata Bitmap stays well under the 1MB binder limit. */
    private static final int ART_MAX_SIDE = 300;
    private static final int DEFAULT_ART_MAX_SIDE = 256;

    /** Receives notification / MediaSession-driven commands on the main thread. */
    public interface ControlListener {
        void onControl(String command);
    }

    private static volatile ControlListener sListener;
    private static volatile boolean sRunning = false;

    public static void setControlListener(ControlListener listener) {
        sListener = listener;
    }

    public static boolean isRunning() {
        return sRunning;
    }

    // ------------------------------------------------------------------ static helpers (from MainActivity)

    /** Backwards-compatible overload (no position/duration/art). */
    public static void sendState(Context ctx, boolean playing, String title, String sub) {
        sendState(ctx, playing, title, sub, -1L, 0L, null);
    }

    /**
     * MainActivity's JS observer reports whether a {@code <audio>} element is currently playing,
     * together with the track title/subtitle, position, duration and cover art URL (v1.1.0).
     */
    public static void sendState(Context ctx, boolean playing, String title, String sub,
                                 long positionMs, long durationMs, String artUrl) {
        try {
            Intent i = new Intent(ctx, PlaybackService.class)
                    .setAction(ACTION_STATE)
                    .putExtra(EXTRA_PLAYING, playing)
                    .putExtra(EXTRA_TITLE, title == null ? "" : title)
                    .putExtra(EXTRA_SUB, sub == null ? "" : sub)
                    .putExtra(EXTRA_POS, positionMs)
                    .putExtra(EXTRA_DUR, durationMs)
                    .putExtra(EXTRA_ART, artUrl == null ? "" : artUrl);
            if (playing) {
                if (sRunning) ctx.startService(i);
                else if (Build.VERSION.SDK_INT >= 26) ctx.startForegroundService(i);
                else ctx.startService(i);
            } else {
                if (!sRunning) return;
                ctx.startService(i);
            }
        } catch (Throwable t) {
            // Background foreground-service start restrictions: playback in the foreground still works.
            Log.w(TAG, "sendState failed: " + t.getClass().getSimpleName());
        }
    }

    /** Stops the service/notification without touching the page's audio (e.g. toggle turned off). */
    public static void release(Context ctx) {
        try {
            if (!sRunning) return;
            Intent i = new Intent(ctx, PlaybackService.class).setAction(ACTION_RELEASE);
            ctx.startService(i);
        } catch (Throwable ignored) {
        }
    }

    // ------------------------------------------------------------------ instance state

    private boolean playing = false;
    private String title = "";
    private String sub = "";
    private long positionMs = 0L;
    private long durationMs = 0L;
    private String artUrl = "";

    private Bitmap artBitmap;          // cover loaded from artUrl
    private String loadedArtUrl = "";   // which URL artBitmap belongs to
    private Bitmap defaultArtBitmap;    // wing logo fallback
    private boolean defaultArtTried = false;
    private String metaKey = "";        // last MediaMetadata key applied to the session

    private boolean foreground = false;

    private PowerManager.WakeLock wakeLock;
    private boolean wakeLockHeld = false;

    private AudioManager audioManager;
    private AudioManager.OnAudioFocusChangeListener focusListener;
    private AudioFocusRequest focusRequest; // API 26+
    private boolean hasAudioFocus = false;
    private boolean pausedByFocusLoss = false;

    private MediaSession mediaSession;
    private Handler mainHandler;

    /** Set between a notification ▶ press and the page reporting "playing" again. */
    private boolean resumePending = false;
    private long resumePendingAt = 0L;

    // ------------------------------------------------------------------ lifecycle

    @Override
    public void onCreate() {
        super.onCreate();
        sRunning = true;
        mainHandler = new Handler(Looper.getMainLooper());
        try {
            NotificationHelper.ensureChannels(this);
        } catch (Throwable ignored) {
        }
        try {
            PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
            if (pm != null) {
                wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, WAKE_TAG);
                wakeLock.setReferenceCounted(false);
            }
        } catch (Throwable ignored) {
        }
        try {
            audioManager = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
        } catch (Throwable ignored) {
        }
        focusListener = new AudioManager.OnAudioFocusChangeListener() {
            @Override
            public void onAudioFocusChange(int focusChange) {
                handleFocusChange(focusChange);
            }
        };
        setupMediaSession();
    }

    /** v1.1.0: native MediaSession so lock screen / quick settings show art, progress and seek. */
    private void setupMediaSession() {
        try {
            MediaSession session = new MediaSession(this, "RescenePlayback");
            session.setFlags(MediaSession.FLAG_HANDLES_MEDIA_BUTTONS
                    | MediaSession.FLAG_HANDLES_TRANSPORT_CONTROLS);
            Intent open = new Intent(this, MainActivity.class);
            open.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            PendingIntent contentPi = PendingIntent.getActivity(this, 0, open, piFlags());
            session.setSessionActivity(contentPi);
            session.setCallback(new MediaSession.Callback() {
                @Override
                public void onPlay() {
                    userResume();
                }

                @Override
                public void onPause() {
                    userPause();
                }

                @Override
                public void onStop() {
                    userStop();
                }

                @Override
                public void onSeekTo(long pos) {
                    handleSeekTo(pos);
                }
            });
            session.setActive(true);
            mediaSession = session;
            updateMediaSession();
        } catch (Throwable t) {
            mediaSession = null;
            Log.w(TAG, "MediaSession init failed: " + t.getClass().getSimpleName());
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        try {
            NotificationHelper.ensureChannels(this);
            String action = (intent != null && intent.getAction() != null) ? intent.getAction() : ACTION_STATE;
            if (ACTION_STATE.equals(action)) {
                boolean p = intent != null && intent.getBooleanExtra(EXTRA_PLAYING, false);
                String t = intent != null ? intent.getStringExtra(EXTRA_TITLE) : null;
                String s = intent != null ? intent.getStringExtra(EXTRA_SUB) : null;
                long pos = intent != null ? intent.getLongExtra(EXTRA_POS, -1L) : -1L;
                long dur = intent != null ? intent.getLongExtra(EXTRA_DUR, 0L) : 0L;
                String art = intent != null ? intent.getStringExtra(EXTRA_ART) : null;
                applyState(p, t, s, pos, dur, art);
            } else if (ACTION_PAUSE.equals(action)) {
                userPause();
            } else if (ACTION_RESUME.equals(action)) {
                userResume();
            } else if (ACTION_STOP.equals(action)) {
                userStop();
            } else if (ACTION_RELEASE.equals(action)) {
                silentRelease();
            } else {
                ensureForeground();
            }
        } catch (Throwable t) {
            // Android 12+ ForegroundServiceStartNotAllowedException etc. must never crash the app.
            Log.w(TAG, "onStartCommand failed: " + t.getClass().getSimpleName());
            try {
                releaseWakeLock();
                if (!playing) {
                    stopForegroundCompat(true);
                    stopSelf();
                }
            } catch (Throwable ignored) {
            }
        }
        return START_NOT_STICKY;
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public void onTaskRemoved(Intent rootIntent) {
        // App swiped away from recents: the WebView is going away, so free the notification too.
        try {
            dispatchControl(CTRL_STOP);
            resetPlaybackState();
            stopForegroundCompat(true);
            stopSelf();
        } catch (Throwable ignored) {
        }
        super.onTaskRemoved(rootIntent);
    }

    @Override
    public void onDestroy() {
        sRunning = false;
        foreground = false;
        abandonFocus();
        releaseWakeLock();
        try {
            if (mediaSession != null) {
                mediaSession.setActive(false);
                mediaSession.release();
            }
        } catch (Throwable ignored) {
        }
        mediaSession = null;
        mainHandler = null;
        try {
            stopForegroundCompat(true);
        } catch (Throwable ignored) {
        }
        super.onDestroy();
    }

    // ------------------------------------------------------------------ commands

    /** State reported by the page's JS observer (play / pause / ended / seeked / poll). */
    private void applyState(boolean p, String t, String s, long pos, long dur, String art) {
        boolean stateChanged = (p != playing);
        boolean metaChanged = false;
        if (t != null && !t.isEmpty() && !t.equals(title)) {
            title = t;
            metaChanged = true;
        }
        if (s != null && !s.isEmpty() && !s.equals(sub)) {
            sub = s;
            metaChanged = true;
        }
        if (dur > 0L && dur != durationMs) {
            durationMs = dur;
            metaChanged = true;
        }
        if (art != null && !art.isEmpty() && !art.equals(artUrl)) {
            artUrl = art;
            metaChanged = true;
            loadArtAsync(art);
        }
        if (pos >= 0L) positionMs = PlaybackLogic.clampPosition(pos, durationMs);
        playing = p;
        if (p) {
            resumePending = false;
            acquireWakeLock();
        } else {
            // Keep focus while paused by a transient loss (call) so AUDIOFOCUS_GAIN can resume us.
            if (hasAudioFocus && !pausedByFocusLoss) abandonFocus();
            releaseWakeLock();
        }
        if (!foreground) ensureForeground();
        else if (stateChanged || metaChanged) updateNotification();
        updateMediaSession();
    }

    /** Notification "일시정지" / lock-screen pause — pause the page audio, keep the notification. */
    private void userPause() {
        ensureForeground();
        playing = false;
        if (hasAudioFocus) abandonFocus();
        releaseWakeLock();
        updateNotification();
        updateMediaSession();
        dispatchControl(CTRL_PAUSE);
    }

    /** Notification "재생" / lock-screen play — take focus back and resume the page audio. */
    private void userResume() {
        ensureForeground();
        resumePending = true;
        resumePendingAt = SystemClock.elapsedRealtime();
        requestAudioFocus();
        dispatchControl(CTRL_RESUME);
    }

    /** Notification "종료" / lock-screen stop — pause the page audio and shut the service down. */
    private void userStop() {
        ensureForeground();
        dispatchControl(CTRL_STOP);
        resetPlaybackState();
        stopForegroundCompat(true);
        stopSelf();
    }

    /** Lock-screen seek slider → page {@code window.__rescenePlayback.seek(sec)}. */
    private void handleSeekTo(long pos) {
        positionMs = PlaybackLogic.clampPosition(pos, durationMs);
        updateMediaSession();
        dispatchControl(PlaybackLogic.seekCommand(positionMs));
    }

    /** Stop the service/notification without pausing anything (used when the toggle is turned off). */
    private void silentRelease() {
        resetPlaybackState();
        stopForegroundCompat(true);
        stopSelf();
    }

    private void resetPlaybackState() {
        playing = false;
        resumePending = false;
        pausedByFocusLoss = false;
        positionMs = 0L;
        abandonFocus();
        releaseWakeLock();
        updateMediaSession();
    }

    private void dispatchControl(String command) {
        ControlListener l = sListener;
        if (l != null) {
            try {
                l.onControl(command);
            } catch (Throwable ignored) {
            }
        }
    }

    // ------------------------------------------------------------------ MediaSession (v1.1.0)

    private String shownTitle() {
        return (title != null && !title.isEmpty()) ? title : "RESCENE 재생 중";
    }

    private String shownSub() {
        return (sub != null && !sub.isEmpty()) ? sub : "리센느 팬 아카이브";
    }

    private Bitmap defaultArt() {
        if (!defaultArtTried) {
            defaultArtTried = true;
            try {
                Bitmap raw = BitmapFactory.decodeResource(getResources(),
                        R.drawable.ic_launcher_foreground_art);
                defaultArtBitmap = scaleDown(raw, DEFAULT_ART_MAX_SIDE);
            } catch (Throwable ignored) {
            }
        }
        return defaultArtBitmap;
    }

    /** Pushes MediaMetadata + PlaybackState into the MediaSession (v1.1.0). */
    private void updateMediaSession() {
        MediaSession session = mediaSession;
        if (session == null) return;
        try {
            String st = shownTitle();
            String sb = shownSub();
            String key = PlaybackLogic.metadataKey(st, sb, durationMs, artBitmap != null ? loadedArtUrl : "");
            if (!key.equals(metaKey)) {
                MediaMetadata.Builder mb = new MediaMetadata.Builder()
                        .putString(MediaMetadata.METADATA_KEY_TITLE, st)
                        .putString(MediaMetadata.METADATA_KEY_ARTIST, sb)
                        .putString(MediaMetadata.METADATA_KEY_ALBUM, "RESCENE")
                        .putLong(MediaMetadata.METADATA_KEY_DURATION, durationMs > 0L ? durationMs : -1L);
                Bitmap bmp = artBitmap != null ? artBitmap : defaultArt();
                if (bmp != null) mb.putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, bmp);
                session.setMetadata(mb.build());
                metaKey = key;
            }
            long actions = PlaybackState.ACTION_PLAY
                    | PlaybackState.ACTION_PAUSE
                    | PlaybackState.ACTION_PLAY_PAUSE
                    | PlaybackState.ACTION_STOP
                    | PlaybackState.ACTION_SEEK_TO;
            PlaybackState.Builder pb = new PlaybackState.Builder()
                    .setActions(actions)
                    .setState(playing ? PlaybackState.STATE_PLAYING : PlaybackState.STATE_PAUSED,
                            PlaybackLogic.clampPosition(positionMs, durationMs),
                            PlaybackLogic.speedFor(playing));
            if (durationMs > 0L) pb.setBufferedPosition(durationMs);
            session.setPlaybackState(pb.build());
            if (!session.isActive()) session.setActive(true);
        } catch (Throwable t) {
            Log.w(TAG, "updateMediaSession failed: " + t.getClass().getSimpleName());
        }
    }

    /** Loads the cover art bitmap off the main thread, then refreshes metadata/notification. */
    private void loadArtAsync(final String url) {
        if (url == null || url.isEmpty()) return;
        if (!(url.startsWith("https://") || url.startsWith("http://"))) return; // network images only
        if (url.equals(loadedArtUrl) && artBitmap != null) return;
        Thread t = new Thread(new Runnable() {
            @Override
            public void run() {
                Bitmap bmp = null;
                try {
                    byte[] bytes = HttpFetcher.getBytesOrNull(url, 8000, 8000, "image/*");
                    if (bytes != null && bytes.length > 0) bmp = decodeArt(bytes);
                } catch (Throwable ignored) {
                }
                final Bitmap fBmp = bmp;
                final Handler h = mainHandler;
                if (fBmp == null || h == null) return;
                h.post(new Runnable() {
                    @Override
                    public void run() {
                        if (!url.equals(artUrl)) return; // track changed while downloading
                        artBitmap = fBmp;
                        loadedArtUrl = url;
                        metaKey = "";
                        updateMediaSession();
                        if (foreground) updateNotification();
                    }
                });
            }
        }, "rescene-art");
        t.setDaemon(true);
        t.start();
    }

    private static Bitmap decodeArt(byte[] bytes) {
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(bytes, 0, bytes.length, bounds);
            int max = Math.max(bounds.outWidth, bounds.outHeight);
            int sample = 1;
            while (max / sample > ART_MAX_SIDE) sample *= 2;
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = sample;
            Bitmap decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.length, opts);
            return scaleDown(decoded, ART_MAX_SIDE);
        } catch (Throwable t) {
            return null;
        }
    }

    private static Bitmap scaleDown(Bitmap src, int maxSide) {
        if (src == null) return null;
        try {
            int w = src.getWidth();
            int h = src.getHeight();
            int max = Math.max(w, h);
            if (max <= 0 || max <= maxSide) return src;
            float ratio = (float) maxSide / (float) max;
            int nw = Math.max(1, Math.round(w * ratio));
            int nh = Math.max(1, Math.round(h * ratio));
            return Bitmap.createScaledBitmap(src, nw, nh, true);
        } catch (Throwable t) {
            return src;
        }
    }

    // ------------------------------------------------------------------ audio focus

    private boolean requestAudioFocus() {
        if (hasAudioFocus) return true;
        if (audioManager == null) return false;
        try {
            int result;
            if (Build.VERSION.SDK_INT >= 26) {
                AudioAttributes attrs = new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build();
                focusRequest = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                        .setAudioAttributes(attrs)
                        .setAcceptsDelayedFocusGain(false)
                        .setWillPauseWhenDucked(true)
                        .setOnAudioFocusChangeListener(focusListener)
                        .build();
                result = audioManager.requestAudioFocus(focusRequest);
            } else {
                result = audioManager.requestAudioFocus(focusListener,
                        AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN);
            }
            hasAudioFocus = (result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED);
            return hasAudioFocus;
        } catch (Throwable t) {
            hasAudioFocus = false;
            return false;
        }
    }

    private void abandonFocus() {
        boolean owned = hasAudioFocus;
        hasAudioFocus = false;
        AudioFocusRequest req = focusRequest;
        focusRequest = null;
        if (!owned || audioManager == null) return;
        try {
            if (Build.VERSION.SDK_INT >= 26 && req != null) {
                audioManager.abandonAudioFocusRequest(req);
            } else {
                audioManager.abandonAudioFocus(focusListener);
            }
        } catch (Throwable ignored) {
        }
    }

    private void handleFocusChange(int focusChange) {
        boolean justResumedByUser =
                resumePending && (SystemClock.elapsedRealtime() - resumePendingAt) < 3000L;
        switch (focusChange) {
            case AudioManager.AUDIOFOCUS_GAIN:
                if (!playing && pausedByFocusLoss) {
                    pausedByFocusLoss = false;
                    resumePending = true;
                    resumePendingAt = SystemClock.elapsedRealtime();
                    dispatchControl(CTRL_RESUME);
                }
                break;
            case AudioManager.AUDIOFOCUS_LOSS_TRANSIENT:
                if (playing && !justResumedByUser) {
                    // Paused for a call / short interruption: remember to resume on GAIN.
                    pausedByFocusLoss = true;
                    playing = false;
                    releaseWakeLock();
                    updateNotification();
                    updateMediaSession();
                    dispatchControl(CTRL_PAUSE);
                }
                break;
            case AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK:
                // Chromium ducks the WebView's own audio natively; nothing to pause here.
                break;
            case AudioManager.AUDIOFOCUS_LOSS:
                // The framework already removed us from the focus stack on a definitive loss.
                hasAudioFocus = false;
                focusRequest = null;
                if (justResumedByUser) {
                    // WebView (Chromium) just requested focus for its resumed <audio>: expected handoff.
                    break;
                }
                if (playing) {
                    pausedByFocusLoss = false;
                    playing = false;
                    releaseWakeLock();
                    updateNotification();
                    updateMediaSession();
                    dispatchControl(CTRL_PAUSE);
                }
                break;
            default:
                break;
        }
    }

    // ------------------------------------------------------------------ wake lock

    private void acquireWakeLock() {
        try {
            if (wakeLock != null && !wakeLockHeld) {
                wakeLock.acquire();
                wakeLockHeld = true;
            }
        } catch (Throwable ignored) {
        }
    }

    private void releaseWakeLock() {
        try {
            if (wakeLock != null && wakeLockHeld) wakeLock.release();
        } catch (Throwable ignored) {
        }
        wakeLockHeld = false;
    }

    // ------------------------------------------------------------------ foreground + notification

    private void ensureForeground() {
        Notification n = buildNotification();
        if (foreground) {
            updateNotification();
            return;
        }
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(NOTIFICATION_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
            } else {
                startForeground(NOTIFICATION_ID, n);
            }
            foreground = true;
        } catch (Throwable t) {
            Log.w(TAG, "startForeground(typed) failed: " + t.getClass().getSimpleName());
            try {
                startForeground(NOTIFICATION_ID, n);
                foreground = true;
            } catch (Throwable t2) {
                Log.w(TAG, "startForeground failed: " + t2.getClass().getSimpleName());
            }
        }
    }

    private void updateNotification() {
        try {
            NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) nm.notify(NOTIFICATION_ID, buildNotification());
        } catch (Throwable ignored) {
        }
    }

    private void stopForegroundCompat(boolean removeNotification) {
        try {
            if (Build.VERSION.SDK_INT >= 33) {
                stopForeground(removeNotification
                        ? Service.STOP_FOREGROUND_REMOVE : Service.STOP_FOREGROUND_DETACH);
            } else {
                stopForeground(removeNotification);
            }
        } catch (Throwable ignored) {
        }
        foreground = false;
    }

    private static int piFlags() {
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= 23) flags |= PendingIntent.FLAG_IMMUTABLE;
        return flags;
    }

    @SuppressWarnings("deprecation")
    private Notification buildNotification() {
        boolean isPlaying = playing;

        Intent open = new Intent(this, MainActivity.class);
        open.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent contentPi = PendingIntent.getActivity(this, 0, open, piFlags());

        Intent toggle = new Intent(this, PlaybackService.class)
                .setAction(isPlaying ? ACTION_PAUSE : ACTION_RESUME);
        PendingIntent togglePi = PendingIntent.getService(this, 1, toggle, piFlags());

        Intent openAction = new Intent(this, MainActivity.class);
        openAction.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent openPi = PendingIntent.getActivity(this, 2, openAction, piFlags());

        Intent stop = new Intent(this, PlaybackService.class).setAction(ACTION_STOP);
        PendingIntent stopPi = PendingIntent.getService(this, 3, stop, piFlags());

        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= 26) {
            b = new Notification.Builder(this, CHANNEL_ID);
        } else {
            b = new Notification.Builder(this);
            b.setPriority(Notification.PRIORITY_LOW);
        }

        String shownTitle = shownTitle();
        String shownSub = shownSub();

        b.setSmallIcon(R.drawable.ic_stat_rescene)
                .setColor(ACCENT_COLOR)
                .setContentTitle(shownTitle)
                .setContentText(shownSub)
                .setSubText(isPlaying ? "재생 중" : "일시정지")
                .setContentIntent(contentPi)
                .setDeleteIntent(stopPi)
                .setOngoing(isPlaying)
                .setAutoCancel(false)
                .setShowWhen(false)
                .setOnlyAlertOnce(true)
                .setCategory(Notification.CATEGORY_TRANSPORT)
                .setVisibility(Notification.VISIBILITY_PUBLIC);

        if (artBitmap != null) {
            try { b.setLargeIcon(artBitmap); } catch (Throwable ignored) {}
        }

        if (Build.VERSION.SDK_INT >= 26) {
            // Channel IMPORTANCE_LOW + no sound/vibration: the notification only appears quietly.
            b.setSound(null);
        }

        int playPauseIcon = isPlaying
                ? android.R.drawable.ic_media_pause : android.R.drawable.ic_media_play;
        String playPauseLabel = isPlaying ? "일시정지" : "재생";

        b.addAction(new Notification.Action.Builder(
                Icon.createWithResource(this, playPauseIcon), playPauseLabel, togglePi).build());
        b.addAction(new Notification.Action.Builder(
                Icon.createWithResource(this, android.R.drawable.ic_menu_view), "앱 열기", openPi).build());
        b.addAction(new Notification.Action.Builder(
                Icon.createWithResource(this, android.R.drawable.ic_menu_close_clear_cancel), "종료", stopPi).build());

        try {
            Notification.MediaStyle style = new Notification.MediaStyle();
            style.setShowActionsInCompactView(0, 1, 2);
            if (mediaSession != null) style.setMediaSession(mediaSession.getSessionToken());
            b.setStyle(style);
        } catch (Throwable ignored) {
        }

        return b.build();
    }
}
