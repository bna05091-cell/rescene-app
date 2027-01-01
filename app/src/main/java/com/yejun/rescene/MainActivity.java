package com.yejun.rescene;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.ContentValues;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.media.MediaScannerConnection;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.Uri;
import android.net.http.SslError;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.provider.Settings;
import android.text.InputType;
import android.util.Base64;
import android.util.TypedValue;
import android.view.HapticFeedbackConstants;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.webkit.CookieManager;
import android.webkit.DownloadListener;
import android.webkit.JavascriptInterface;
import android.webkit.JsPromptResult;
import android.webkit.JsResult;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.SslErrorHandler;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * RESCENE — 리센느 팬 아카이브 전용 Android WebView 앱 (v1.1.0).
 *
 * WebView chrome is completely hidden: the site fills the screen with a clean, theme-matched
 * status bar. Includes pull-to-refresh, offline retry screen, external links to browser/apps,
 * file upload for the admin gallery, JS dialog support, HTML5 fullscreen, self-hosted
 * notifications (daily schedule + new events/notices), a GitHub-release update checker,
 * background audio playback via {@link PlaybackService}, and gallery photo saving via a
 * {@link DownloadListener} (v1.1.0).
 *
 * <p>v1.1.0 full upgrade (from the audit):</p>
 * <ul>
 *   <li>pull-to-refresh indicator no longer sticks forever when the reload fails
 *       ({@link #showError} hides it),</li>
 *   <li>real native {@code MediaSession} in {@link PlaybackService} — album art, progress bar and
 *       lock-screen seek; the JS observer now also reports {@code currentTime}, {@code duration}
 *       and cover {@code art} URL,</li>
 *   <li>gallery photo "저장" ({@code <a download>}) actually saves to {@code Pictures/RESCENE}
 *       through {@code MediaStore} (data:/blob:/https: images),</li>
 *   <li>{@link HttpFetcher} gzip support + {@code RESCENE-App/1.1.0} UA,</li>
 *   <li>in-app APK download + install screen ({@link UpdateChecker} + {@code DownloadManager} +
 *       {@link ApkFileProvider}),</li>
 *   <li>clean WebView recreation after a renderer crash, playback kept across config changes
 *       ({@code PlaybackService.release} only when {@code isFinishing()}),
 *       {@code allowBackup=false}, {@code MIXED_CONTENT_NEVER_ALLOW}, dark-mode dialogs,
 *       light haptic feedback on the bell/main buttons.</li>
 * </ul>
 *
 * <p>v1.0.2 performance is kept: the WebView stays on a hardware layer, its renderer keeps
 * {@code RENDERER_PRIORITY_IMPORTANT}, offscreen pre-rastering stays on, and the injected audio
 * observer's backup polling stays at 3.5s (skipped while hidden and idle).</p>
 *
 * <p>v1.2.1 offline hotfix (the site sends {@code Cache-Control: no-store}, so WebView's own cache
 * never has the homepage and {@code LOAD_CACHE_ELSE_NETWORK} always ended on Chromium's
 * {@code ERR_INTERNET_DISCONNECTED} error page):</p>
 * <ul>
 *   <li>the last successfully loaded site HTML is saved to {@code filesDir/offline_page.html}
 *       ({@link OfflinePageStore}) and served back to the WebView through
 *       {@link WebViewClient#shouldInterceptRequest} when a load fails or the app starts offline —
 *       the real site URL and origin are kept, so localStorage / history / back behave normally,</li>
 *   <li>a main-frame error hides the WebView immediately and turns the offline banner on from the
 *       failure itself (not only from ConnectivityManager),</li>
 *   <li>{@code onPageFinished} is also delivered for Chromium's own error page — v1.2.0 treated
 *       that as success and hid the offline screen again; v1.2.1 never treats a failed navigation
 *       as success and has no cache-retry loop,</li>
 *   <li>starting offline never calls the network: saved snapshot → else the dark-purple schedule
 *       fallback screen, with the offline banner at the very top.</li>
 * </ul>
 *
 * <p>v1.2.2 offline root-cause fix (v1.2.1 still let {@code ERR_INTERNET_DISCONNECTED} through):</p>
 * <ul>
 *   <li>the snapshot is no longer served through {@code shouldInterceptRequest} (a network-path
 *       hook whose timing some WebView builds miss). It is injected directly with
 *       {@code webView.loadDataWithBaseURL(savedUrl, html, "text/html", "UTF-8", savedUrl)} —
 *       zero network requests, real origin / localStorage / relative URLs / history preserved,</li>
 *   <li>error-page double guard: {@code onPageStarted} never clears {@code mainFrameFailed} for a
 *       {@code chrome-error://} URL, for the snapshot navigation, or while the offline fallback is
 *       up; {@code onPageFinished} checks the URL scheme, the page title, and (async) the rendered
 *       body text for {@code ERR_} / "웹페이지를 사용할 수 없음" — any sign immediately hides the
 *       WebView and shows the offline screen + banner, never {@code View.VISIBLE} on an error page,</li>
 *   <li>the offline banner and the offline schedule screen show the app version (e.g. {@code v1.2.2})
 *       in tiny text so the installed build is obvious at a glance.</li>
 * </ul>
 */
public class MainActivity extends Activity {

    public static final String ACTION_OPEN_HOME = "com.yejun.rescene.ACTION_OPEN_HOME";
    /** v1.2.0: opened from the home-screen schedule widget → jumps to the calendar tab. */
    public static final String ACTION_OPEN_CALENDAR = "com.yejun.rescene.ACTION_OPEN_CALENDAR";

    /** v1.2.0: switches the live site to its calendar tab after the page has loaded. */
    private static final String CALENDAR_TAB_JS =
            "(function(){try{if(typeof showTab==='function')showTab('calendar');"
                    + "var p=document.getElementById('panel-calendar');"
                    + "if(p){setTimeout(function(){try{p.scrollIntoView({block:'start'});}catch(e){}},80);}"
                    + "}catch(e){}})();";

    /** v1.2.0: offline banner height (matches @+id/offlineBanner minHeight). */
    private static final int OFFLINE_BANNER_DP = 34;

    private static final String START_URL = "https://ji1313.pythonanywhere.com/";
    private static final String INTERNAL_HOST = "ji1313.pythonanywhere.com";

    private static final int REQ_FILE_CHOOSER = 1001;
    private static final int REQ_NOTIF_PERMISSION = 1002;

    private static final int COLOR_GROUND_LIGHT = 0xFFF7FBFF;
    private static final int COLOR_GROUND_DARK = 0xFF0C1222;

    /** Watches the site's data-theme toggle and reports changes to the app status bar. */
    private static final String THEME_JS =
            "(function(){try{"
                    + "function rep(){var r=document.documentElement;"
                    + "var d=(r&&(r.getAttribute('data-theme')==='dark'||r.classList.contains('dark')))"
                    + "||(document.body&&document.body.classList.contains('dark-mode'));"
                    + "try{window.ResceneApp&&window.ResceneApp.setTheme(d?'dark':'light');}catch(e){}}"
                    + "rep();"
                    + "if(!window.__resceneThemeObs){window.__resceneThemeObs=true;"
                    + "var o=new MutationObserver(rep);"
                    + "o.observe(document.documentElement,{attributes:true,attributeFilter:['data-theme','class']});"
                    + "if(document.body)o.observe(document.body,{attributes:true,attributeFilter:['class']});}"
                    + "}catch(e){}})();";

    /**
     * v1.2.2: injected after onPageFinished to probe the rendered document for Chromium's own
     * error page (URL scheme, title or a short body carrying ERR_ / "웹페이지를 사용할 수 없음").
     * Returns "ERR_…" for an error page, "OK" for a real page.
     */
    private static final String PAGE_ERROR_CHECK_JS =
            "(function(){try{"
                    + "var u=String(location.href||'');"
                    + "if(u.indexOf('chrome-error://')===0||u.indexOf('chrome://chromewebdata')===0)return 'ERR_URL';"
                    + "var t=String(document.title||'');"
                    + "var tl=t.toLowerCase();"
                    + "if(t.indexOf('웹페이지를 사용할 수 없음')>=0||t.indexOf('웹 페이지를 사용할 수 없음')>=0"
                    + "||tl.indexOf('webpage not available')>=0||tl.indexOf('err_')>=0)return 'ERR_TITLE';"
                    + "var b='';try{b=(document.body&&document.body.innerText)?String(document.body.innerText):'';}catch(e){}"
                    + "if(b.length>0&&b.length<4000){"
                    + "if(b.indexOf('ERR_')>=0||b.indexOf('웹페이지를 사용할 수 없음')>=0"
                    + "||b.toLowerCase().indexOf('webpage not available')>=0)return 'ERR_BODY';"
                    + "}"
                    + "return 'OK';"
                    + "}catch(e){return 'OK';}})()";

    /**
     * Injected into the page after load: reports <audio> play/pause state, track title, position,
     * duration and cover art URL (v1.1.0) to the AudioBridge. Keeps the 3.5s low-overhead backup
     * poll and the play/playing/pause/ended events; adds seeked/durationchange/loadedmetadata.
     */
    private static final String AUDIO_OBSERVER_JS = """
            (function(){
              try {
                if (window.__rescenePlayback) return;
                var bridge = window.ResceneAudio;
                if (!bridge) return;

                var st = { active: null, playing: false, title: '', sub: '', art: '', dur: 0 };
                var lastKey = '';

                function txt(el){
                  try { return (el && el.textContent ? el.textContent.replace(/\\s+/g, ' ').trim() : ''); }
                  catch (e) { return ''; }
                }

                function absUrl(u){
                  try { return new URL(u, location.href).href; } catch (e) { return ''; }
                }

                function artFor(title){
                  try {
                    if (typeof window.__resceneArtFor === 'function') {
                      var a = window.__resceneArtFor(title);
                      if (a) return absUrl(a);
                    }
                  } catch (e) {}
                  return absUrl('hero-bg.jpg');
                }

                function infoFor(a){
                  try {
                    if (!a) return { title: 'RESCENE', sub: 'RESCENE · PULSE', art: artFor('') };
                    if (a.id === 'bgm-audio') return { title: 'Angelic Pulse BGM', sub: 'RESCENE · PULSE 테마음악', art: absUrl('minami.jpg') };
                    var row = a.closest ? a.closest('.song-item, .media-card') : null;
                    if (row) {
                      var t = txt(row.querySelector('.song-title, .media-title'));
                      var s = txt(row.querySelector('.song-sub, .song-album, .media-sub'));
                      if (t) return { title: t, sub: s || 'RESCENE', art: artFor(t) };
                    }
                    var src = a.currentSrc || a.src || '';
                    if (src) {
                      var f = decodeURIComponent(src.split('/').pop() || '').split('?')[0];
                      if (f) {
                        var t2 = f.replace(/\\.[a-z0-9]+$/i, '');
                        return { title: t2, sub: 'RESCENE', art: artFor(t2) };
                      }
                    }
                  } catch (e) {}
                  return { title: 'RESCENE', sub: 'RESCENE · PULSE', art: artFor('') };
                }

                function currentlyPlaying(){
                  try {
                    var list = document.getElementsByTagName('audio');
                    for (var i = 0; i < list.length; i++) {
                      var a = list[i];
                      if (a && !a.paused && !a.ended) return a;
                    }
                  } catch (e) {}
                  try { if (st.active && !st.active.paused && !st.active.ended) return st.active; } catch (e) {}
                  return null;
                }

                function report(force){
                  try {
                    var a = st.active;
                    var posMs = 0, durMs = st.dur || 0;
                    if (a) {
                      try {
                        var ct = a.currentTime, d = a.duration;
                        posMs = Math.max(0, Math.round((isFinite(ct) ? ct : 0) * 1000));
                        if (isFinite(d) && d > 0) { durMs = Math.round(d * 1000); st.dur = durMs; }
                      } catch (e) {}
                    }
                    var posSec = Math.floor(posMs / 1000);
                    var key = (st.playing ? '1' : '0') + '|' + (st.title || '') + '|' + (st.sub || '') + '|'
                            + (st.art || '') + '|' + (durMs || 0) + '|' + (st.playing ? '-' : posSec);
                    if (!force && key === lastKey) return;
                    lastKey = key;
                    bridge.onState(st.playing, st.title || '', st.sub || '', posMs, durMs || 0, st.art || '');
                  } catch (e) {}
                }

                function adopt(a){
                  if (!a) return;
                  var info = infoFor(a);
                  st.active = a;
                  st.title = info.title;
                  st.sub = info.sub;
                  st.art = info.art;
                  st.playing = true;
                  try { if (isFinite(a.duration) && a.duration > 0) st.dur = Math.round(a.duration * 1000); } catch (e) {}
                  report(false);
                }

                function onPlayEvent(e){
                  var a = e && e.target;
                  if (!a || a.tagName !== 'AUDIO') return;
                  adopt(a);
                }

                function onPauseEvent(e){
                  var a = e && e.target;
                  if (!a || a.tagName !== 'AUDIO') return;
                  var cur = currentlyPlaying();
                  if (cur && cur !== a) return;
                  if (a !== st.active && st.active && !st.active.paused) return;
                  st.playing = false;
                  report(false);
                }

                function onMetaEvent(e){
                  var a = e && e.target;
                  if (!a || a.tagName !== 'AUDIO' || a !== st.active) return;
                  try { if (isFinite(a.duration) && a.duration > 0) st.dur = Math.round(a.duration * 1000); } catch (err) {}
                  report(false);
                }

                function onSeekEvent(e){
                  var a = e && e.target;
                  if (!a || a.tagName !== 'AUDIO') return;
                  if (a !== st.active) {
                    var info = infoFor(a);
                    st.active = a;
                    st.title = info.title;
                    st.sub = info.sub;
                    st.art = info.art;
                  }
                  try {
                    st.playing = !a.paused && !a.ended;
                    if (isFinite(a.duration) && a.duration > 0) st.dur = Math.round(a.duration * 1000);
                  } catch (err) {}
                  report(true);
                }

                document.addEventListener('play', onPlayEvent, true);
                document.addEventListener('playing', onPlayEvent, true);
                document.addEventListener('pause', onPauseEvent, true);
                document.addEventListener('ended', onPauseEvent, true);
                document.addEventListener('seeked', onSeekEvent, true);
                document.addEventListener('durationchange', onMetaEvent, true);
                document.addEventListener('loadedmetadata', onMetaEvent, true);

                // Detached <audio> elements (e.g. the "new Audio()" 3-second quiz clip) are not reachable
                // through document capture, so also wrap HTMLMediaElement.prototype.play.
                try {
                  var origPlay = HTMLMediaElement.prototype.play;
                  HTMLMediaElement.prototype.play = function(){
                    var self = this;
                    var p = origPlay.apply(self, arguments);
                    try {
                      if (p && p.then && self && self.tagName === 'AUDIO') {
                        p.then(function(){
                          try { if (!self.paused && !self.ended) adopt(self); } catch (e) {}
                        }, function(){});
                      }
                    } catch (e) {}
                    return p;
                  };
                } catch (e) {}

                // Low-overhead backup heartbeat (v1.0.2): state changes are normally caught by the
                // play/playing/pause/ended/seeked events above; this 3.5s poll only covers changes that do
                // not fire a DOM event (e.g. Chromium suspending the player on audio-focus loss)
                // and is skipped while the page is hidden and nothing is playing. report() dedupes.
                setInterval(function(){
                  try {
                    if (document.hidden && !st.playing) return;
                    var cur = currentlyPlaying();
                    if (cur) {
                      if (cur !== st.active || !st.playing) {
                        var info = infoFor(cur);
                        st.active = cur;
                        st.title = info.title;
                        st.sub = info.sub;
                        st.art = info.art;
                      }
                      st.playing = true;
                      try { if (isFinite(cur.duration) && cur.duration > 0) st.dur = Math.round(cur.duration * 1000); } catch (err) {}
                    } else {
                      st.playing = false;
                    }
                    report(false);
                  } catch (e) {}
                }, 3500);

                // Native -> page controls (called from the notification / MediaSession via MainActivity).
                window.__rescenePlayback = {
                  pause: function(){
                    try {
                      var list = document.getElementsByTagName('audio');
                      for (var i = 0; i < list.length; i++) {
                        try { if (!list[i].paused) list[i].pause(); } catch (e) {}
                      }
                      if (st.active && !st.active.paused) st.active.pause();
                      st.playing = false;
                      report(true);
                    } catch (e) {}
                  },
                  resume: function(){
                    try {
                      var a = (st.active && st.active.tagName === 'AUDIO' && st.active.src) ? st.active
                            : (document.getElementById('bgm-audio') || document.querySelector('#panel-tracks audio') || document.getElementsByTagName('audio')[0]);
                      if (!a) { st.playing = false; report(true); return; }
                      st.active = a;
                      var info = infoFor(a);
                      st.title = info.title;
                      st.sub = info.sub;
                      st.art = info.art;
                      var p = a.play();
                      if (p && p.then) {
                        p.then(function(){ st.playing = true; report(true); },
                               function(){ st.playing = false; report(true); });
                      } else {
                        st.playing = !a.paused;
                        report(true);
                      }
                    } catch (e) { st.playing = false; report(true); }
                  },
                  stop: function(){
                    try {
                      var list = document.getElementsByTagName('audio');
                      for (var i = 0; i < list.length; i++) { try { list[i].pause(); } catch (e) {} }
                      if (st.active) { try { st.active.pause(); } catch (e) {} }
                      st.playing = false;
                      report(true);
                    } catch (e) {}
                  },
                  seek: function(sec){
                    try {
                      var a = (st.active && st.active.tagName === 'AUDIO' && (st.active.currentSrc || st.active.src)) ? st.active
                            : (currentlyPlaying() || document.getElementById('bgm-audio') || document.querySelector('#panel-tracks audio') || document.getElementsByTagName('audio')[0]);
                      if (!a) return;
                      var d = a.duration;
                      var target = Number(sec);
                      if (!isFinite(target) || target < 0) target = 0;
                      if (isFinite(d) && d > 0 && target > d) target = d;
                      try { a.currentTime = target; } catch (e) {}
                      st.active = a;
                      var info = infoFor(a);
                      st.title = info.title;
                      st.sub = info.sub;
                      st.art = info.art;
                      st.playing = !a.paused && !a.ended;
                      report(true);
                    } catch (e) {}
                  }
                };

                // Initial sync on injection.
                var first = currentlyPlaying();
                if (first) adopt(first);
                report(true);
              } catch (e) {}
            })();
            """;

    private SharedPreferences prefs;

    private FrameLayout root;
    private PullableWebView webView;
    private ProgressBar progressBar;

    private LinearLayout pullIndicator;
    private ProgressBar pullSpin;
    private TextView pullArrow;
    private TextView pullText;

    private LinearLayout errorView;
    private FrameLayout errorIconWrap;
    private ImageView errorIcon;
    private TextView errorTitle;
    private TextView errorMessage;
    private TextView errorDetail;
    private TextView btnRetry;

    private LinearLayout splashView;
    private TextView splashTitle;
    private TextView splashSub;
    private ProgressBar splashSpin;

    private FrameLayout bellHandle;
    private ImageView btnBell;

    private FrameLayout fullscreenContainer;

    // v1.2.0: offline banner + offline fallback screen (saved schedule snapshot)
    private LinearLayout offlineView;
    private TextView offlineDate;
    private TextView offlineTodayText;
    private TextView offlineRow1;
    private TextView offlineRow2;
    private TextView offlineRow3;
    private TextView offlineUpdated;
    private TextView offlineRetryBtn;
    private LinearLayout offlineBanner;
    private TextView offlineBannerRetry;
    private TextView offlineBannerVersion;
    private TextView offlineVersion;
    private ConnectivityManager.NetworkCallback networkCallback;
    /** Last known connectivity reported by ConnectivityManager (true = a network with INTERNET). */
    private boolean networkOnline = true;
    /**
     * v1.2.2 offline state machine:
     * offlineEvidence — a real main-frame load failed (banner shows regardless of ConnectivityManager),
     * snapshotPageVisible — the WebView is showing the saved HTML snapshot,
     * offlineFallbackVisible — the native schedule fallback (offlineView) is on screen,
     * snapshotRetryDone — this failure already retried once with the saved snapshot,
     * lastLoadFromSnapshot — a loadDataWithBaseURL snapshot navigation is in flight / on screen
     * (set right before loadDataWithBaseURL, cleared when the snapshot is finalised),
     * snapshotStarted — onPageStarted has arrived for that snapshot navigation,
     * mainFrameFailed — onReceivedError fired for the online navigation in flight (its
     * onPageFinished is Chromium's own error page and must never be treated as a success).
     */
    private boolean offlineEvidence = false;
    private boolean snapshotPageVisible = false;
    private boolean offlineFallbackVisible = false;
    private boolean snapshotRetryDone = false;
    private boolean lastLoadFromSnapshot = false;
    private boolean snapshotStarted = false;
    private boolean mainFrameFailed = false;
    /** v1.2.2: increments on every onPageStarted; an async JS guard ignores stale callbacks. */
    private int navSeq = 0;
    /** v1.2.1: URL of the saved offline HTML snapshot (filesDir/offline_page.html). */
    private volatile String snapshotUrl = null;
    /** v1.2.1: prevents two snapshot downloads at once. */
    private volatile boolean snapshotSaving = false;
    /** v1.2.0: open the calendar tab as soon as the next page finishes loading. */
    private boolean pendingCalendarTab = false;

    private ValueCallback<Uri[]> filePathCallback;
    private View customView;
    private WebChromeClient.CustomViewCallback customViewCallback;

    private boolean darkTheme = false;
    private boolean themeApplied = false;
    private boolean pageLoading = false;
    private boolean refreshing = false;
    private String failedUrl = null;
    /** v1.1.0: last main-frame URL loaded, used to reload after a renderer crash. */
    private String currentUrl = null;
    private long lastBackAt = 0L;

    /** True while the page's JS observer reports a <audio> element actually playing. */
    private boolean audioPlaying = false;
    /** True when onPause() actually paused the WebView (kept false while background audio plays). */
    private boolean webViewPaused = false;

    private Runnable activeSettingsRefresh = null;

    private final Handler handler = new Handler(Looper.getMainLooper());

    // ------------------------------------------------------------------ lifecycle

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        prefs = AppPrefs.get(this);

        root = findViewById(R.id.root);
        webView = findViewById(R.id.webView);
        progressBar = findViewById(R.id.progressBar);
        pullIndicator = findViewById(R.id.pullIndicator);
        pullSpin = findViewById(R.id.pullSpin);
        pullArrow = findViewById(R.id.pullArrow);
        pullText = findViewById(R.id.pullText);
        errorView = findViewById(R.id.errorView);
        errorIconWrap = findViewById(R.id.errorIconWrap);
        errorIcon = findViewById(R.id.errorIcon);
        errorTitle = findViewById(R.id.errorTitle);
        errorMessage = findViewById(R.id.errorMessage);
        errorDetail = findViewById(R.id.errorDetail);
        btnRetry = findViewById(R.id.btnRetry);
        splashView = findViewById(R.id.splashView);
        splashTitle = findViewById(R.id.splashTitle);
        splashSub = findViewById(R.id.splashSub);
        splashSpin = findViewById(R.id.splashSpin);
        bellHandle = findViewById(R.id.bellHandle);
        btnBell = findViewById(R.id.btnBell);
        fullscreenContainer = findViewById(R.id.fullscreenContainer);

        // v1.2.0: offline banner + offline fallback screen
        offlineView = findViewById(R.id.offlineView);
        offlineDate = findViewById(R.id.offlineDate);
        offlineTodayText = findViewById(R.id.offlineTodayText);
        offlineRow1 = findViewById(R.id.offlineRow1);
        offlineRow2 = findViewById(R.id.offlineRow2);
        offlineRow3 = findViewById(R.id.offlineRow3);
        offlineUpdated = findViewById(R.id.offlineUpdated);
        offlineRetryBtn = findViewById(R.id.offlineRetryBtn);
        offlineBanner = findViewById(R.id.offlineBanner);
        offlineBannerRetry = findViewById(R.id.offlineBannerRetry);
        offlineBannerVersion = findViewById(R.id.offlineBannerVersion);
        offlineVersion = findViewById(R.id.offlineVersion);
        // v1.2.2: the offline banner / schedule screen show the installed build (e.g. v1.2.2).
        String versionLabel = "v" + BuildConfig.VERSION_NAME;
        try { offlineBannerVersion.setText(versionLabel); } catch (Exception ignored) {}
        try { offlineVersion.setText(versionLabel); } catch (Exception ignored) {}

        darkTheme = prefs.getBoolean(AppPrefs.KEY_DARK, false);
        snapshotUrl = prefs.getString(AppPrefs.KEY_OFFLINE_PAGE_URL, null);
        setupWebView();
        setupListeners();
        setupBell();
        applyTheme(darkTheme, true);

        // Notifications: channels + morning alarm + 6h updates job (respects user toggles)
        NotificationHelper.ensureChannels(this);
        ScheduleAlarmScheduler.sync(this);

        // v1.2.0: connectivity monitor → online LOAD_DEFAULT / offline LOAD_CACHE_ELSE_NETWORK + banner
        registerNetworkMonitor();

        // v1.2.1: started offline → never call the network at all (no chance of Chromium's
        // ERR_INTERNET_DISCONNECTED page): show the saved HTML snapshot, else the fallback screen.
        if (!networkOnline) {
            try { splashView.setVisibility(View.GONE); } catch (Exception ignored) {}
            offlineEvidence = true;
            startOfflineContent();
        }

        // v1.0.1: notification buttons (일시정지/재생/종료) are forwarded into the page's audio.
        PlaybackService.setControlListener(new PlaybackService.ControlListener() {
            @Override
            public void onControl(final String command) {
                handler.post(new Runnable() {
                    @Override public void run() { runPlaybackControl(command); }
                });
            }
        });

        boolean openHome = getIntent() != null && ACTION_OPEN_HOME.equals(getIntent().getAction());
        boolean openCalendar = getIntent() != null && ACTION_OPEN_CALENDAR.equals(getIntent().getAction());
        if (openCalendar) pendingCalendarTab = true;
        boolean needLoad = openHome || openCalendar || savedInstanceState == null
                || (networkOnline && webView.restoreState(savedInstanceState) == null);
        if (needLoad && networkOnline) {
            mainFrameFailed = false;
            lastLoadFromSnapshot = false;
            snapshotStarted = false;
            webView.loadUrl(START_URL);
        }
        // offline: startOfflineContent() above already put the snapshot / fallback on screen

        // Safety: never leave the splash up forever on a stalled network
        handler.postDelayed(new Runnable() {
            @Override public void run() { hideSplash(); }
        }, 15000);

        // Natural first-launch notification permission prompt (Android 13+)
        handler.postDelayed(new Runnable() {
            @Override public void run() { maybeAskNotificationPermission(); }
        }, 1800);

        // Automatic update check ~2.5s after cold start (silent on 404/offline)
        handler.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (!isFinishing()) UpdateChecker.checkOnLaunch(MainActivity.this);
            }
        }, 2500);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (intent == null || webView == null) return;
        if (ACTION_OPEN_HOME.equals(intent.getAction())) {
            hideError();
            if (!networkOnline) {
                startOfflineContent();
            } else {
                mainFrameFailed = false;
                lastLoadFromSnapshot = false;
                snapshotStarted = false;
                webView.loadUrl(START_URL);
            }
        } else if (ACTION_OPEN_CALENDAR.equals(intent.getAction())) {
            hideError();
            String u = currentUrl;
            boolean atSiteRoot = !pageLoading && u != null
                    && (START_URL.equals(u) || ("https://" + INTERNAL_HOST).equals(u));
            if (atSiteRoot && errorView.getVisibility() != View.VISIBLE
                    && offlineView.getVisibility() != View.VISIBLE
                    && (snapshotPageVisible || webView.getVisibility() == View.VISIBLE)) {
                showCalendarTab(webView);
            } else {
                pendingCalendarTab = true;
                if (!networkOnline) {
                    startOfflineContent();
                } else {
                    mainFrameFailed = false;
                    lastLoadFromSnapshot = false;
                    snapshotStarted = false;
                    webView.loadUrl(START_URL);
                }
            }
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (webView != null) {
            webView.onResume();
            webViewPaused = false;
            if (audioPlaying) injectAudioObserver(webView);
        }
        if (activeSettingsRefresh != null) {
            try { activeSettingsRefresh.run(); } catch (Exception ignored) {}
        }
        // v1.1.0: if an in-app update APK download finished, open the install screen (also resumes
        // automatically after the user comes back from the "install unknown apps" settings page).
        UpdateChecker.resumePendingInstall(this);
        // v1.2.0: refresh the home-screen schedule widget (only when its cache is stale) and
        // re-check connectivity in case a callback was missed while paused.
        try { WidgetUpdater.refreshIfStaleAsync(this); } catch (Exception ignored) {}
        syncNetworkState();
    }

    @Override
    protected void onPause() {
        try { CookieManager.getInstance().flush(); } catch (Exception ignored) {}
        // v1.0.1: while a site <audio> (bgm.mp3 / track preview) is playing and background
        // playback is enabled, do NOT pause the WebView (v1.0.0 paused it unconditionally, which
        // stopped the music as soon as the screen turned off or the user switched apps).
        // pauseTimers() is never called. Everything is cleaned up in onDestroy().
        if (webView != null && !(bgPlaybackEnabled() && audioPlaying)) {
            try {
                webView.onPause();
                webViewPaused = true;
            } catch (Exception ignored) {}
        }
        super.onPause();
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        if (webView != null) webView.saveState(outState);
    }

    @Override
    public void onBackPressed() {
        if (customView != null) {
            exitFullscreen();
            return;
        }
        if (webView != null && webView.canGoBack()) {
            webView.goBack();
            return;
        }
        long now = System.currentTimeMillis();
        if (now - lastBackAt < 2000L) {
            lastBackAt = 0L;
            super.onBackPressed();
            return;
        }
        lastBackAt = now;
        Toast.makeText(this, "한 번 더 누르면 종료돼요", Toast.LENGTH_SHORT).show();
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus && customView != null) enterImmersive();
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        activeSettingsRefresh = null;
        PlaybackService.setControlListener(null);
        unregisterNetworkMonitor();
        // v1.1.0: only tear the playback service down when the activity is really finishing.
        // On a configuration change / process-lifetime recreation the page keeps playing and the
        // new activity instance re-attaches its ControlListener in onCreate().
        if (isFinishing()) {
            try { PlaybackService.release(getApplicationContext()); } catch (Exception ignored) {}
            try { UpdateChecker.unregisterDownloadReceiver(); } catch (Exception ignored) {}
        }
        if (webView != null) {
            try {
                ViewGroup parent = (ViewGroup) webView.getParent();
                if (parent != null) parent.removeView(webView);
                webView.stopLoading();
                webView.setWebChromeClient(null);
                webView.setWebViewClient(null);
                webView.destroy();
            } catch (Exception ignored) {}
            webView = null;
        }
        super.onDestroy();
    }

    // ------------------------------------------------------------------ webview

    private void setupWebView() {
        WebSettings s = webView.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setJavaScriptCanOpenWindowsAutomatically(true);
        s.setSupportMultipleWindows(false);
        s.setLoadWithOverviewMode(true);
        s.setUseWideViewPort(true);
        // v1.1.0: the site, arcade and every embedded media host are HTTPS-only (audit found zero
        // http:// resources), so block mixed content outright instead of COMPATIBILITY_MODE.
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setCacheMode(networkOnline ? WebSettings.LOAD_DEFAULT : WebSettings.LOAD_CACHE_ELSE_NETWORK);
        s.setBuiltInZoomControls(false);
        s.setDisplayZoomControls(false);
        s.setSupportZoom(true);
        s.setUserAgentString(s.getUserAgentString() + " RESCENEApp/1.2.3");

        // v1.0.2 performance: GPU hardware layer, keep the renderer at important priority so it is
        // not deprioritised/backgrounded, and pre-raster offscreen tiles so scrolling does not
        // show blank or choppy patches. (cacheMode LOAD_DEFAULT and OVER_SCROLL_NEVER were already
        // set above / below and stay as they were.)
        try { webView.setLayerType(View.LAYER_TYPE_HARDWARE, null); } catch (Exception ignored) {}
        if (Build.VERSION.SDK_INT >= 26) {
            try {
                webView.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false);
            } catch (Exception ignored) {}
        }
        if (Build.VERSION.SDK_INT >= 23) {
            try { s.setOffscreenPreRaster(true); } catch (Exception ignored) {}
        }

        webView.setBackgroundColor(darkTheme ? COLOR_GROUND_DARK : COLOR_GROUND_LIGHT);
        webView.setOverScrollMode(View.OVER_SCROLL_NEVER);
        try {
            webView.addJavascriptInterface(new ThemeBridge(), "ResceneApp");
        } catch (Exception ignored) {}
        try {
            webView.addJavascriptInterface(new AudioBridge(), "ResceneAudio");
        } catch (Exception ignored) {}
        try {
            webView.addJavascriptInterface(new DownloadBridge(), "ResceneDownload");
        } catch (Exception ignored) {}
        if (BuildConfig.DEBUG) {
            try { WebView.setWebContentsDebuggingEnabled(true); } catch (Exception ignored) {}
        }

        // v1.1.0: gallery "저장" (<a download>) — data:, blob: and https image links are saved to
        // Pictures/RESCENE (MediaStore on API 29+, no permission). APKs / other files still go to
        // the external browser like before.
        webView.setDownloadListener(new DownloadListener() {
            @Override
            public void onDownloadStart(String url, String userAgent, String contentDisposition, String mimetype, long contentLength) {
                handleDownload(url, userAgent, contentDisposition, mimetype);
            }
        });

        CookieManager cm = CookieManager.getInstance();
        cm.setAcceptCookie(true);
        cm.setAcceptThirdPartyCookies(webView, true);

        webView.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageStarted(WebView view, String url, Bitmap favicon) {
                super.onPageStarted(view, url, favicon);
                pageLoading = true;
                failedUrl = null;
                navSeq++;
                boolean snapshotNav = lastLoadFromSnapshot;
                boolean errorScheme = OfflineLogic.isChromiumErrorUrl(url);
                if (snapshotNav) {
                    // v1.2.2: the loadDataWithBaseURL snapshot navigation just began (local data,
                    // zero network) → the failed online navigation before it is over.
                    snapshotStarted = true;
                    mainFrameFailed = false;
                } else if (errorScheme) {
                    // v1.2.2 guard: Chromium's own error page started → never clear the failure
                    // and never let it become visible.
                    mainFrameFailed = true;
                    if (webView != null) {
                        try { webView.setVisibility(View.INVISIBLE); } catch (Exception ignored) {}
                    }
                } else if (!offlineFallbackVisible) {
                    // A fresh navigation while the offline fallback is not up → a previous failure
                    // no longer applies. While the fallback screen is up the only navigation that
                    // may reset the flag is reloadFromNetwork()/retry, which clear it themselves
                    // before calling loadUrl.
                    mainFrameFailed = false;
                }
                if (url != null && !url.startsWith("data:") && !url.startsWith("about:")
                        && !errorScheme) currentUrl = url;
                progressBar.setVisibility(View.VISIBLE);
                progressBar.setProgress(0);
                updateRefreshEnabled();
            }

            @Override
            public void onPageCommitVisible(WebView view, String url) {
                super.onPageCommitVisible(view, url);
                hideSplash();
            }

            @Override
            public void onPageFinished(final WebView view, final String url) {
                super.onPageFinished(view, url);
                pageLoading = false;
                progressBar.setVisibility(View.GONE);
                try { CookieManager.getInstance().flush(); } catch (Exception ignored) {}
                if (refreshing) endRefresh();

                final boolean snapshotNav = lastLoadFromSnapshot;
                final String title = pageTitle(view);

                // v1.2.2 guard (sync): Chromium's error page can keep the site URL, so check the
                // URL scheme, the failure flag and the page title before anything is revealed.
                if (OfflineLogic.isChromiumErrorUrl(url)) {
                    onErrorPageDetected();
                    return;
                }
                if (snapshotNav) {
                    // A local loadDataWithBaseURL snapshot is in flight. Leftover callbacks from the
                    // failed online navigation (its failure flag / error title) are ignored here;
                    // the snapshot's own finish is verified by the async document probe below.
                    if (!snapshotStarted) return;
                } else {
                    if (mainFrameFailed) {
                        // onReceivedError already owns the screen (the snapshot is loading or the
                        // offline fallback is up). Never treat Chromium's error page as success.
                        hideSplash();
                        updateRefreshEnabled();
                        return;
                    }
                    if (OfflineLogic.isChromiumErrorTitle(title)) {
                        onErrorPageDetected();
                        return;
                    }
                }

                hideSplash();
                evaluateTheme(view);
                injectAudioObserver(view);

                // v1.2.2 guard (async JS): last line of defence — read the rendered document.
                // The WebView is never made visible until this probe says the page is not an error.
                final int token = navSeq;
                try {
                    view.evaluateJavascript(PAGE_ERROR_CHECK_JS, new ValueCallback<String>() {
                        @Override public void onReceiveValue(String result) {
                            if (isFinishing() || webView == null || webView != view) return;
                            if (token != navSeq) return;   // a newer navigation started meanwhile
                            if (result != null && result.contains("ERR")) {
                                onErrorPageDetected();
                                return;
                            }
                            finalizePageSuccess(view, url, snapshotNav);
                        }
                    });
                } catch (Exception e) {
                    finalizePageSuccess(view, url, snapshotNav);
                }
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                if (request == null || request.getUrl() == null) return false;
                // Subframe navigations (e.g. the youtube.com/embed MV player) must stay inside WebView.
                if (!request.isForMainFrame()) return false;
                return handleUrl(request.getUrl());
            }

            @Override
            public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
                if (request != null && request.isForMainFrame() && request.getUrl() != null) {
                    int code = 0;
                    try { code = error.getErrorCode(); } catch (Exception ignored) {}
                    // v1.2.1: hide the WebView at once, then retry once with the saved HTML
                    // snapshot (filesDir/offline_page.html) or show the offline schedule screen.
                    handleMainFrameError(request.getUrl().toString(), code);
                }
            }

            @Override
            public void onReceivedSslError(WebView view, SslErrorHandler handler, SslError error) {
                try { handler.cancel(); } catch (Exception ignored) {}
                String url = error != null && error.getUrl() != null ? error.getUrl() : START_URL;
                showError(url, -11);
            }

            @Override
            public boolean onRenderProcessGone(WebView view, RenderProcessGoneDetail detail) {
                // v1.1.0: destroy the dead WebView and rebuild a fresh one in place (same URL),
                // instead of restarting the whole activity.
                try { recreateWebViewAfterCrash(view); } catch (Exception ignored) {}
                return true;
            }
        });

        webView.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onProgressChanged(WebView view, int newProgress) {
                if (newProgress >= 100) {
                    progressBar.setVisibility(View.GONE);
                } else {
                    if (progressBar.getVisibility() != View.VISIBLE) progressBar.setVisibility(View.VISIBLE);
                    progressBar.setProgress(newProgress);
                }
            }

            @Override
            public void onShowCustomView(View view, CustomViewCallback callback) {
                if (customView != null) {
                    try { callback.onCustomViewHidden(); } catch (Exception ignored) {}
                    return;
                }
                customView = view;
                customViewCallback = callback;
                if (view.getParent() instanceof ViewGroup) {
                    ((ViewGroup) view.getParent()).removeView(view);
                }
                FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
                fullscreenContainer.addView(view, lp);
                fullscreenContainer.setVisibility(View.VISIBLE);
                try {
                    setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
                } catch (Exception ignored) {}
                enterImmersive();
                getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                updateBellVisibility();
                updateRefreshEnabled();
            }

            @Override
            public void onHideCustomView() {
                exitFullscreen();
            }

            @Override
            public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> callback,
                                             FileChooserParams fileChooserParams) {
                if (filePathCallback != null) {
                    try { filePathCallback.onReceiveValue(null); } catch (Exception ignored) {}
                }
                filePathCallback = callback;
                try {
                    Intent intent = fileChooserParams != null ? fileChooserParams.createIntent() : null;
                    if (intent == null) intent = new Intent(Intent.ACTION_GET_CONTENT);
                    intent.addCategory(Intent.CATEGORY_OPENABLE);
                    if (fileChooserParams != null
                            && fileChooserParams.getMode() == FileChooserParams.MODE_OPEN_MULTIPLE) {
                        intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
                    }
                    startActivityForResult(Intent.createChooser(intent, "사진 선택"), REQ_FILE_CHOOSER);
                    return true;
                } catch (Exception e) {
                    try {
                        Intent fallback = new Intent(Intent.ACTION_GET_CONTENT);
                        fallback.setType("*/*");
                        fallback.addCategory(Intent.CATEGORY_OPENABLE);
                        fallback.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
                        startActivityForResult(Intent.createChooser(fallback, "파일 선택"), REQ_FILE_CHOOSER);
                        return true;
                    } catch (Exception e2) {
                        filePathCallback = null;
                        Toast.makeText(MainActivity.this, "파일을 선택할 수 있는 앱이 없어요", Toast.LENGTH_SHORT).show();
                        return false;
                    }
                }
            }

            @Override
            public boolean onJsAlert(WebView view, String url, String message, final JsResult result) {
                if (isFinishing()) {
                    try { result.cancel(); } catch (Exception ignored) {}
                    return true;
                }
                new AlertDialog.Builder(MainActivity.this, dialogThemeRes())
                        .setTitle("RESCENE")
                        .setMessage(message)
                        .setPositiveButton("확인", new DialogInterface.OnClickListener() {
                            @Override public void onClick(DialogInterface dialog, int which) {
                                try { result.confirm(); } catch (Exception ignored) {}
                            }
                        })
                        .setOnCancelListener(new DialogInterface.OnCancelListener() {
                            @Override public void onCancel(DialogInterface dialog) {
                                try { result.cancel(); } catch (Exception ignored) {}
                            }
                        })
                        .show();
                return true;
            }

            @Override
            public boolean onJsConfirm(WebView view, String url, String message, final JsResult result) {
                if (isFinishing()) {
                    try { result.cancel(); } catch (Exception ignored) {}
                    return true;
                }
                new AlertDialog.Builder(MainActivity.this, dialogThemeRes())
                        .setTitle("RESCENE")
                        .setMessage(message)
                        .setPositiveButton("확인", new DialogInterface.OnClickListener() {
                            @Override public void onClick(DialogInterface dialog, int which) {
                                try { result.confirm(); } catch (Exception ignored) {}
                            }
                        })
                        .setNegativeButton("취소", new DialogInterface.OnClickListener() {
                            @Override public void onClick(DialogInterface dialog, int which) {
                                try { result.cancel(); } catch (Exception ignored) {}
                            }
                        })
                        .setOnCancelListener(new DialogInterface.OnCancelListener() {
                            @Override public void onCancel(DialogInterface dialog) {
                                try { result.cancel(); } catch (Exception ignored) {}
                            }
                        })
                        .show();
                return true;
            }

            @Override
            public boolean onJsPrompt(WebView view, String url, String message, String defaultValue,
                                      final JsPromptResult result) {
                if (isFinishing()) {
                    try { result.cancel(); } catch (Exception ignored) {}
                    return true;
                }
                final EditText input = new EditText(MainActivity.this);
                input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
                input.setSingleLine(false);
                input.setMinLines(1);
                input.setMaxLines(4);
                // v1.1.0 dark dialog: keep typed text readable on the dark Material dialog surface.
                boolean promptDark = AppPrefs.isDarkUi(MainActivity.this);
                input.setTextColor(promptDark ? 0xFFF1F5FF : 0xFF1B2844);
                input.setHintTextColor(promptDark ? 0xFFA8B7D8 : 0xFF53688F);
                input.setText(defaultValue == null ? "" : defaultValue);
                input.setSelection(input.getText().length());
                FrameLayout wrap = new FrameLayout(MainActivity.this);
                int pad = dp(22);
                wrap.setPadding(pad, dp(6), pad, 0);
                wrap.addView(input, new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                new AlertDialog.Builder(MainActivity.this, dialogThemeRes())
                        .setTitle(message == null || message.isEmpty() ? "RESCENE" : message)
                        .setView(wrap)
                        .setPositiveButton("확인", new DialogInterface.OnClickListener() {
                            @Override public void onClick(DialogInterface dialog, int which) {
                                try { result.confirm(input.getText().toString()); } catch (Exception ignored) {}
                            }
                        })
                        .setNegativeButton("취소", new DialogInterface.OnClickListener() {
                            @Override public void onClick(DialogInterface dialog, int which) {
                                try { result.cancel(); } catch (Exception ignored) {}
                            }
                        })
                        .setOnCancelListener(new DialogInterface.OnCancelListener() {
                            @Override public void onCancel(DialogInterface dialog) {
                                try { result.cancel(); } catch (Exception ignored) {}
                            }
                        })
                        .show();
                return true;
            }
        });

        webView.setOnPullListener(new PullableWebView.OnPullListener() {
            @Override
            public void onPull(float pullDp, boolean ready) {
                float frac = Math.min(1f, pullDp / 64f);
                if (pullIndicator.getVisibility() != View.VISIBLE) {
                    pullIndicator.setVisibility(View.VISIBLE);
                    pullSpin.setVisibility(View.GONE);
                    pullArrow.setVisibility(View.VISIBLE);
                }
                pullArrow.setText(ready ? "↑" : "↓");
                pullText.setText(ready ? "놓으면 새로고침" : "당겨서 새로고침");
                pullIndicator.setAlpha(0.25f + 0.75f * frac);
                pullIndicator.setTranslationY(-dp(48) * (1f - frac));
            }

            @Override
            public void onRelease(boolean refresh) {
                if (refresh) startRefresh();
                else hidePullIndicator();
            }
        });
    }

    // ------------------------------------------------------------------ renderer recovery (v1.1.0)

    /**
     * Called from {@link WebViewClient#onRenderProcessGone}: removes and destroys the dead WebView,
     * then builds a fresh one in the same slot of the layout (so the pull indicator, error screen,
     * splash, bell and fullscreen overlay stay untouched) and reloads the last URL.
     */
    private void recreateWebViewAfterCrash(WebView dead) {
        if (dead == null) return;
        String target = (currentUrl != null && !currentUrl.isEmpty()) ? currentUrl : START_URL;
        try { if (customView != null) exitFullscreen(); } catch (Exception ignored) {}
        try {
            ViewGroup parent = (ViewGroup) dead.getParent();
            if (parent != null) parent.removeView(dead);
            dead.stopLoading();
            dead.setWebViewClient(null);
            dead.setWebChromeClient(null);
            dead.setDownloadListener(null);
            dead.destroy();
        } catch (Exception ignored) {}
        if (webView == dead) webView = null;
        try {
            PullableWebView fresh = new PullableWebView(this);
            fresh.setId(R.id.webView);
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
            root.addView(fresh, 0, lp);
            webView = fresh;
            pageLoading = false;
            refreshing = false;
            audioPlaying = false;
            webViewPaused = false;
            failedUrl = null;
            pullIndicator.animate().cancel();
            pullIndicator.setVisibility(View.INVISIBLE);
            errorView.setVisibility(View.GONE);
            offlineView.setVisibility(View.GONE);
            offlineFallbackVisible = false;
            snapshotPageVisible = false;
            snapshotRetryDone = false;
            mainFrameFailed = false;
            lastLoadFromSnapshot = false;
            snapshotStarted = false;
            setupWebView();
            applyTheme(darkTheme, true);
            updateBellVisibility();
            updateRefreshEnabled();
            updateOfflineBanner();
            if (!networkOnline) {
                startOfflineContent();
            } else {
                webView.loadUrl(target);
            }
            Toast.makeText(this, "화면을 다시 불러오고 있어요", Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            // Last resort: restart the activity the old way.
            try { recreate(); } catch (Exception ignored) {}
        }
    }

    // ------------------------------------------------------------------ navigation

    private boolean handleUrl(Uri uri) {
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.US);
        String host = uri.getHost() == null ? "" : uri.getHost().toLowerCase(Locale.US);
        if ("http".equals(scheme) || "https".equals(scheme)) {
            if (host.equals(INTERNAL_HOST) || host.equals("www." + INTERNAL_HOST)) return false;
            openExternal(uri);
            return true;
        }
        switch (scheme) {
            case "about":
            case "data":
            case "blob":
                return false;
            case "javascript":
            case "file":
                return true;
            default:
                openExternal(uri);
                return true;
        }
    }

    private void openExternal(Uri uri) {
        try {
            Intent intent;
            if ("intent".equalsIgnoreCase(uri.getScheme())) {
                intent = Intent.parseUri(uri.toString(), Intent.URI_INTENT_SCHEME);
                intent.addCategory(Intent.CATEGORY_BROWSABLE);
                intent.setComponent(null);
                if (getPackageManager().resolveActivity(intent, 0) == null) {
                    String fallback = intent.getStringExtra("browser_fallback_url");
                    if (fallback != null && (fallback.startsWith("http://") || fallback.startsWith("https://"))) {
                        openExternal(Uri.parse(fallback));
                        return;
                    }
                    String pkg = intent.getPackage();
                    if (pkg != null) {
                        intent = new Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=" + pkg));
                    } else {
                        throw new ActivityNotFoundException("no handler");
                    }
                }
            } else {
                intent = new Intent(Intent.ACTION_VIEW, uri);
            }
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(intent);
        } catch (Exception e) {
            Toast.makeText(this, "외부 앱을 열 수 없어요", Toast.LENGTH_SHORT).show();
        }
    }

    // ------------------------------------------------------------------ photo save / downloads (v1.1.0)

    /**
     * {@link DownloadListener} entry point. Gallery photos use {@code <a download>} with either a
     * https URL (server photos: api/photos/...), a data: URL (compressed local photos) or a blob:
     * URL. Images are saved into Pictures/RESCENE (MediaStore on API 29+ — no permission needed).
     * APKs and other non-image files keep the old behaviour and are handed to the external browser.
     */
    private void handleDownload(final String url, final String userAgent,
                                final String contentDisposition, final String mimetype) {
        if (url == null || url.isEmpty()) return;
        try {
            String lower = url.toLowerCase(Locale.US);
            String mime = mimetype == null ? "" : mimetype.toLowerCase(Locale.US);
            if (lower.startsWith("blob:")) {
                fetchBlobAndSave(url, resolveDownloadName(contentDisposition, null, mime));
                return;
            }
            if (lower.startsWith("data:")) {
                handleDataUri(url, resolveDownloadName(contentDisposition, null, ""));
                return;
            }
            boolean internalPhoto = lower.contains(INTERNAL_HOST) && lower.contains("/api/photos/");
            boolean isImage = mime.startsWith("image/") || looksLikeImageUrl(lower) || internalPhoto
                    || looksLikeImageName(contentDisposition);
            if (!isImage) {
                // APK / documents / unknown files: external browser handles them as before.
                openExternal(Uri.parse(url));
                return;
            }
            if (lower.startsWith("http://") || lower.startsWith("https://")) {
                downloadImageHttp(url, userAgent, resolveDownloadName(contentDisposition, url, mime));
            } else {
                toastOnUi("이 주소의 사진은 저장할 수 없어요");
            }
        } catch (Throwable t) {
            toastOnUi("사진을 저장하지 못했어요");
        }
    }

    private static boolean looksLikeImageUrl(String lowerUrl) {
        String u = lowerUrl;
        int q = u.indexOf('?');
        if (q >= 0) u = u.substring(0, q);
        int h = u.indexOf('#');
        if (h >= 0) u = u.substring(0, h);
        return u.endsWith(".jpg") || u.endsWith(".jpeg") || u.endsWith(".png") || u.endsWith(".webp")
                || u.endsWith(".gif") || u.endsWith(".bmp");
    }

    private static boolean looksLikeImageName(String contentDisposition) {
        if (contentDisposition == null) return false;
        String cd = contentDisposition.toLowerCase(Locale.US);
        return cd.contains(".jpg") || cd.contains(".jpeg") || cd.contains(".png")
                || cd.contains(".webp") || cd.contains(".gif") || cd.contains(".bmp");
    }

    private String resolveDownloadName(String contentDisposition, String url, String mime) {
        String name = null;
        try {
            if (contentDisposition != null && !contentDisposition.isEmpty()) {
                Matcher m = Pattern.compile("filename\\*?\\s*=\\s*(?:UTF-8''|\"?)([^\";]+)",
                        Pattern.CASE_INSENSITIVE).matcher(contentDisposition);
                if (m.find()) {
                    name = Uri.decode(m.group(1));
                }
            }
        } catch (Exception ignored) {}
        if (name == null || name.trim().isEmpty()) {
            try {
                if (url != null && !url.startsWith("data:") && !url.startsWith("blob:")) {
                    String path = Uri.parse(url).getLastPathSegment();
                    if (path != null && !path.isEmpty()) name = Uri.decode(path);
                }
            } catch (Exception ignored) {}
        }
        if (name == null) name = "";
        name = name.replace('\\', '_').replace('/', '_')
                .replaceAll("[\\x00-\\x1F:*?\"<>|]", "_").trim();
        if (name.startsWith(".")) name = "_" + name.substring(1);
        if (name.length() > 80) {
            int dot = name.lastIndexOf('.');
            if (dot > 0 && dot > name.length() - 8) {
                name = name.substring(0, 80 - (name.length() - dot)) + name.substring(dot);
            } else {
                name = name.substring(0, 80);
            }
        }
        if (name.isEmpty() || name.indexOf('.') < 0) {
            String ext = extensionForMime(mime);
            String base = name.isEmpty() ? defaultPhotoBaseName() : name;
            name = base + "." + ext;
        }
        return name;
    }

    private static String defaultPhotoBaseName() {
        return "RESCENE_" + new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date());
    }

    private static String extensionForMime(String mime) {
        if (mime == null) return "jpg";
        String m = mime.toLowerCase(Locale.US);
        if (m.contains("png")) return "png";
        if (m.contains("webp")) return "webp";
        if (m.contains("gif")) return "gif";
        if (m.contains("bmp")) return "bmp";
        return "jpg";
    }

    private static String normalizeImageMime(String mime, byte[] b) {
        if (mime != null) {
            String m = mime.toLowerCase(Locale.US).trim();
            if (m.startsWith("image/")) return m;
        }
        try {
            if (b.length >= 3 && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8) return "image/jpeg";
            if (b.length >= 4 && (b[0] & 0xFF) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G') return "image/png";
            if (b.length >= 3 && b[0] == 'G' && b[1] == 'I' && b[2] == 'F') return "image/gif";
            if (b.length >= 12 && b[0] == 'R' && b[1] == 'I' && b[2] == 'F' && b[3] == 'F') return "image/webp";
        } catch (Exception ignored) {}
        return "image/jpeg";
    }

    private static String finalizeImageName(String preferredName, String mime) {
        String name = preferredName == null ? "" : preferredName
                .replace('\\', '_').replace('/', '_')
                .replaceAll("[\\x00-\\x1F:*?\"<>|]", "_").trim();
        if (name.isEmpty()) name = defaultPhotoBaseName();
        String ext = extensionForMime(mime);
        int dot = name.lastIndexOf('.');
        String base = dot > 0 ? name.substring(0, dot) : name;
        String have = dot > 0 ? name.substring(dot + 1).toLowerCase(Locale.US) : "";
        String outExt;
        if ("jpg".equals(ext) && ("jpg".equals(have) || "jpeg".equals(have))) outExt = have;
        else if (ext.equals(have)) outExt = have;
        else outExt = ext;
        if (base.isEmpty()) base = defaultPhotoBaseName();
        if (base.length() > 60) base = base.substring(0, 60);
        return base + "." + outExt;
    }

    /** Blob URLs only exist inside the page: read the blob with FileReader and hand back a data: URL. */
    private void fetchBlobAndSave(final String blobUrl, final String name) {
        if (webView == null) return;
        try {
            String js = "(function(){try{var u=" + JSONObject.quote(blobUrl) + ";"
                    + "fetch(u).then(function(r){return r.blob();}).then(function(b){"
                    + "var fr=new FileReader();"
                    + "fr.onload=function(){try{window.ResceneDownload&&window.ResceneDownload.onBlobData(String(fr.result||''),"
                    + JSONObject.quote(name == null ? "" : name) + ");}catch(e){}};"
                    + "fr.readAsDataURL(b);}).catch(function(){});}catch(e){}})();";
            webView.evaluateJavascript(js, null);
        } catch (Exception e) {
            toastOnUi("사진을 저장하지 못했어요");
        }
    }

    /** JS bridge for the blob: → data: round trip. */
    private class DownloadBridge {
        @JavascriptInterface
        public void onBlobData(final String dataUrl, final String name) {
            if (dataUrl == null || !dataUrl.startsWith("data:")) return;
            handleDataUri(dataUrl, name);
        }
    }

    private void handleDataUri(final String dataUri, final String preferredName) {
        if (dataUri == null || !dataUri.startsWith("data:")) return;
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    int comma = dataUri.indexOf(',');
                    if (comma < 0) {
                        toastOnUi("사진을 저장하지 못했어요");
                        return;
                    }
                    String header = dataUri.substring(5, comma);
                    String payload = dataUri.substring(comma + 1);
                    String mime = "";
                    String[] parts = header.split(";");
                    if (parts.length > 0 && parts[0].contains("/")) mime = parts[0].trim();
                    boolean base64 = header.toLowerCase(Locale.US).contains(";base64");
                    byte[] bytes;
                    if (base64) {
                        bytes = Base64.decode(payload, Base64.DEFAULT);
                    } else {
                        bytes = Uri.decode(payload).getBytes(StandardCharsets.UTF_8);
                    }
                    if (bytes == null || bytes.length == 0) {
                        toastOnUi("사진을 저장하지 못했어요");
                        return;
                    }
                    String finalMime = normalizeImageMime(mime, bytes);
                    String name = finalizeImageName(preferredName, finalMime);
                    saveImageBytes(bytes, finalMime, name);
                } catch (Throwable t) {
                    toastOnUi("사진을 저장하지 못했어요");
                }
            }
        }, "rescene-save-data").start();
    }

    private void downloadImageHttp(final String url, final String userAgent, final String name) {
        String c;
        try { c = CookieManager.getInstance().getCookie(url); } catch (Exception e) { c = null; }
        final String cookie = c;
        new Thread(new Runnable() {
            @Override
            public void run() {
                HttpURLConnection conn = null;
                InputStream in = null;
                try {
                    conn = (HttpURLConnection) new URL(url).openConnection();
                    conn.setConnectTimeout(HttpFetcher.DEFAULT_TIMEOUT_MS);
                    conn.setReadTimeout(HttpFetcher.DEFAULT_TIMEOUT_MS);
                    conn.setInstanceFollowRedirects(true);
                    conn.setRequestMethod("GET");
                    conn.setRequestProperty("User-Agent", (userAgent != null && !userAgent.isEmpty())
                            ? userAgent : "Mozilla/5.0 (Linux; Android) RESCENE-App/1.2.3");
                    conn.setRequestProperty("Accept", "image/*,*/*;q=0.8");
                    conn.setRequestProperty("Accept-Encoding", "gzip");
                    if (cookie != null && !cookie.isEmpty()) conn.setRequestProperty("Cookie", cookie);
                    int code = conn.getResponseCode();
                    if (code < 200 || code >= 300) throw new IOException("HTTP " + code);
                    in = HttpFetcher.maybeGunzip(conn.getInputStream(), conn.getContentEncoding());
                    byte[] bytes = HttpFetcher.readAll(in, 30 * 1024 * 1024);
                    if (bytes.length == 0) throw new IOException("empty");
                    String ct = conn.getContentType();
                    String mime = normalizeImageMime(ct == null ? "" : ct.split(";")[0].trim(), bytes);
                    saveImageBytes(bytes, mime, finalizeImageName(name, mime));
                } catch (Throwable t) {
                    toastOnUi("사진을 저장하지 못했어요");
                } finally {
                    if (in != null) try { in.close(); } catch (IOException ignored) {}
                    if (conn != null) conn.disconnect();
                }
            }
        }, "rescene-save-http").start();
    }

    /** Runs on a background thread; writes the bytes into the phone gallery and shows a toast. */
    private void saveImageBytes(byte[] bytes, String mime, String fileName) {
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                ContentValues v = new ContentValues();
                v.put(MediaStore.Images.Media.DISPLAY_NAME, fileName);
                v.put(MediaStore.Images.Media.MIME_TYPE, mime);
                v.put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/RESCENE");
                v.put(MediaStore.Images.Media.IS_PENDING, 1);
                Uri uri = getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v);
                if (uri == null) throw new IOException("MediaStore insert failed");
                OutputStream os = null;
                try {
                    os = getContentResolver().openOutputStream(uri);
                    if (os == null) throw new IOException("openOutputStream failed");
                    os.write(bytes);
                    os.flush();
                } catch (Exception e) {
                    try { getContentResolver().delete(uri, null, null); } catch (Exception ignored) {}
                    throw e;
                } finally {
                    if (os != null) try { os.close(); } catch (IOException ignored) {}
                }
                ContentValues done = new ContentValues();
                done.put(MediaStore.Images.Media.IS_PENDING, 0);
                getContentResolver().update(uri, done, null, null);
                toastOnUi("갤러리에 저장됐어요!");
                return;
            }
            // API 24~28: public Pictures/RESCENE when WRITE_EXTERNAL_STORAGE is granted,
            // otherwise the app's own Pictures folder (no permission needed, always safe).
            File dir;
            boolean inGallery = false;
            if (checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED) {
                dir = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), "RESCENE");
                inGallery = true;
            } else {
                File base = getExternalFilesDir(Environment.DIRECTORY_PICTURES);
                if (base == null) base = getFilesDir();
                dir = new File(base, "RESCENE");
            }
            if (!dir.exists() && !dir.mkdirs()) throw new IOException("mkdirs failed");
            File outFile = new File(dir, fileName);
            int suffix = 1;
            while (outFile.exists() && suffix <= 50) {
                int dot = fileName.lastIndexOf('.');
                String stem = dot > 0 ? fileName.substring(0, dot) : fileName;
                String ext = dot > 0 ? fileName.substring(dot) : "";
                outFile = new File(dir, stem + "_" + suffix + ext);
                suffix++;
            }
            FileOutputStream fos = null;
            try {
                fos = new FileOutputStream(outFile);
                fos.write(bytes);
                fos.flush();
            } finally {
                if (fos != null) try { fos.close(); } catch (IOException ignored) {}
            }
            if (inGallery) {
                try {
                    MediaScannerConnection.scanFile(getApplicationContext(),
                            new String[]{outFile.getAbsolutePath()}, new String[]{mime}, null);
                } catch (Exception ignored) {}
                toastOnUi("갤러리에 저장됐어요!");
            } else {
                toastOnUi("사진을 앱 저장공간에 저장했어요");
            }
        } catch (Throwable t) {
            toastOnUi("사진을 저장하지 못했어요");
        }
    }

    private void toastOnUi(final String msg) {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                try {
                    if (!isFinishing()) Toast.makeText(MainActivity.this, msg, Toast.LENGTH_SHORT).show();
                } catch (Exception ignored) {}
            }
        });
    }

    // ------------------------------------------------------------------ refresh / error / splash

    private void startRefresh() {
        if (refreshing) return;
        if (!networkOnline || snapshotPageVisible || offlineFallbackVisible) {
            // v1.2.1/v1.2.2: offline pull-to-refresh → re-check connectivity / reconnect instead of
            // reloading (WebView cache is empty because of no-store, and a snapshot page must not
            // be reloaded as if it were a live page).
            onReconnectClicked();
            return;
        }
        refreshing = true;
        pullIndicator.setVisibility(View.VISIBLE);
        pullIndicator.setAlpha(1f);
        pullIndicator.setTranslationY(0);
        pullArrow.setVisibility(View.GONE);
        pullSpin.setVisibility(View.VISIBLE);
        pullText.setText("새로고침 중…");
        webView.setRefreshEnabled(false);
        webView.reload();
    }

    private void endRefresh() {
        if (!refreshing) return;
        refreshing = false;
        hidePullIndicator();
    }

    private void hidePullIndicator() {
        if (pullIndicator.getVisibility() != View.VISIBLE) return;
        pullIndicator.animate().cancel();
        pullIndicator.animate()
                .translationY(-dp(60))
                .alpha(0f)
                .setDuration(160)
                .withEndAction(new Runnable() {
                    @Override
                    public void run() {
                        if (!refreshing) {
                            pullIndicator.setVisibility(View.INVISIBLE);
                        }
                    }
                })
                .start();
    }

    /** v1.1.0: forces the pull-to-refresh pill hidden at once (used on error/stop states). */
    private void forceHidePullIndicator() {
        try {
            pullIndicator.animate().cancel();
            pullIndicator.setVisibility(View.INVISIBLE);
            pullSpin.setVisibility(View.GONE);
            pullArrow.setVisibility(View.VISIBLE);
            pullIndicator.setAlpha(1f);
            pullIndicator.setTranslationY(0f);
        } catch (Exception ignored) {}
    }

    private void showError(String url, int code) {
        failedUrl = url;
        pageLoading = false;
        refreshing = false;
        // v1.1.0 fix: the pull-to-refresh spinner used to stay stuck forever when the reload failed.
        hidePullIndicator();
        forceHidePullIndicator();
        progressBar.setVisibility(View.GONE);
        hideSplash();
        errorView.setVisibility(View.VISIBLE);
        if (code == -11) {
            errorTitle.setText("보안 연결에 실패했어요");
            errorMessage.setText("연결이 안전하지 않거나 인증서를 확인할 수 없어요.\n잠시 후 다시 시도해 주세요.");
        } else {
            errorTitle.setText("인터넷에 연결할 수 없어요");
            errorMessage.setText("Wi-Fi 또는 모바일 데이터 연결을 확인한 뒤\n다시 시도해 주세요.");
        }
        String host = "";
        try { host = Uri.parse(url).getHost(); } catch (Exception ignored) {}
        errorDetail.setText((host != null && !host.isEmpty() ? host + " · " : "") + errorReason(code));
        updateBellVisibility();
        updateRefreshEnabled();
    }

    private void hideError() {
        if (errorView.getVisibility() != View.VISIBLE) return;
        errorView.setVisibility(View.GONE);
        failedUrl = null;
        updateBellVisibility();
        updateRefreshEnabled();
    }

    // ------------------------------------------------------------------ offline mode (v1.2.0 · v1.2.1 snapshot)

    /** True when Android reports an active network with internet capability. */
    private boolean isNetworkAvailable() {
        try {
            ConnectivityManager cm = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) return true;
            Network n = cm.getActiveNetwork();
            if (n == null) return false;
            NetworkCapabilities caps = cm.getNetworkCapabilities(n);
            return caps != null && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET);
        } catch (Exception e) {
            return true;
        }
    }

    /** Online → LOAD_DEFAULT (fresh from server); offline → LOAD_CACHE_ELSE_NETWORK (last cache). */
    private void applyCacheMode(boolean online) {
        if (webView == null) return;
        try {
            WebSettings s = webView.getSettings();
            s.setCacheMode(online ? WebSettings.LOAD_DEFAULT : WebSettings.LOAD_CACHE_ELSE_NETWORK);
        } catch (Exception ignored) {}
    }

    private void registerNetworkMonitor() {
        networkOnline = isNetworkAvailable();
        applyCacheMode(networkOnline);
        try {
            ConnectivityManager cm = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) return;
            networkCallback = new ConnectivityManager.NetworkCallback() {
                @Override public void onAvailable(Network network) { postNetworkState(); }
                @Override public void onLost(Network network) { postNetworkState(); }
                @Override public void onCapabilitiesChanged(Network network, NetworkCapabilities caps) { postNetworkState(); }
            };
            cm.registerDefaultNetworkCallback(networkCallback);
        } catch (Exception ignored) {}
    }

    private void unregisterNetworkMonitor() {
        if (networkCallback == null) return;
        try {
            ConnectivityManager cm = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm != null) cm.unregisterNetworkCallback(networkCallback);
        } catch (Exception ignored) {}
        networkCallback = null;
    }

    /** Re-reads real connectivity on the main thread and reacts to a change. */
    private void postNetworkState() {
        handler.post(new Runnable() {
            @Override public void run() {
                if (isFinishing()) return;
                if (Build.VERSION.SDK_INT >= 17 && isDestroyed()) return;
                boolean online = isNetworkAvailable();
                if (online == networkOnline) {
                    updateOfflineBanner();
                    return;
                }
                onNetworkStateChanged(online);
            }
        });
    }

    private void syncNetworkState() {
        handler.post(new Runnable() {
            @Override public void run() {
                if (isFinishing()) return;
                if (Build.VERSION.SDK_INT >= 17 && isDestroyed()) return;
                boolean online = isNetworkAvailable();
                if (online != networkOnline) onNetworkStateChanged(online);
                else updateOfflineBanner();
            }
        });
    }

    private void onNetworkStateChanged(boolean online) {
        boolean was = networkOnline;
        networkOnline = online;
        if (!online) {
            // v1.2.1: offline = offline evidence as well → banner shows from now on, even over a live page.
            applyCacheMode(false);
            offlineEvidence = true;
            updateOfflineBanner();
            return;
        }
        applyCacheMode(true);
        // v1.2.3: the phone is back online → clear any stale widget "오프라인" tag / refresh it.
        try { WidgetUpdater.refreshIfStaleAsync(this); } catch (Exception ignored) {}
        boolean recovering = offlineFallbackVisible || snapshotPageVisible || offlineEvidence
                || errorView.getVisibility() == View.VISIBLE;
        if (!recovering) {
            updateOfflineBanner();
            return;
        }
        reloadFromNetwork();
        if (was || recovering) {
            try { Toast.makeText(MainActivity.this, "다시 연결됐어요", Toast.LENGTH_SHORT).show(); } catch (Exception ignored) {}
        }
    }

    /**
     * v1.2.2: Main-frame load failure. Chromium's own error page (웹페이지를 사용할 수 없음 /
     * ERR_INTERNET_DISCONNECTED) must never stay on screen: the WebView is hidden at once, the
     * offline banner is turned on from the failure itself, then we retry ONCE by injecting the
     * saved HTML (filesDir/offline_page.html) with loadDataWithBaseURL — a local load with no
     * network request at all, so Chromium cannot produce an error page for it. Without a snapshot
     * → the native dark-purple offline schedule screen.
     */
    private void handleMainFrameError(String url, int code) {
        if (isFinishing()) return;
        if (url == null || url.startsWith("about:") || url.startsWith("data:")) return;
        // SSL problems keep the dedicated security message.
        if (code == WebViewClient.ERROR_FAILED_SSL_HANDSHAKE) {
            offlineEvidence = false;
            if (webView != null) {
                try { webView.setVisibility(View.VISIBLE); } catch (Exception ignored) {}
            }
            showError(url, code);
            return;
        }
        if (lastLoadFromSnapshot) {
            // v1.2.2: a local loadDataWithBaseURL snapshot is already in flight — a late error
            // from the online navigation must not cancel it. Stay hidden and wait for it.
            mainFrameFailed = true;
            if (webView != null) {
                try { webView.setVisibility(View.INVISIBLE); } catch (Exception ignored) {}
            }
            offlineEvidence = true;
            updateOfflineBanner();
            updateRefreshEnabled();
            return;
        }
        mainFrameFailed = true;
        pageLoading = false;
        refreshing = false;
        hidePullIndicator();
        forceHidePullIndicator();
        progressBar.setVisibility(View.GONE);
        hideSplash();

        // Hide the WebView synchronously so Chromium's error page is never visible for a frame.
        if (webView != null) {
            try { webView.setVisibility(View.INVISIBLE); } catch (Exception ignored) {}
        }
        hideError();

        // A real failed load is offline evidence regardless of what ConnectivityManager says
        // (Wi-Fi without internet, or a NetworkCallback that has not arrived yet).
        offlineEvidence = true;
        if (!isNetworkAvailable()) networkOnline = false;
        updateOfflineBanner();
        updateRefreshEnabled();

        String savedUrl = snapshotUrl;
        String html = OfflinePageStore.read(getFilesDir());
        if (OfflineLogic.canServeSnapshot(html != null, savedUrl, snapshotRetryDone)) {
            snapshotRetryDone = true;
            if (loadOfflineSnapshot(savedUrl, html)) return;
        }
        lastLoadFromSnapshot = false;
        snapshotStarted = false;
        showOfflineFallback();
    }

    /**
     * v1.2.2: offline start / "다시 연결" while offline — inject the saved HTML snapshot when we
     * have one (loadDataWithBaseURL, zero network requests), otherwise the native offline schedule
     * fallback screen immediately.
     */
    private void startOfflineContent() {
        if (webView == null) return;
        offlineEvidence = true;
        applyCacheMode(false);
        hideError();
        String savedUrl = snapshotUrl;
        String html = OfflinePageStore.read(getFilesDir());
        if (OfflineLogic.canServeSnapshot(html != null, savedUrl, false)) {
            snapshotRetryDone = false;
            if (loadOfflineSnapshot(savedUrl, html)) return;
        }
        showOfflineFallback();
    }

    /**
     * v1.2.2: injects the saved HTML snapshot straight into the WebView with
     * {@code loadDataWithBaseURL}. The WebView makes zero network requests for the main frame, so
     * Chromium's {@code ERR_INTERNET_DISCONNECTED} page can never be produced. baseUrl and
     * historyUrl are the real site URL (snapshotUrl), so origin / localStorage / relative paths /
     * back history behave exactly like the live site. The WebView stays INVISIBLE until the
     * snapshot's onPageFinished passes the error-page guards.
     */
    private boolean loadOfflineSnapshot(String savedUrl, String html) {
        if (webView == null || savedUrl == null || html == null || html.isEmpty()) return false;
        lastLoadFromSnapshot = true;
        snapshotStarted = false;
        // Keep the failure flag until the snapshot's own onPageStarted arrives, so a leftover
        // onPageFinished from the failed online navigation can never be treated as success.
        mainFrameFailed = true;
        currentUrl = savedUrl;
        try {
            webView.setVisibility(View.INVISIBLE);
            webView.loadDataWithBaseURL(savedUrl, html, "text/html", "UTF-8", savedUrl);
        } catch (Exception e) {
            lastLoadFromSnapshot = false;
            snapshotStarted = false;
            return false;
        }
        handler.removeCallbacks(snapshotWatchdog);
        handler.postDelayed(snapshotWatchdog, SNAPSHOT_LOAD_TIMEOUT_MS);
        updateOfflineBanner();
        updateRefreshEnabled();
        return true;
    }

    /** v1.2.2: if the local snapshot never finishes, show the native offline schedule screen. */
    private static final long SNAPSHOT_LOAD_TIMEOUT_MS = 3500L;
    private final Runnable snapshotWatchdog = new Runnable() {
        @Override public void run() {
            if (isFinishing()) return;
            if (lastLoadFromSnapshot) {
                lastLoadFromSnapshot = false;
                snapshotStarted = false;
                showOfflineFallback();
            }
        }
    };

    private String pageTitle(WebView view) {
        try { return view != null ? view.getTitle() : null; } catch (Exception e) { return null; }
    }

    /**
     * v1.2.2 guard: an error-page sign was found on the finished page. Never make the WebView
     * visible; hide it immediately, keep the offline banner on, then inject the saved snapshot
     * (if this failure has not retried it yet) or show the native offline schedule screen.
     */
    private void onErrorPageDetected() {
        if (isFinishing()) return;
        if (webView != null) {
            try { webView.setVisibility(View.INVISIBLE); } catch (Exception ignored) {}
        }
        if (lastLoadFromSnapshot) {
            // v1.2.2: a local loadDataWithBaseURL snapshot is still in flight — this error report
            // belongs to the failed online navigation, not to the snapshot. Keep the WebView
            // hidden and the banner on; the snapshot's own finish (or the watchdog) settles it.
            mainFrameFailed = true;
            offlineEvidence = true;
            updateOfflineBanner();
            updateRefreshEnabled();
            return;
        }
        handler.removeCallbacks(snapshotWatchdog);
        pageLoading = false;
        refreshing = false;
        hidePullIndicator();
        forceHidePullIndicator();
        progressBar.setVisibility(View.GONE);
        hideSplash();
        snapshotStarted = false;
        mainFrameFailed = true;
        snapshotPageVisible = false;
        offlineEvidence = true;
        if (!isNetworkAvailable()) networkOnline = false;
        updateOfflineBanner();
        String savedUrl = snapshotUrl;
        String html = OfflinePageStore.read(getFilesDir());
        if (OfflineLogic.canServeSnapshot(html != null, savedUrl, snapshotRetryDone)) {
            snapshotRetryDone = true;
            if (loadOfflineSnapshot(savedUrl, html)) return;
        }
        showOfflineFallback();
    }

    /** v1.2.2: the finished page passed every guard — reveal it and update the offline state. */
    private void finalizePageSuccess(WebView view, String url, boolean snapshotNav) {
        handler.removeCallbacks(snapshotWatchdog);
        lastLoadFromSnapshot = false;
        snapshotStarted = false;
        mainFrameFailed = false;
        hideSplash();
        evaluateTheme(view);
        injectAudioObserver(view);

        if (snapshotNav || (isInternalUrl(url) && !networkOnline)) {
            // v1.2.2: the saved offline HTML (loadDataWithBaseURL) is rendered → show it + banner.
            // While ConnectivityManager says offline we never treat an internal URL as a live page.
            hideOfflineFallbackUi();
            snapshotPageVisible = true;
            offlineEvidence = true;
            snapshotRetryDone = false;   // a further failed link tap may retry the snapshot again
            if (webView != null) webView.setVisibility(View.VISIBLE);
            updateBellVisibility();
            updateRefreshEnabled();
            updateOfflineBanner();
            if (pendingCalendarTab) {
                pendingCalendarTab = false;
                showCalendarTab(view);
            }
            return;
        }

        if (isInternalUrl(url)) {
            // A real page from the live site.
            snapshotPageVisible = false;
            offlineEvidence = false;
            snapshotRetryDone = false;
            hideError();
            hideOfflineFallbackUi();
            if (webView != null) webView.setVisibility(View.VISIBLE);
            updateBellVisibility();
            updateRefreshEnabled();
            updateOfflineBanner();
            saveOfflineSnapshotAsync(url);
            // v1.2.3: a live page from the site proves the device is online → clear a stale
            // widget offline flag at once and refresh the widget snapshot when it is old.
            try { WidgetUpdater.onLivePageLoaded(this); } catch (Exception ignored) {}
            if (pendingCalendarTab) {
                pendingCalendarTab = false;
                showCalendarTab(view);
            }
        } else {
            // about:blank / data: — never disturb the offline overlays.
            if (!offlineFallbackVisible && errorView.getVisibility() != View.VISIBLE
                    && !snapshotPageVisible && webView != null
                    && webView.getVisibility() != View.VISIBLE) {
                try { webView.setVisibility(View.VISIBLE); } catch (Exception ignored) {}
            }
            updateBellVisibility();
            updateRefreshEnabled();
            updateOfflineBanner();
        }
    }

    /** Native dark-purple offline screen: saved today + upcoming schedule and a reconnect button. */
    private void showOfflineFallback() {
        handler.removeCallbacks(snapshotWatchdog);
        lastLoadFromSnapshot = false;
        snapshotStarted = false;
        failedUrl = currentUrl != null ? currentUrl : START_URL;
        pageLoading = false;
        refreshing = false;
        hidePullIndicator();
        forceHidePullIndicator();
        progressBar.setVisibility(View.GONE);
        hideSplash();
        errorView.setVisibility(View.GONE);
        if (webView != null) {
            try { webView.setVisibility(View.INVISIBLE); } catch (Exception ignored) {}
        }
        snapshotPageVisible = false;
        offlineEvidence = true;
        populateOfflineView();
        offlineFallbackVisible = true;
        offlineView.setVisibility(View.VISIBLE);
        updateBellVisibility();
        updateRefreshEnabled();
        updateOfflineBanner();
    }

    /** Hides the native fallback screen (does not touch the offline flags or the banner). */
    private void hideOfflineFallbackUi() {
        boolean wasVisible = offlineView != null && offlineView.getVisibility() == View.VISIBLE;
        if (wasVisible) {
            offlineView.setVisibility(View.GONE);
        }
        offlineFallbackVisible = false;
        if (wasVisible) updateBellVisibility();
    }

    private void populateOfflineView() {
        try {
            WidgetData.Model m = WidgetUpdater.loadOfflineModel(this);
            offlineDate.setText(m.dateLabel.isEmpty() ? "저장된 리센느 일정" : (m.dateLabel + " · 저장된 리센느 일정"));
            offlineTodayText.setText(m.todayText);
            TextView[] rows = {offlineRow1, offlineRow2, offlineRow3};
            for (int i = 0; i < rows.length; i++) {
                if (i < m.rows.size()) {
                    WidgetData.Row r = m.rows.get(i);
                    rows[i].setText(r.dday + " · " + r.date + "  " + r.title);
                    rows[i].setVisibility(View.VISIBLE);
                } else if (i == 0) {
                    rows[i].setText("다가오는 일정이 없어요");
                    rows[i].setVisibility(View.VISIBLE);
                } else {
                    rows[i].setVisibility(View.GONE);
                }
            }
            String up = m.updatedLabel;
            offlineUpdated.setText(up == null || up.isEmpty()
                    ? "앱에 기본 저장된 일정 · 연결되면 최신 일정으로 업데이트돼요"
                    : up + " · 마지막으로 저장된 일정");
        } catch (Throwable ignored) {}
    }

    /** Banner (v1.2.1): shown on offline evidence or offline content, never under the splash/fullscreen. */
    private void updateOfflineBanner() {
        if (offlineBanner == null) return;
        boolean splashVisible = splashView != null && splashView.getVisibility() == View.VISIBLE;
        boolean show = OfflineLogic.shouldShowOfflineBanner(networkOnline, offlineEvidence,
                snapshotPageVisible, offlineFallbackVisible, splashVisible, customView != null);
        try {
            offlineBanner.setVisibility(show ? View.VISIBLE : View.GONE);
        } catch (Exception ignored) {}
        applyWebViewTopInset(show ? dp(OFFLINE_BANNER_DP) : 0);
        if (show) {
            // The banner may include a status-bar inset (fitsSystemWindows) → match its real height.
            offlineBanner.post(new Runnable() {
                @Override public void run() {
                    try {
                        if (offlineBanner != null && offlineBanner.getVisibility() == View.VISIBLE) {
                            int h = offlineBanner.getHeight();
                            if (h > 0) applyWebViewTopInset(h);
                        }
                    } catch (Exception ignored) {}
                }
            });
        }
    }

    /** Keeps the WebView just under the native offline banner (banner never covers the site header). */
    private void applyWebViewTopInset(int px) {
        if (webView == null) return;
        try {
            ViewGroup.LayoutParams lp = webView.getLayoutParams();
            if (lp instanceof FrameLayout.LayoutParams) {
                FrameLayout.LayoutParams flp = (FrameLayout.LayoutParams) lp;
                if (flp.topMargin != px) {
                    flp.topMargin = px;
                    webView.setLayoutParams(flp);
                }
            }
        } catch (Exception ignored) {}
    }

    /** Banner "↻ 다시 연결" / offline screen "다시 연결" button. */
    private void onReconnectClicked() {
        boolean online = isNetworkAvailable();
        if (!online) {
            networkOnline = false;
            offlineEvidence = true;
            updateOfflineBanner();
            Toast.makeText(this, "아직 오프라인 상태예요 · 연결된 뒤 다시 눌러 주세요", Toast.LENGTH_SHORT).show();
            return;
        }
        networkOnline = true;
        reloadFromNetwork();
    }

    /**
     * Fresh load from the server (online mode). Offline overlays stay on screen until the real
     * page is ready; the WebView stays hidden while reloading from an offline screen, so the
     * Chromium error page can never flash.
     */
    private void reloadFromNetwork() {
        snapshotRetryDone = false;
        lastLoadFromSnapshot = false;
        snapshotStarted = false;
        mainFrameFailed = false;
        applyCacheMode(true);
        hideError();
        progressBar.setVisibility(View.VISIBLE);
        progressBar.setProgress(0);
        updateOfflineBanner();
        String target = (currentUrl != null && currentUrl.startsWith("https://" + INTERNAL_HOST))
                ? currentUrl : START_URL;
        try { webView.loadUrl(target); } catch (Exception ignored) {}
    }

    /**
     * v1.2.1: after a real online page finishes, store its HTML in filesDir/offline_page.html so
     * the next offline start can show the actual site instead of Chromium's error page (the server
     * sends Cache-Control: no-store, so WebView's own cache never keeps it).
     */
    private void saveOfflineSnapshotAsync(final String pageUrl) {
        try {
            if (!OfflineLogic.isCacheablePageUrl(pageUrl, INTERNAL_HOST)) return;
            if (snapshotSaving) return;
            final long now = System.currentTimeMillis();
            final long savedAt = prefs.getLong(AppPrefs.KEY_OFFLINE_PAGE_SAVED_AT, 0L);
            if (!OfflineLogic.shouldRefreshSnapshot(OfflinePageStore.hasSavedPage(getFilesDir()), snapshotUrl,
                    savedAt, pageUrl, now, OfflineLogic.SNAPSHOT_MAX_AGE_MS)) {
                return;
            }
            snapshotSaving = true;
            String ck = null;
            try { ck = CookieManager.getInstance().getCookie(pageUrl); } catch (Exception ignored) {}
            final String cookie = ck;
            new Thread(new Runnable() {
                @Override public void run() {
                    try {
                        byte[] bytes = HttpFetcher.getBytes(pageUrl, HttpFetcher.DEFAULT_TIMEOUT_MS,
                                HttpFetcher.DEFAULT_TIMEOUT_MS, "text/html,*/*;q=0.8", cookie);
                        String html = new String(bytes, StandardCharsets.UTF_8);
                        if (!OfflineLogic.looksLikeHtmlDocument(html)) return;
                        if (!OfflinePageStore.save(getFilesDir(), html)) return;
                        snapshotUrl = pageUrl;
                        prefs.edit()
                                .putString(AppPrefs.KEY_OFFLINE_PAGE_URL, pageUrl)
                                .putLong(AppPrefs.KEY_OFFLINE_PAGE_SAVED_AT, System.currentTimeMillis())
                                .apply();
                    } catch (Throwable ignored) {
                    } finally {
                        snapshotSaving = false;
                    }
                }
            }, "rescene-offline-snapshot").start();
        } catch (Throwable ignored) {}
    }

    /** True when the URL belongs to the site host (https). */
    private static boolean isInternalUrl(String url) {
        if (url == null) return false;
        String u = url.toLowerCase(Locale.US);
        return u.startsWith("https://" + INTERNAL_HOST + "/") || u.equals("https://" + INTERNAL_HOST)
                || u.startsWith("https://www." + INTERNAL_HOST + "/") || u.equals("https://www." + INTERNAL_HOST);
    }

    /** Runs the site's showTab('calendar') after the page is ready (widget card tap). */
    private void showCalendarTab(WebView view) {
        try { view.evaluateJavascript(CALENDAR_TAB_JS, null); } catch (Exception ignored) {}
    }

    private String errorReason(int code) {
        switch (code) {
            case WebViewClient.ERROR_HOST_LOOKUP: return "주소를 찾을 수 없어요 (DNS)";
            case WebViewClient.ERROR_CONNECT: return "서버에 연결하지 못했어요";
            case WebViewClient.ERROR_TIMEOUT: return "응답 시간이 초과됐어요";
            case WebViewClient.ERROR_IO: return "데이터를 받지 못했어요";
            case WebViewClient.ERROR_FAILED_SSL_HANDSHAKE: return "보안 연결에 실패했어요";
            default: return "네트워크 오류 (" + code + ")";
        }
    }

    private void hideSplash() {
        if (splashView == null || splashView.getVisibility() != View.VISIBLE) return;
        splashView.animate()
                .alpha(0f)
                .setDuration(220)
                .withEndAction(new Runnable() {
                    @Override
                    public void run() {
                        splashView.setVisibility(View.GONE);
                        splashView.setAlpha(1f);
                        updateBellVisibility();
                        updateRefreshEnabled();
                    }
                })
                .start();
    }

    private void updateRefreshEnabled() {
        if (webView == null) return;
        boolean enabled = !pageLoading
                && errorView.getVisibility() != View.VISIBLE
                && (offlineView == null || offlineView.getVisibility() != View.VISIBLE)
                && splashView.getVisibility() != View.VISIBLE
                && customView == null;
        webView.setRefreshEnabled(enabled);
    }

    private void updateBellVisibility() {
        if (bellHandle == null) return;
        boolean show = errorView.getVisibility() != View.VISIBLE
                && (offlineView == null || offlineView.getVisibility() != View.VISIBLE)
                && splashView.getVisibility() != View.VISIBLE
                && customView == null;
        bellHandle.setVisibility(show ? View.VISIBLE : View.INVISIBLE);
        updateOfflineBanner();
    }

    // ------------------------------------------------------------------ listeners

    private void setupListeners() {
        btnRetry.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                haptic(v, HapticFeedbackConstants.VIRTUAL_KEY);
                String target = failedUrl != null ? failedUrl : START_URL;
                hideError();
                mainFrameFailed = false;
                lastLoadFromSnapshot = false;
                snapshotStarted = false;
                progressBar.setVisibility(View.VISIBLE);
                progressBar.setProgress(0);
                webView.loadUrl(target);
            }
        });
        errorView.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {}
        });
        // v1.2.0: offline banner + offline screen reconnect buttons
        offlineRetryBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                haptic(v, HapticFeedbackConstants.VIRTUAL_KEY);
                onReconnectClicked();
            }
        });
        offlineBannerRetry.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                haptic(v, HapticFeedbackConstants.VIRTUAL_KEY);
                onReconnectClicked();
            }
        });
        offlineView.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {}
        });
    }

    private void setupBell() {
        int screenH = getResources().getDisplayMetrics().heightPixels;
        final FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) bellHandle.getLayoutParams();
        int savedTop = prefs.getInt(AppPrefs.KEY_BELL_Y, -1);
        int top = savedTop >= 0 ? savedTop : Math.round(screenH * 0.34f);
        lp.topMargin = clamp(top, dp(8), Math.max(dp(8), screenH - dp(96)));
        bellHandle.setLayoutParams(lp);

        final int slop = ViewConfiguration.get(this).getScaledTouchSlop();
        bellHandle.setOnTouchListener(new View.OnTouchListener() {
            float downRawY;
            boolean moved;

            @Override
            public boolean onTouch(View v, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        downRawY = e.getRawY();
                        moved = false;
                        bellHandle.animate().alpha(1f).setDuration(80).start();
                        return true;
                    case MotionEvent.ACTION_MOVE: {
                        float dy = e.getRawY() - downRawY;
                        if (!moved && Math.abs(dy) > slop) moved = true;
                        if (moved) {
                            int maxTop = Math.max(dp(8), root.getHeight() - bellHandle.getHeight() - dp(16));
                            int newTop = clamp(lp.topMargin + Math.round(dy), dp(8), maxTop);
                            lp.topMargin = newTop;
                            bellHandle.setLayoutParams(lp);
                        }
                        return true;
                    }
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        bellHandle.animate().alpha(0.62f).setDuration(140).start();
                        if (!moved && e.getActionMasked() == MotionEvent.ACTION_UP) {
                            haptic(bellHandle, HapticFeedbackConstants.KEYBOARD_TAP);
                            showNotificationSettings();
                        } else if (moved) {
                            prefs.edit().putInt(AppPrefs.KEY_BELL_Y, lp.topMargin).apply();
                        }
                        return true;
                    default:
                        return false;
                }
            }
        });
    }

    // ------------------------------------------------------------------ theme

    private class ThemeBridge {
        @JavascriptInterface
        public void setTheme(final String theme) {
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    if (!isFinishing()) applyTheme("dark".equals(theme), false);
                }
            });
        }
    }

    private void evaluateTheme(WebView view) {
        try { view.evaluateJavascript(THEME_JS, null); } catch (Exception ignored) {}
    }

    // ------------------------------------------------------------------ background audio (v1.0.1)

    /** JS bridge: the injected observer reports <audio> state, track, position, duration + art. */
    private class AudioBridge {
        @JavascriptInterface
        public void onState(final boolean playing, final String title, final String sub,
                            final double positionMs, final double durationMs, final String artUrl) {
            handler.post(new Runnable() {
                @Override
                public void run() {
                    if (webView == null) return;
                    audioPlaying = playing;
                    long pos = (long) Math.max(0d, positionMs);
                    long dur = (long) Math.max(0d, durationMs);
                    if (!bgPlaybackEnabled()) {
                        // Toggle OFF: keep the notification out of the way; audio still plays in foreground.
                        if (playing) PlaybackService.release(MainActivity.this);
                        return;
                    }
                    PlaybackService.sendState(MainActivity.this, playing, title, sub, pos, dur, artUrl);
                }
            });
        }
    }

    private boolean bgPlaybackEnabled() {
        return prefs.getBoolean(AppPrefs.KEY_BG_PLAYBACK, true);
    }

    private void injectAudioObserver(WebView view) {
        try { view.evaluateJavascript(AUDIO_OBSERVER_JS, null); } catch (Exception ignored) {}
    }

    /** Notification / MediaSession buttons → page controls (pause/resume/stop/seek). */
    private void runPlaybackControl(String command) {
        if (webView == null || command == null) return;
        String js;
        if (PlaybackService.CTRL_PAUSE.equals(command)) {
            js = "(function(){try{window.__rescenePlayback&&window.__rescenePlayback.pause();}catch(e){}})();";
        } else if (PlaybackService.CTRL_RESUME.equals(command)) {
            js = "(function(){try{window.__rescenePlayback&&window.__rescenePlayback.resume();}catch(e){}})();";
        } else if (PlaybackService.CTRL_STOP.equals(command)) {
            js = "(function(){try{window.__rescenePlayback&&window.__rescenePlayback.stop();}catch(e){}})();";
        } else if (command.startsWith(PlaybackLogic.CTRL_SEEK_PREFIX)) {
            long posMs = PlaybackLogic.parseSeekCommand(command);
            if (posMs < 0L) return;
            js = "(function(){try{window.__rescenePlayback&&window.__rescenePlayback.seek("
                    + PlaybackLogic.seekSeconds(posMs) + ");}catch(e){}})();";
        } else {
            return;
        }
        try { webView.evaluateJavascript(js, null); } catch (Exception ignored) {}
    }

    private void applyTheme(boolean dark, boolean force) {
        if (themeApplied && dark == darkTheme && !force) return;
        darkTheme = dark;
        themeApplied = true;
        try { prefs.edit().putBoolean(AppPrefs.KEY_DARK, dark).apply(); } catch (Exception ignored) {}

        int ground = dark ? 0xFF0C1222 : 0xFFF7FBFF;
        int ink = dark ? 0xFFF1F5FF : 0xFF1B2844;
        int inkSoft = dark ? 0xFFA8B7D8 : 0xFF53688F;
        int accent = dark ? 0xFF7AA7FF : 0xFF3D6CB9;
        int accentDeep = dark ? 0xFFB8CEFF : 0xFF244A8C;
        int accentSoft = dark ? 0xFF1B2A48 : 0xFFE6F0FF;
        int stroke = dark ? 0x40BFD2FF : 0x333D6CB9;

        root.setBackgroundColor(ground);
        if (webView != null) webView.setBackgroundColor(ground);
        errorView.setBackgroundColor(ground);
        splashView.setBackgroundColor(ground);

        errorTitle.setTextColor(ink);
        errorMessage.setTextColor(inkSoft);
        errorDetail.setTextColor(inkSoft);
        errorIcon.setColorFilter(accent);
        errorIconWrap.setBackground(circleDrawable(accentSoft, stroke));

        splashTitle.setTextColor(accentDeep);
        splashSub.setTextColor(inkSoft);
        splashSpin.setIndeterminateTintList(ColorStateList.valueOf(accent));

        progressBar.setProgressTintList(ColorStateList.valueOf(accent));
        pullSpin.setIndeterminateTintList(ColorStateList.valueOf(accent));
        pullArrow.setTextColor(accent);
        pullText.setTextColor(ink);
        pullIndicator.setBackground(pillDrawable(dark ? 0xF2162038 : 0xF5FFFFFF, stroke));

        bellHandle.setBackground(circleDrawable(dark ? 0xD91B2540 : 0xD9FFFFFF, stroke));
        bellHandle.setAlpha(0.62f);
        btnBell.setColorFilter(accentDeep);

        applySystemBars(dark, ground);
    }

    private void applySystemBars(boolean dark, int ground) {
        Window window = getWindow();
        window.setStatusBarColor(ground);
        window.setNavigationBarColor(ground);
        if (Build.VERSION.SDK_INT >= 30) {
            WindowInsetsController c = window.getInsetsController();
            if (c != null) {
                int mask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                        | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
                c.setSystemBarsAppearance(dark ? 0 : mask, mask);
            }
        } else {
            int flags = 0;
            if (!dark) flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            if (Build.VERSION.SDK_INT >= 26 && !dark) flags |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            window.getDecorView().setSystemUiVisibility(flags);
        }
    }

    private GradientDrawable circleDrawable(int color, int strokeColor) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(color);
        g.setStroke(Math.max(1, dp(1)), strokeColor);
        return g;
    }

    private GradientDrawable pillDrawable(int color, int strokeColor) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.RECTANGLE);
        g.setCornerRadius(dp(19));
        g.setColor(color);
        g.setStroke(Math.max(1, dp(1)), strokeColor);
        return g;
    }

    // ------------------------------------------------------------------ notification settings dialog

    private void showNotificationSettings() {
        View content = LayoutInflater.from(this).inflate(R.layout.dialog_settings, null);
        applyDialogPalette(content);
        final Switch swSchedule = content.findViewById(R.id.swSchedule);
        final Switch swUpdates = content.findViewById(R.id.swUpdates);
        final Switch swBgPlayback = content.findViewById(R.id.swBgPlayback);
        final TextView txtPerm = content.findViewById(R.id.txtPermState);
        final TextView txtStatus = content.findViewById(R.id.txtStatus);
        final TextView btnTestAlarm = content.findViewById(R.id.btnTestAlarm);
        final TextView btnCheckUpdate = content.findViewById(R.id.btnCheckUpdate);

        swSchedule.setChecked(prefs.getBoolean(AppPrefs.KEY_SCHEDULE_ENABLED, true));
        swUpdates.setChecked(prefs.getBoolean(AppPrefs.KEY_UPDATES_ENABLED, true));
        swBgPlayback.setChecked(bgPlaybackEnabled());

        final Runnable refresh = new Runnable() {
            @Override
            public void run() {
                boolean allowed = NotificationHelper.areNotificationsEnabled(MainActivity.this);
                txtPerm.setVisibility(allowed ? View.GONE : View.VISIBLE);
                if (!allowed) {
                    boolean granted = NotificationHelper.hasPermission(MainActivity.this);
                    txtPerm.setText(granted
                            ? "🔕 시스템 설정에서 알림이 꺼져 있어요 — 여기를 눌러 켜기"
                            : "🔕 알림 권한이 꺼져 있어요 — 여기를 눌러 허용");
                }
                StringBuilder sb = new StringBuilder();
                if (swSchedule.isChecked()) {
                    sb.append("⏰ 다음 일정 알림: ").append(ScheduleAlarmScheduler.nextDailyTriggerText());
                } else {
                    sb.append("⏰ 오늘의 일정 알림: 꺼짐");
                }
                sb.append("\n🔄 마지막 새 소식 확인: ").append(formatLastCheck());
                if (!allowed) sb.append("\n🔔 알림을 받으려면 알림 권한을 허용해 주세요.");
                txtStatus.setText(sb.toString());
            }
        };
        activeSettingsRefresh = refresh;

        final AlertDialog dialog = new AlertDialog.Builder(this, dialogThemeRes())
                .setTitle("🔔 알림 설정")
                .setView(content)
                .setPositiveButton("닫기", null)
                .create();
        dialog.setOnDismissListener(new DialogInterface.OnDismissListener() {
            @Override public void onDismiss(DialogInterface d) {
                if (activeSettingsRefresh == refresh) activeSettingsRefresh = null;
            }
        });

        swSchedule.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(android.widget.CompoundButton buttonView, boolean isChecked) {
                haptic(buttonView, HapticFeedbackConstants.KEYBOARD_TAP);
                prefs.edit().putBoolean(AppPrefs.KEY_SCHEDULE_ENABLED, isChecked).apply();
                ScheduleAlarmScheduler.sync(MainActivity.this);
                if (isChecked) {
                    Toast.makeText(MainActivity.this,
                            "매일 오전 8:30에 오늘의 리센느 일정을 알려드릴게요",
                            Toast.LENGTH_SHORT).show();
                }
                refresh.run();
            }
        });
        swUpdates.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(android.widget.CompoundButton buttonView, boolean isChecked) {
                haptic(buttonView, HapticFeedbackConstants.KEYBOARD_TAP);
                prefs.edit().putBoolean(AppPrefs.KEY_UPDATES_ENABLED, isChecked).apply();
                ScheduleAlarmScheduler.sync(MainActivity.this);
                if (isChecked) {
                    Toast.makeText(MainActivity.this,
                            "새 일정이나 새 공지가 올라오면 알려드릴게요",
                            Toast.LENGTH_SHORT).show();
                }
                refresh.run();
            }
        });
        swBgPlayback.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(android.widget.CompoundButton buttonView, boolean isChecked) {
                haptic(buttonView, HapticFeedbackConstants.KEYBOARD_TAP);
                prefs.edit().putBoolean(AppPrefs.KEY_BG_PLAYBACK, isChecked).apply();
                if (!isChecked) {
                    // Keep the current foreground music playing, only remove the background service/notification.
                    try { PlaybackService.release(MainActivity.this); } catch (Exception ignored) {}
                    Toast.makeText(MainActivity.this,
                            "백그라운드 재생을 껐어요 — 앱을 나가면 음악이 멈춰요",
                            Toast.LENGTH_SHORT).show();
                } else {
                    Toast.makeText(MainActivity.this,
                            "백그라운드 재생을 켰어요 — 화면을 꺼도 음악이 계속 재생돼요",
                            Toast.LENGTH_SHORT).show();
                }
                refresh.run();
            }
        });
        txtPerm.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                haptic(v, HapticFeedbackConstants.VIRTUAL_KEY);
                ensureNotifPermission();
            }
        });
        btnTestAlarm.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                haptic(v, HapticFeedbackConstants.VIRTUAL_KEY);
                if (!NotificationHelper.areNotificationsEnabled(MainActivity.this)) {
                    ensureNotifPermission();
                    return;
                }
                Toast.makeText(MainActivity.this, "🔔 테스트 알림을 준비하고 있어요…", Toast.LENGTH_SHORT).show();
                new Thread(new Runnable() {
                    @Override
                    public void run() {
                        final boolean posted = TodayScheduleNotifier.run(getApplicationContext(), true);
                        runOnUiThread(new Runnable() {
                            @Override
                            public void run() {
                                if (isFinishing()) return;
                                if (!posted) {
                                    Toast.makeText(MainActivity.this,
                                            "알림 권한을 먼저 허용해 주세요", Toast.LENGTH_SHORT).show();
                                }
                            }
                        });
                    }
                }, "rescene-test-notif").start();
            }
        });
        btnCheckUpdate.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                haptic(v, HapticFeedbackConstants.VIRTUAL_KEY);
                dialog.dismiss();
                Toast.makeText(MainActivity.this, "업데이트 확인 중…", Toast.LENGTH_SHORT).show();
                UpdateChecker.checkManual(MainActivity.this);
            }
        });

        refresh.run();
        dialog.show();
    }

    private String formatLastCheck() {
        long t = prefs.getLong(AppPrefs.KEY_LAST_UPDATE_CHECK, 0L);
        if (t <= 0L) return "아직 확인 전";
        TimeZone kst = TimeZone.getTimeZone("Asia/Seoul");
        Calendar now = Calendar.getInstance(kst);
        Calendar c = Calendar.getInstance(kst);
        c.setTimeInMillis(t);
        boolean sameDay = now.get(Calendar.YEAR) == c.get(Calendar.YEAR)
                && now.get(Calendar.DAY_OF_YEAR) == c.get(Calendar.DAY_OF_YEAR);
        int h = c.get(Calendar.HOUR_OF_DAY);
        int m = c.get(Calendar.MINUTE);
        int h12 = h % 12 == 0 ? 12 : h % 12;
        String time = (h < 12 ? "오전 " : "오후 ") + h12 + ":" + (m < 10 ? "0" + m : String.valueOf(m));
        if (sameDay) return "오늘 " + time;
        return (c.get(Calendar.MONTH) + 1) + "월 " + c.get(Calendar.DAY_OF_MONTH) + "일 " + time;
    }

    // ------------------------------------------------------------------ permissions

    private void maybeAskNotificationPermission() {
        if (Build.VERSION.SDK_INT < 33) return;
        if (NotificationHelper.hasPermission(this)) return;
        if (prefs.getBoolean(AppPrefs.KEY_NOTIF_ASKED, false)) return;
        prefs.edit().putBoolean(AppPrefs.KEY_NOTIF_ASKED, true).apply();
        try {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQ_NOTIF_PERMISSION);
        } catch (Exception ignored) {}
    }

    private void ensureNotifPermission() {
        if (Build.VERSION.SDK_INT >= 33 && !NotificationHelper.hasPermission(this)) {
            boolean asked = prefs.getBoolean(AppPrefs.KEY_NOTIF_ASKED, false);
            boolean rationale = shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS);
            if (!asked || rationale) {
                prefs.edit().putBoolean(AppPrefs.KEY_NOTIF_ASKED, true).apply();
                try {
                    requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQ_NOTIF_PERMISSION);
                    return;
                } catch (Exception ignored) {}
            }
        }
        openNotificationSettings();
    }

    private void openNotificationSettings() {
        try {
            Intent i = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS);
            i.putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName());
            startActivity(i);
        } catch (Exception e) {
            try {
                startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.parse("package:" + getPackageName())));
            } catch (Exception ignored) {}
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_NOTIF_PERMISSION) {
            boolean granted = grantResults != null && grantResults.length > 0
                    && grantResults[0] == PackageManager.PERMISSION_GRANTED;
            if (granted) {
                NotificationHelper.ensureChannels(this);
                ScheduleAlarmScheduler.sync(this);
                Toast.makeText(this, "🔔 알림 권한이 허용됐어요", Toast.LENGTH_SHORT).show();
            }
            if (activeSettingsRefresh != null) {
                try { activeSettingsRefresh.run(); } catch (Exception ignored) {}
            }
        }
    }

    // ------------------------------------------------------------------ file chooser result

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        if (requestCode == REQ_FILE_CHOOSER) {
            if (filePathCallback == null) return;
            Uri[] result = null;
            try {
                if (resultCode == RESULT_OK && data != null) {
                    if (data.getData() != null) {
                        result = new Uri[]{data.getData()};
                    } else if (data.getClipData() != null) {
                        int n = data.getClipData().getItemCount();
                        result = new Uri[n];
                        for (int i = 0; i < n; i++) {
                            result[i] = data.getClipData().getItemAt(i).getUri();
                        }
                    }
                }
            } catch (Exception ignored) {}
            try { filePathCallback.onReceiveValue(result); } catch (Exception ignored) {}
            filePathCallback = null;
            return;
        }
        super.onActivityResult(requestCode, resultCode, data);
    }

    // ------------------------------------------------------------------ fullscreen / immersive

    private void exitFullscreen() {
        if (customView == null) return;
        try { fullscreenContainer.removeView(customView); } catch (Exception ignored) {}
        customView = null;
        fullscreenContainer.setVisibility(View.GONE);
        try {
            if (customViewCallback != null) customViewCallback.onCustomViewHidden();
        } catch (Exception ignored) {}
        customViewCallback = null;
        try { setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED); } catch (Exception ignored) {}
        exitImmersive();
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        applySystemBars(darkTheme, darkTheme ? COLOR_GROUND_DARK : COLOR_GROUND_LIGHT);
        updateBellVisibility();
        updateRefreshEnabled();
    }

    private void enterImmersive() {
        Window window = getWindow();
        if (Build.VERSION.SDK_INT >= 30) {
            window.setDecorFitsSystemWindows(false);
            WindowInsetsController controller = window.getInsetsController();
            if (controller != null) {
                controller.hide(WindowInsets.Type.statusBars() | WindowInsets.Type.navigationBars());
                controller.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            }
        } else {
            window.getDecorView().setSystemUiVisibility(
                    View.SYSTEM_UI_FLAG_FULLSCREEN
                            | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                            | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                            | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                            | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                            | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        }
    }

    private void exitImmersive() {
        Window window = getWindow();
        if (Build.VERSION.SDK_INT >= 30) {
            window.setDecorFitsSystemWindows(true);
            WindowInsetsController controller = window.getInsetsController();
            if (controller != null) {
                controller.show(WindowInsets.Type.statusBars() | WindowInsets.Type.navigationBars());
            }
        } else {
            window.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_VISIBLE);
        }
    }

    // ------------------------------------------------------------------ dialogs: dark mode + haptics (v1.1.0)

    private void haptic(View v, int kind) {
        try {
            if (v != null) v.performHapticFeedback(kind);
        } catch (Exception ignored) {}
    }

    /** Dialog is dark when the site is dark OR the device is in system dark mode. */
    private boolean dialogDark() {
        if (darkTheme) return true;
        boolean night = false;
        try {
            night = (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                    == Configuration.UI_MODE_NIGHT_YES;
        } catch (Exception ignored) {}
        return night;
    }

    private int dialogThemeRes() {
        return dialogDark() ? R.style.DialogThemeDark : R.style.DialogTheme;
    }

    private Drawable dialogButtonBg(boolean dark) {
        GradientDrawable fill = new GradientDrawable();
        fill.setShape(GradientDrawable.RECTANGLE);
        fill.setCornerRadius(dp(14));
        fill.setColor(dark ? 0xFF1B2A48 : 0xFFE6F0FF);
        fill.setStroke(Math.max(1, dp(1)), dark ? 0x40BFD2FF : 0x333D6CB9);
        return new RippleDrawable(ColorStateList.valueOf(dark ? 0x55BFD2FF : 0x333D6CB9), fill, null);
    }

    /** Re-colours the inflated dialog_settings layout for the dark dialog (v1.1.0). */
    private void applyDialogPalette(View rootView) {
        if (rootView == null || !dialogDark()) return;
        tintDialogView(rootView);
    }

    private void tintDialogView(View v) {
        if (v == null) return;
        final int ink = 0xFF1B2844, inkSoft = 0xFF53688F, accentDeep = 0xFF244A8C, accent = 0xFF3D6CB9;
        final int inkDark = 0xFFF1F5FF, inkSoftDark = 0xFFA8B7D8, accentDeepDark = 0xFFB8CEFF, accentDark = 0xFF7AA7FF;
        try {
            if (v instanceof Switch) {
                Switch sw = (Switch) v;
                sw.setThumbTintList(ColorStateList.valueOf(accentDark));
                sw.setTrackTintList(ColorStateList.valueOf(0x661B2A48));
            } else if (v instanceof TextView) {
                TextView tv = (TextView) v;
                int c = tv.getCurrentTextColor();
                if (c == ink) tv.setTextColor(inkDark);
                else if (c == inkSoft) tv.setTextColor(inkSoftDark);
                else if (c == accentDeep) tv.setTextColor(accentDeepDark);
                else if (c == accent) tv.setTextColor(accentDark);
            }
            if (v.getId() == R.id.txtPermState || v.getId() == R.id.btnTestAlarm
                    || v.getId() == R.id.btnCheckUpdate) {
                v.setBackground(dialogButtonBg(true));
            }
            if (v.getBackground() instanceof ColorDrawable) {
                ColorDrawable cd = (ColorDrawable) v.getBackground();
                if (cd.getColor() == 0x1A3D6CB9) v.setBackgroundColor(0x33BFD2FF);
            }
            if (v instanceof ViewGroup) {
                ViewGroup g = (ViewGroup) v;
                for (int i = 0; i < g.getChildCount(); i++) tintDialogView(g.getChildAt(i));
            }
        } catch (Exception ignored) {}
    }

    // ------------------------------------------------------------------ helpers

    private int dp(int value) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value,
                getResources().getDisplayMetrics()));
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private static int clamp(int v, int min, int max) {
        if (v < min) return min;
        if (v > max) return max;
        return v;
    }
}
