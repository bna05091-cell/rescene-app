package com.yejun.rescene;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.net.http.SslError;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.InputType;
import android.util.TypedValue;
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

import java.util.Calendar;
import java.util.Locale;
import java.util.TimeZone;

/**
 * RESCENE — 리센느 팬 아카이브 전용 Android WebView 앱 (v1.0.2).
 *
 * WebView chrome is completely hidden: the site fills the screen with a clean, theme-matched
 * status bar. Includes pull-to-refresh, offline retry screen, external links to browser/apps,
 * file upload for the admin gallery, JS dialog support, HTML5 fullscreen, self-hosted
 * notifications (daily schedule + new events/notices), a GitHub-release update checker and
 * (v1.0.1) background audio playback via {@link PlaybackService}.
 *
 * <p>v1.0.2 performance: the WebView is explicitly put on a hardware layer, its renderer is kept
 * at {@code RENDERER_PRIORITY_IMPORTANT}, offscreen pre-rastering is enabled for smoother
 * scrolling, and the injected audio observer's backup polling was relaxed from 1s to 3.5s (and is
 * skipped while the page is hidden and nothing is playing). UI, features, notifications and
 * background playback are unchanged.</p>
 *
 * <p>v1.0.1 background audio: the WebView is no longer paused in {@link #onPause()} while the
 * page is playing audio, an injected JS observer ({@code AUDIO_OBSERVER_JS}) mirrors the
 * {@code <audio>} play/pause state and track title to {@link PlaybackService} (foreground service
 * + silent media notification + partial wake lock), and notification buttons call back into the
 * page through {@code window.__rescenePlayback.pause()/resume()/stop()}.</p>
 */
public class MainActivity extends Activity {

    public static final String ACTION_OPEN_HOME = "com.yejun.rescene.ACTION_OPEN_HOME";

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

