# CutLite R8 / ProGuard keep rules

# Preserve Media3 player, transformer, effect, and custom GL/overlay classes
-keep class androidx.media3.** { *; }
-dontwarn androidx.media3.**

# Preserve Room database implementation and entities/DAOs
-keep class * extends androidx.room.RoomDatabase
-keep class com.example.data.local.** { *; }
-keep class com.example.data.model.** { *; }

# Preserve Jetpack Credential Manager and Google Sign-In classes
-keep class androidx.credentials.** { *; }
-dontwarn androidx.credentials.**
-keep class com.google.android.libraries.identity.googleid.** { *; }
-dontwarn com.google.android.libraries.identity.googleid.**

-keepattributes *Annotation*, InnerClasses
-dontwarn org.slf4j.**
-dontwarn okhttp3.**
-dontwarn okio.**
