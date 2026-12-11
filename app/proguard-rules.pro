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
#-keepattributes SourceFile,LineNumberTable

# If you keep the line number information, uncomment this to
# hide the original source file name.
#-renamesourcefileattribute SourceFile

# WorkManager stores the worker's class name in its own database and
# instantiates it by reflection after the process dies — exactly the night
# guard's whole job. Its name and constructor must survive R8.
-keep class com.testarossa.overnight.GuardWorker {
    <init>(android.content.Context, androidx.work.WorkerParameters);
}
# The widget provider is named in the manifest; keep it explicit anyway.
-keep class com.testarossa.overnight.OvernightWidget { <init>(); }

# Found in CI, run 8, on the exact release APK: R8 full mode removed the
# no-arg constructor Room looks up by reflection, and the app died in the
# WorkManager initializer before its first frame
# (NoSuchMethodException: androidx.work.impl.WorkDatabase_Impl.<init> []).
# WorkManager 2.10's consumer rules do not cover this AGP. Keep the database,
# its generated implementation and DAOs by name.
-keep class androidx.work.impl.WorkDatabase { *; }
-keep class androidx.work.impl.WorkDatabase_Impl { *; }
-keep class androidx.work.impl.model.**_Impl { *; }
-keep class * extends androidx.room.RoomDatabase { *; }
-keep @androidx.room.Database class * { *; }
-keep class * extends androidx.work.ListenableWorker {
    <init>(android.content.Context, androidx.work.WorkerParameters);
}
-dontwarn androidx.room.**