    /** Injected into the page after load: reports <audio> play/pause state + track title to AudioBridge. */
    private static final String AUDIO_OBSERVER_JS =
            "(function(){\n"
                    + "  try {\n"
                    + "    if (window.__rescenePlayback) return;\n"
                    + "    var bridge = window.ResceneAudio;\n"
                    + "    if (!bridge) return;\n"
                    + "\n"
                    + "    var st = { active: null, playing: false, title: '', sub: '' };\n"
                    + "    var lastKey = '';\n"
                    + "\n"
                    + "    function txt(el){\n"
                    + "      try { return (el && el.textContent ? el.textContent.replace(/\\s+/g, ' ').trim() : ''); }\n"
                    + "      catch (e) { return ''; }\n"
                    + "    }\n"
                    + "\n"
                    + "    function infoFor(a){\n"
                    + "      try {\n"
                    + "        if (!a) return { title: 'RESCENE', sub: 'RESCENE \\u00b7 PULSE' };\n"
                    + "        if (a.id === 'bgm-audio') return { title: 'Angelic Pulse BGM', sub: 'RESCENE \\u00b7 PULSE \\ud14c\\ub9c8\\uc74c\\uc545' };\n"
                    + "        var row = a.closest ? a.closest('.song-item, .media-card') : null;\n"
                    + "        if (row) {\n"
                    + "          var t = txt(row.querySelector('.song-title, .media-title'));\n"
                    + "          var s = txt(row.querySelector('.song-sub, .song-album, .media-sub'));\n"
                    + "          if (t) return { title: t, sub: s || 'RESCENE' };\n"
                    + "        }\n"
                    + "        var src = a.currentSrc || a.src || '';\n"
                    + "        if (src) {\n"
                    + "          var f = decodeURIComponent(src.split('/').pop() || '').split('?')[0];\n"
                    + "          if (f) return { title: f.replace(/\\.[a-z0-9]+$/i, ''), sub: 'RESCENE' };\n"
                    + "        }\n"
                    + "      } catch (e) {}\n"
                    + "      return { title: 'RESCENE', sub: 'RESCENE \\u00b7 PULSE' };\n"
                    + "    }\n"
                    + "\n"
                    + "    function report(force){\n"
                    + "      try {\n"
                    + "        var key = (st.playing ? '1' : '0') + '|' + (st.title || '') + '|' + (st.sub || '');\n"
                    + "        if (!force && key === lastKey) return;\n"
                    + "        lastKey = key;\n"
                    + "        bridge.onState(st.playing, st.title || '', st.sub || '');\n"
                    + "      } catch (e) {}\n"
                    + "    }\n"
                    + "\n"
                    + "    function currentlyPlaying(){\n"
                    + "      try {\n"
                    + "        var list = document.getElementsByTagName('audio');\n"
                    + "        for (var i = 0; i < list.length; i++) {\n"
                    + "          var a = list[i];\n"
                    + "          if (a && !a.paused && !a.ended) return a;\n"
                    + "        }\n"
                    + "      } catch (e) {}\n"
                    + "      try { if (st.active && !st.active.paused && !st.active.ended) return st.active; } catch (e) {}\n"
                    + "      return null;\n"
                    + "    }\n"
                    + "\n"
                    + "    function adopt(a){\n"
                    + "      if (!a) return;\n"
                    + "      var info = infoFor(a);\n"
                    + "      st.active = a;\n"
                    + "      st.title = info.title;\n"
                    + "      st.sub = info.sub;\n"
                    + "      st.playing = true;\n"
                    + "      report(false);\n"
                    + "    }\n"
                    + "\n"
                    + "    function onPlayEvent(e){\n"
                    + "      var a = e && e.target;\n"
                    + "      if (!a || a.tagName !== 'AUDIO') return;\n"
                    + "      adopt(a);\n"
                    + "    }\n"
                    + "\n"
                    + "    function onPauseEvent(e){\n"
                    + "      var a = e && e.target;\n"
                    + "      if (!a || a.tagName !== 'AUDIO') return;\n"
                    + "      var cur = currentlyPlaying();\n"
                    + "      if (cur && cur !== a) return;\n"
                    + "      if (a !== st.active && st.active && !st.active.paused) return;\n"
                    + "      st.playing = false;\n"
                    + "      report(false);\n"
                    + "    }\n"
                    + "\n"
                    + "    document.addEventListener('play', onPlayEvent, true);\n"
                    + "    document.addEventListener('playing', onPlayEvent, true);\n"
                    + "    document.addEventListener('pause', onPauseEvent, true);\n"
                    + "    document.addEventListener('ended', onPauseEvent, true);\n"
                    + "\n"
                    + "    // Detached <audio> elements (e.g. the \"new Audio()\" 3-second quiz clip) are not reachable\n"
                    + "    // through document capture, so also wrap HTMLMediaElement.prototype.play.\n"
                    + "    try {\n"
                    + "      var origPlay = HTMLMediaElement.prototype.play;\n"
                    + "      HTMLMediaElement.prototype.play = function(){\n"
                    + "        var self = this;\n"
                    + "        var p = origPlay.apply(self, arguments);\n"
                    + "        try {\n"
                    + "          if (p && p.then && self && self.tagName === 'AUDIO') {\n"
                    + "            p.then(function(){\n"
                    + "              try { if (!self.paused && !self.ended) adopt(self); } catch (e) {}\n"
                    + "            }, function(){});\n"
                    + "          }\n"
                    + "        } catch (e) {}\n"
                    + "        return p;\n"
                    + "      };\n"
                    + "    } catch (e) {}\n"
                    + "\n"
                    + "    // Low-overhead backup heartbeat (v1.0.2): state changes are normally caught by the\n"
                    + "    // play/playing/pause/ended events above; this 3.5s poll only covers changes that do\n"
                    + "    // not fire a DOM event (e.g. Chromium suspending the player on audio-focus loss)\n"
                    + "    // and is skipped while the page is hidden and nothing is playing.\n"
                    + "    setInterval(function(){\n"
                    + "      try {\n"
                    + "        if (document.hidden && !st.playing) return;\n"
                    + "        var cur = currentlyPlaying();\n"
                    + "        if (cur) {\n"
                    + "          if (cur !== st.active || !st.playing) {\n"
                    + "            var info = infoFor(cur);\n"
                    + "            st.active = cur;\n"
                    + "            st.title = info.title;\n"
                    + "            st.sub = info.sub;\n"
                    + "          }\n"
                    + "          st.playing = true;\n"
                    + "        } else {\n"
                    + "          st.playing = false;\n"
                    + "        }\n"
                    + "        report(false);\n"
                    + "      } catch (e) {}\n"
                    + "    }, 3500);\n"
                    + "\n"
                    + "    // Native -> page controls (called from the notification via MainActivity.evaluateJavascript).\n"
                    + "    window.__rescenePlayback = {\n"
                    + "      pause: function(){\n"
                    + "        try {\n"
                    + "          var list = document.getElementsByTagName('audio');\n"
                    + "          for (var i = 0; i < list.length; i++) {\n"
                    + "            try { if (!list[i].paused) list[i].pause(); } catch (e) {}\n"
                    + "          }\n"
                    + "          if (st.active && !st.active.paused) st.active.pause();\n"
                    + "          st.playing = false;\n"
                    + "          report(true);\n"
                    + "        } catch (e) {}\n"
                    + "      },\n"
                    + "      resume: function(){\n"
                    + "        try {\n"
                    + "          var a = (st.active && st.active.tagName === 'AUDIO' && st.active.src) ? st.active\n"
                    + "                : (document.getElementById('bgm-audio') || document.querySelector('#panel-tracks audio') || document.getElementsByTagName('audio')[0]);\n"
                    + "          if (!a) { st.playing = false; report(true); return; }\n"
                    + "          st.active = a;\n"
                    + "          var info = infoFor(a);\n"
                    + "          st.title = info.title;\n"
                    + "          st.sub = info.sub;\n"
                    + "          var p = a.play();\n"
                    + "          if (p && p.then) {\n"
                    + "            p.then(function(){ st.playing = true; report(true); },\n"
                    + "                   function(){ st.playing = false; report(true); });\n"
                    + "          } else {\n"
                    + "            st.playing = !a.paused;\n"
                    + "            report(true);\n"
                    + "          }\n"
                    + "        } catch (e) { st.playing = false; report(true); }\n"
                    + "      },\n"
                    + "      stop: function(){\n"
                    + "        try {\n"
                    + "          var list = document.getElementsByTagName('audio');\n"
                    + "          for (var i = 0; i < list.length; i++) { try { list[i].pause(); } catch (e) {} }\n"
                    + "          if (st.active) { try { st.active.pause(); } catch (e) {} }\n"
                    + "          st.playing = false;\n"
                    + "          report(true);\n"
                    + "        } catch (e) {}\n"
                    + "      }\n"
                    + "    };\n"
                    + "\n"
                    + "    // Initial sync on injection.\n"
                    + "    var cur = currentlyPlaying();\n"
                    + "    if (cur) adopt(cur);\n"
                    + "    report(true);\n"
                    + "  } catch (e) {}\n"
                    + "})();"
                    ;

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

