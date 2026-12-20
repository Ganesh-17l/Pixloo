# Manifest-registered components & FileProvider
-keep class com.framewall.app.ui.MainActivity { *; }
-keep class com.framewall.app.engine.PixlooWallpaperService { *; }
-keep class com.framewall.app.engine.PixlooWallpaperService$* { *; }
-keep class androidx.core.content.FileProvider { *; }

# Keep domain models & enums cleanly so valueOf/name/codecs stay intact under R8
-keep class com.framewall.app.core.model.** { *; }
-keepclassmembers enum com.framewall.app.core.model.** {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

# Keep OTA manifest model & parser cleanly
-keep class com.framewall.app.data.updater.UpdateManifest { *; }
-keep class com.framewall.app.data.updater.UpdateManifestParser { *; }
-keep class com.framewall.app.data.updater.UpdateManifestParser$** { *; }

# Keep Jetpack DataStore & bundled Protobuf messages
-keep class androidx.datastore.** { *; }
-keep class * extends androidx.datastore.preferences.protobuf.GeneratedMessageLite { *; }

# Keep Lottie composition & vector animation runtime classes
-keep class com.airbnb.lottie.** { *; }
-dontwarn com.airbnb.lottie.**

# Strip verbose/debug logging in release builds while retaining warnings & errors
-assumenosideeffects class android.util.Log {
    public static boolean isLoggable(java.lang.String, int);
    public static int v(...);
    public static int d(...);
}
