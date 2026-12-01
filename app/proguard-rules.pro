# Tripper Sync release ProGuard / R8 rules

# Preserve Retrofit & Moshi API DTOs and generated JSON adapters
-keepattributes Signature, InnerClasses, EnclosingMethod
-keepattributes RuntimeVisibleAnnotations, RuntimeVisibleParameterAnnotations
-keep class com.example.data.routing.** { *; }
-keep class com.example.domain.model.** { *; }
-keep class * extends com.squareup.moshi.JsonAdapter {
    public <init>(com.squareup.moshi.Moshi);
}
-keep @com.squareup.moshi.JsonClass class * { *; }

# Keep Android service entry points declared in AndroidManifest.xml
-keep class com.example.service.TripperSyncService { *; }
-keep class com.example.data.bridge.TripperBridgeNotificationService { *; }
