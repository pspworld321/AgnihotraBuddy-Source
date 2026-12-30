# Add project specific ProGuard rules here.
# By default, the flags in this file are appended to flags specified
# in C:\Users\tomer\AppData\Local\Android\Sdk/tools/proguard/proguard-android.txt
# You can edit the include path and order by changing the proguardFiles
# directive in build.gradle.

# Preserve line numbers for Crashlytics
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Keep Room entities, DAOs, and database classes
-keep class androidx.room.** { *; }
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class * { *; }
-keep @androidx.room.Dao class * { *; }
-keep class app.gahomatherapy.agnihotramitra.model.** { *; }
-keep class app.gahomatherapy.agnihotramitra.db.** { *; }

# Keep Receivers and Services declared in AndroidManifest
-keep public class * extends android.content.BroadcastReceiver
-keep public class * extends android.app.Service
-keep class app.gahomatherapy.agnihotramitra.reciever.** { *; }

# Google Play Services & Maps
-keep class com.google.android.gms.** { *; }
-dontwarn com.google.android.gms.**
-keep class com.google.android.libraries.places.** { *; }
-dontwarn com.google.android.libraries.places.**

# TrueTime Library
-keep class com.instacart.library.truetime.** { *; }

# Firebase Crashlytics & Analytics
-keepattributes *Annotation*
-dontwarn com.google.firebase.**

# Strip verbose and debug logs in release builds
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
}
