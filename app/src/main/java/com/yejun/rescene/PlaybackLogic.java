package com.yejun.rescene;

import java.util.Locale;

/**
 * Pure-Java helpers shared by {@link PlaybackService} (MediaSession metadata / PlaybackState),
 * {@link MainActivity} (JS audio bridge + seek control) and the plain-JVM unit tests.
 * No Android imports, so it runs in {@code ./jvm-tests/run-tests.sh}.
 */
public final class PlaybackLogic {

    /** Command prefix sent from PlaybackService's MediaSession.onSeekTo to the WebView owner. */
    public static final String CTRL_SEEK_PREFIX = "seek:";

    private PlaybackLogic() {}

    /** Clamp a reported position into [0, duration]. Unknown duration (<= 0) keeps max(0, pos). */
    public static long clampPosition(long positionMs, long durationMs) {
        long pos = Math.max(0L, positionMs);
        if (durationMs > 0L && pos > durationMs) return durationMs;
        return pos;
    }

    /** Playback speed reported in PlaybackState: 1.0 while playing, 0.0 while paused. */
    public static float speedFor(boolean playing) {
        return playing ? 1.0f : 0.0f;
    }

    /** "PLAYING" / "PAUSED" (for logs + tests; PlaybackService maps this to PlaybackState). */
    public static String stateName(boolean playing) {
        return playing ? "PLAYING" : "PAUSED";
    }

    /** Command sent from PlaybackService's MediaSession.onSeekTo to the WebView owner. */
    public static String seekCommand(long positionMs) {
        return CTRL_SEEK_PREFIX + Math.max(0L, positionMs);
    }

    /** @return seek position in ms, or -1 when {@code command} is not a valid seek command. */
    public static long parseSeekCommand(String command) {
        if (command == null || !command.startsWith(CTRL_SEEK_PREFIX)) return -1L;
        try {
            long ms = Long.parseLong(command.substring(CTRL_SEEK_PREFIX.length()).trim());
            return ms < 0L ? 0L : ms;
        } catch (Exception e) {
            return -1L;
        }
    }

    /** Seconds with 3 decimals and a '.' separator for the injected JS seek call. */
    public static String seekSeconds(long positionMs) {
        return String.format(Locale.US, "%.3f", Math.max(0L, positionMs) / 1000.0);
    }

    /** Cache key for MediaMetadata: rebuilt only when title/sub/duration/art changes. */
    public static String metadataKey(String title, String sub, long durationMs, String artUrl) {
        return nz(title) + "|" + nz(sub) + "|" + Math.max(0L, durationMs) + "|" + nz(artUrl);
    }

    /**
     * Dedupe key for state updates. While playing the position is left out (Android extrapolates
     * progress from PlaybackState's position + speed), while paused it is included so seeks show.
     */
    public static String stateKey(boolean playing, String title, String sub, long durationMs, long positionMs) {
        long posSec = Math.max(0L, positionMs) / 1000L;
        return (playing ? "1" : "0") + "|" + nz(title) + "|" + nz(sub) + "|" + Math.max(0L, durationMs)
                + "|" + (playing ? "-" : String.valueOf(posSec));
    }

    private static String nz(String s) {
        return s == null ? "" : s;
    }
}