    private ValueCallback<Uri[]> filePathCallback;
    private View customView;
    private WebChromeClient.CustomViewCallback customViewCallback;

    private boolean darkTheme = false;
    private boolean themeApplied = false;
    private boolean pageLoading = false;
    private boolean refreshing = false;
    private String failedUrl = null;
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

        darkTheme = prefs.getBoolean(AppPrefs.KEY_DARK, false);
        setupWebView();
        setupListeners();
        setupBell();
        applyTheme(darkTheme, true);

        // Notifications: channels + morning alarm + 6h updates job (respects user toggles)
        NotificationHelper.ensureChannels(this);
        ScheduleAlarmScheduler.sync(this);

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
        if (openHome || savedInstanceState == null || webView.restoreState(savedInstanceState) == null) {
            webView.loadUrl(START_URL);
        }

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
        if (intent != null && ACTION_OPEN_HOME.equals(intent.getAction()) && webView != null) {
            hideError();
            webView.loadUrl(START_URL);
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
        try { PlaybackService.release(getApplicationContext()); } catch (Exception ignored) {}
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
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setCacheMode(WebSettings.LOAD_DEFAULT);
        s.setBuiltInZoomControls(false);
        s.setDisplayZoomControls(false);
        s.setSupportZoom(true);
        s.setUserAgentString(s.getUserAgentString() + " RESCENEApp/1.0.2");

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
        if (BuildConfig.DEBUG) {
            try { WebView.setWebContentsDebuggingEnabled(true); } catch (Exception ignored) {}
        }

        CookieManager cm = CookieManager.getInstance();
        cm.setAcceptCookie(true);
        cm.setAcceptThirdPartyCookies(webView, true);

        webView.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageStarted(WebView view, String url, Bitmap favicon) {
                super.onPageStarted(view, url, favicon);
                pageLoading = true;
                failedUrl = null;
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
            public void onPageFinished(WebView view, String url) {
                super.onPageFinished(view, url);
                pageLoading = false;
                progressBar.setVisibility(View.GONE);
                try { CookieManager.getInstance().flush(); } catch (Exception ignored) {}
                hideSplash();
                evaluateTheme(view);
                injectAudioObserver(view);
                if (refreshing) endRefresh();
                updateRefreshEnabled();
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
                    showError(request.getUrl().toString(), code);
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
                try { recreate(); } catch (Exception ignored) {}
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
                new AlertDialog.Builder(MainActivity.this, R.style.DialogTheme)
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
                new AlertDialog.Builder(MainActivity.this, R.style.DialogTheme)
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
                input.setText(defaultValue == null ? "" : defaultValue);
                input.setSelection(input.getText().length());
                FrameLayout wrap = new FrameLayout(MainActivity.this);
                int pad = dp(22);
                wrap.setPadding(pad, dp(6), pad, 0);
                wrap.addView(input, new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                new AlertDialog.Builder(MainActivity.this, R.style.DialogTheme)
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

    // ------------------------------------------------------------------ refresh / error / splash

    private void startRefresh() {
        if (refreshing) return;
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

    private void showError(String url, int code) {
        failedUrl = url;
        pageLoading = false;
        refreshing = false;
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
                && splashView.getVisibility() != View.VISIBLE
                && customView == null;
        webView.setRefreshEnabled(enabled);
    }

    private void updateBellVisibility() {
        if (bellHandle == null) return;
        boolean show = errorView.getVisibility() != View.VISIBLE
                && splashView.getVisibility() != View.VISIBLE
                && customView == null;
        bellHandle.setVisibility(show ? View.VISIBLE : View.INVISIBLE);
    }

    // ------------------------------------------------------------------ listeners

    private void setupListeners() {
        btnRetry.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String target = failedUrl != null ? failedUrl : START_URL;
                hideError();
                progressBar.setVisibility(View.VISIBLE);
                progressBar.setProgress(0);
                webView.loadUrl(target);
            }
        });
        errorView.setOnClickListener(new View.OnClickListener() {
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

    /** JS bridge: the injected observer reports <audio> play/pause state + track title. */
    private class AudioBridge {
        @JavascriptInterface
        public void onState(final boolean playing, final String title, final String sub) {
            handler.post(new Runnable() {
                @Override
                public void run() {
                    if (webView == null) return;
                    audioPlaying = playing;
                    if (!bgPlaybackEnabled()) {
                        // Toggle OFF: keep the notification out of the way; audio still plays in foreground.
                        if (playing) PlaybackService.release(MainActivity.this);
                        return;
                    }
                    PlaybackService.sendState(MainActivity.this, playing, title, sub);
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

    /** Notification buttons → page controls (window.__rescenePlayback.pause/resume/stop). */
    private void runPlaybackControl(String command) {
        if (webView == null) return;
        String js;
        if (PlaybackService.CTRL_PAUSE.equals(command)) {
            js = "(function(){try{window.__rescenePlayback&&window.__rescenePlayback.pause();}catch(e){}})();";
        } else if (PlaybackService.CTRL_RESUME.equals(command)) {
            js = "(function(){try{window.__rescenePlayback&&window.__rescenePlayback.resume();}catch(e){}})();";
        } else if (PlaybackService.CTRL_STOP.equals(command)) {
            js = "(function(){try{window.__rescenePlayback&&window.__rescenePlayback.stop();}catch(e){}})();";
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

        final AlertDialog dialog = new AlertDialog.Builder(this, R.style.DialogTheme)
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
            @Override public void onClick(View v) { ensureNotifPermission(); }
        });
        btnTestAlarm.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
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
