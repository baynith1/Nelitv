# Add project specific ProGuard rules here.
# You can control the set of applied configuration files using the
# proguardFiles setting in build.gradle.
#
# For more details, see
#   http://developer.android.com/guide/developing/tools/proguard.html

# If your project uses WebView with JS, uncomment the following
# and specify the fully qualified class name to the JavaScript interface
# class:
#-keepclassmembers class fqcn.of.javascript.interface.for.webview {
#   public *;
#}

# Uncomment this to preserve the line number information for
# debugging stack traces.
-keepattributes SourceFile,LineNumberTable
-keepattributes Signature,InnerClasses,EnclosingMethod,RuntimeVisibleAnnotations

# Keep NeliTV data models, Room entities, and Moshi adapters
-keep class com.example.model.** { *; }
-keep class com.example.data.local.** { *; }
-keep class com.squareup.moshi.** { *; }
-keep @com.squareup.moshi.JsonClass class * { *; }

# Keep Retrofit & OkHttp
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn retrofit2.**
-keepclassmembers,allowshrinking,allowobfuscation interface * {
    @retrofit2.http.* <methods>;
}

# Keep Media3 / ExoPlayer constructors & extractors
-keepclassmembers class androidx.media3.** { *; }
-dontwarn androidx.media3.**

# Keep JNA native bridges
-keep class com.sun.jna.** { *; }
-keepclassmembers class * extends com.sun.jna.** { public *; }
-dontwarn java.awt.**

# Keep Google Mobile Ads & Firebase Auth
-keep class com.google.android.gms.ads.** { *; }
-dontwarn com.google.errorprone.annotations.**

# Keep Unity Ads SDK classes, interfaces, and WebView JS bridges
-keep class com.unity3d.** { *; }
-keep interface com.unity3d.** { *; }
-keepattributes Exceptions,InnerClasses,Signature,Deprecated,SourceFile,LineNumberTable,*Annotation*,EnclosingMethod
-dontwarn com.unity3d.**

# Keep Firebase Firestore, Realtime Database, Auth & Credential Manager for production release builds
-keep class com.google.firebase.** { *; }
-keep class androidx.credentials.** { *; }
-keep class com.google.android.libraries.identity.googleid.** { *; }
-dontwarn com.google.firebase.**
-dontwarn androidx.credentials.**

# Keep Kotlin Coroutines & Room generated implementations
-keepnames class kotlinx.coroutines.internal.MainDispatcherFactory {}
-keepnames class kotlinx.coroutines.CoroutineExceptionHandler {}
-keepclassmembers class * extends androidx.room.RoomDatabase {
    <init>(...);
}



