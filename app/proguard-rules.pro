# ============================================================
# Teledruvw R8 / ProGuard Keep Rules (Android 13+ Release Safe)
# ============================================================

# 1. TDLib (JNI native callbacks & TdApi objects)
-keep class org.drinkless.tdlib.** { *; }
-keepclassmembers class org.drinkless.tdlib.** { *; }
-dontwarn org.drinkless.tdlib.**

# 2. Hilt / Dagger Dependency Injection
-keep class dagger.hilt.** { *; }
-keepclassmembers class dagger.hilt.** { *; }
-keep class dagger.internal.** { *; }
-keep class javax.inject.** { *; }
-keep class androidx.hilt.** { *; }
-keep @dagger.hilt.android.HiltAndroidApp class * { *; }
-keep @dagger.hilt.android.AndroidEntryPoint class * { *; }
-keep @dagger.hilt.android.lifecycle.HiltViewModel class * { *; }
-keep @androidx.hilt.work.HiltWorker class * { *; }
-keepclassmembers class * {
    @javax.inject.Inject <init>(...);
    @javax.inject.Inject <fields>;
}
-dontwarn dagger.hilt.**
-dontwarn dagger.internal.**

# 3. Room Database
-keep class androidx.room.** { *; }
-keepclassmembers class androidx.room.** { *; }
-keep class * extends androidx.room.RoomDatabase { *; }
-keep class * extends androidx.room.migration.Migration { *; }
-keep class *_Impl { *; }
-keep class androidx.sqlite.** { *; }
-dontwarn androidx.room.**

# 4. SQLCipher
-keep class net.zetetic.** { *; }
-keep class net.zetetic.database.** { *; }
-keepclassmembers class net.zetetic.** { *; }
-keepclassmembers class net.zetetic.database.** { *; }
-dontwarn net.zetetic.**

# 5. Kotlin Serialization & Domain / Navigation / DB Models
-keepattributes *Annotation*, InnerClasses, Signature, EnclosingMethod, Exceptions
-dontnote kotlinx.serialization.AnnotationsKt
-keep class kotlinx.serialization.** { *; }
-keepclassmembers class kotlinx.serialization.json.** { *** Companion; }
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep @kotlinx.serialization.Serializable class * { *; }
-keepclassmembers @kotlinx.serialization.Serializable class * {
    *** Companion;
}
-keepclasseswithmembers @kotlinx.serialization.Serializable class * {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class **$$serializer { *; }
-keepclassmembers class * {
    @kotlinx.serialization.SerialName <fields>;
}
-keep,includedescriptorclasses class com.example.presentation.navigation.** { *; }
-keep,includedescriptorclasses class com.example.domain.model.** { *; }
-keep,includedescriptorclasses class com.example.data.db.entity.** { *; }
-keep,includedescriptorclasses class com.example.data.tdlib.** { *; }

# 6. WorkManager, Media3 ExoPlayer, Coil & Biometric
-keep class androidx.work.** { *; }
-keep class com.example.data.worker.** { *; }
-keep class com.example.data.media.** { *; }
-keep,includedescriptorclasses class com.example.data.update.** { *; }
-keep class androidx.media3.** { *; }
-keepclassmembers class androidx.media3.** { *; }
-keep class coil.** { *; }
-keep class androidx.biometric.** { *; }
-dontwarn androidx.media3.**
-dontwarn com.google.errorprone.annotations.**
