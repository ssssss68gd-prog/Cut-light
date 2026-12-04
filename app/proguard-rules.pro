# CutLite R8 / ProGuard keep rules

# Preserve Media3 player, transformer, effect, and custom GL/overlay classes
-keep class androidx.media3.** { *; }
-dontwarn androidx.media3.**

# Preserve Room database implementation and entities/DAOs
-keep class * extends androidx.room.RoomDatabase
-keep class com.example.data.local.** { *; }
-keep class com.example.data.model.** { *; }

# Preserve Firebase AI Logic, App Check, and internal serialization types
-keep class com.google.firebase.ai.** { *; }
-keep class com.google.firebase.appcheck.** { *; }
-keepattributes *Annotation*, InnerClasses
-keepclassmembers class * {
    @kotlinx.serialization.Serializable <fields>;
}
-keepclassmembers class kotlinx.serialization.json.** { *; }
-dontwarn org.slf4j.**
-dontwarn okhttp3.**
-dontwarn okio.**
