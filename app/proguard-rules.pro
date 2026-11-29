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

# Keep line numbers for crash diagnostics
-keepattributes SourceFile,LineNumberTable

# Gson / TypeToken (Room TypeConverter, BackupHelper, AlarmScheduler)
-keepattributes Signature, *Annotation*, InnerClasses, EnclosingMethod
-keep class com.google.gson.reflect.TypeToken { *; }
-keep class * extends com.google.gson.reflect.TypeToken
-keep class com.google.gson.stream.** { *; }
-keep class com.google.gson.annotations.** { *; }

# Data models & DTOs serialized via Gson (Room Converters, Backup/Restore, Alarm Execution)
-keep class com.example.data.model.** { *; }
-keep class com.example.data.local.BackupData { *; }
-keep class com.example.data.local.ExportResult { *; }
-keep class com.example.alarm.AppExecutionState { *; }
-keep class com.example.alarm.PlaybackState { *; }
-keep class com.example.domain.alarm.** { *; }

# Strip verbose, debug, info, and warning logs in release builds
-assumenosideeffects class android.util.Log {
    public static boolean isLoggable(java.lang.String, int);
    public static int v(...);
    public static int d(...);
    public static int i(...);
    public static int w(...);
}

