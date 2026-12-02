# Tripper Sync R8 / ProGuard optimization & shrinking rules

# Keep generic signatures and runtime annotations required by Retrofit & Moshi
-keepattributes Signature, InnerClasses, EnclosingMethod
-keepattributes RuntimeVisibleAnnotations, RuntimeVisibleParameterAnnotations

# Keep Retrofit service interfaces and Moshi DTOs / generated adapters
-keep class com.example.data.routing.** { *; }
-keep class com.example.data.update.** { *; }
-keep class com.example.data.prefs.** { *; }
-keep class com.example.domain.model.** { *; }

-keep class * extends com.squareup.moshi.JsonAdapter {
    public <init>(com.squareup.moshi.Moshi);
}
-keep @com.squareup.moshi.JsonClass class * { *; }
-keepclassmembers class * {
    @com.squareup.moshi.Json <fields>;
}

# Keep Retrofit suspend interface methods & parameter types
-keepclassmembers,allowshrinking,allowobfuscation interface * {
    @retrofit2.http.* <methods>;
}
-keep,allowobfuscation,allowshrinking class retrofit2.Response
-keep,allowobfuscation,allowshrinking class kotlin.coroutines.Continuation

# Suppress optional JVM-only platform warnings from OkHttp / Okio / Retrofit / Moshi
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn retrofit2.**
-dontwarn org.codehaus.mojo.animal_sniffer.IgnoreJRERequirement
-dontwarn javax.annotation.**
-dontwarn org.conscrypt.**
-dontwarn org.openjsse.**
-dontwarn org.bouncycastle.**

# Keep Android manifest components
-keep class com.example.MainActivity { *; }
-keep class com.example.service.TripperSyncService { *; }
-keep class com.example.data.bridge.TripperBridgeNotificationService { *; }
