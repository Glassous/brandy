# Preserve generic type signatures and annotations needed by Gson, Room, and Retrofit-style reflection.
-keepattributes Signature
-keep class org.webrtc.** { *; }
# WebRTC native JNI_OnLoad looks up org.jni_zero.JniZero through FindClass. Without this keep rule R8
# removes the class and System.loadLibrary aborts in JNI_OnLoad on release builds.
-keep class org.jni_zero.** { *; }
-dontwarn org.jni_zero.JniZeroJni
-keepattributes *Annotation*
-keepattributes EnclosingMethod
-keepattributes InnerClasses

# Keep all network/cache DTO models and their field names intact for Gson serialization/deserialization.
# This includes fields without @SerializedName (e.g. MuteInfoDto.muted_by / muted_at) and generic envelopes.
-keep class com.glassous.brandy.data.model.** { *; }

# Keep Gson TypeToken and anonymous subclasses (used for List<T> and QrEnvelope<T> deserialization).
-keep class com.google.gson.reflect.TypeToken { *; }
-keep class * extends com.google.gson.reflect.TypeToken { *; }

# Prevent R8 from stripping or warning about Gson internals / reflection helpers.
-keepclassmembers,allowobfuscation class * {
    @com.google.gson.annotations.SerializedName <fields>;
}

# Keep Room generated database implementation and DAOs.
-keep class * extends androidx.room.RoomDatabase { *; }
-keep class com.glassous.brandy.data.local.** { *; }

# Keep ZXing barcode scanner view/callbacks referenced from AndroidView / manifest.
-keep class com.journeyapps.barcodescanner.** { *; }
-keep class com.google.zxing.** { *; }

# Keep Media3 & Jellyfin FFmpeg native decoder classes referenced via reflection/JNI.
-keep class androidx.media3.decoder.ffmpeg.** { *; }
-keep class androidx.media3.exoplayer.** { *; }
-dontwarn androidx.media3.decoder.ffmpeg.**
