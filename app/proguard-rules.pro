# Keep Media3 and CineSync WebView JS bridge intact if minifyEnabled is turned on later
-keepclassmembers class com.example.player.YouTubeBridge {
    @android.webkit.JavascriptInterface <methods>;
}
-keep class androidx.media3.** { *; }
