# ProGuard/R8 rules for the Shared Calendar Sync app.
# The app is small and uses Firebase/WorkManager which ship their own consumer rules,
# so nothing extra is required for a debug or non-minified release build.
# If you enable minification (isMinifyEnabled = true), keep model classes used by Firestore:

-keepclassmembers class com.woojin.sharedcalendar.data.** {
    <fields>;
    <init>();
}
