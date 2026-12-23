# Keep WebView and ViewBinding classes intact
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}
