# MindVault — ProGuard rules for release
# Add keep rules for reflection and native code used at runtime.

# Koin
-keep class org.koin.** { *; }
-keepclassmembers class * { @org.koin.core.annotation.ComponentScan <fields>; }

# ObjectBox
-keep class io.objectbox.** { *; }
-keep class com.mindvault.ai.vector.** { *; }
-keepclassmembers class * extends io.objectbox.Entity { *; }

# Room
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class *
-dontwarn androidx.room.paging.**

# ONNX Runtime (keep JNI and model classes)
-keep class ai.onnxruntime.** { *; }
-dontwarn ai.onnxruntime.**

# MediaPipe / Google AI Edge
-keep class com.google.mediapipe.** { *; }
-dontwarn com.google.mediapipe.**

# Kotlin
-dontwarn kotlin.**
-keep class kotlin.Metadata { *; }
-keepclassmembers class **$WhenMappings { *; }

# Glide
-keep public class * implements com.bumptech.glide.module.GlideModule
-keep class com.bumptech.glide.load.data.ParcelFileDescriptorRewinder$InternalRewinder { *; }

# Remove debug logging in release (optional)
-assumenosideeffects class android.util.Log {
    public static int d(...);
    public static int v(...);
}
