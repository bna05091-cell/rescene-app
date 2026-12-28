# Keep the JS bridge method used by the injected theme observer
-keepclassmembers class com.yejun.rescene.MainActivity$ThemeBridge {
    @android.webkit.JavascriptInterface <methods>;
}
