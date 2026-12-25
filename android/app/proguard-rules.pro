# Solenne release ProGuard / R8 rules

# Keep app data models and entry points
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod,SourceFile,LineNumberTable
-keep class com.solenne.app.MainActivity { *; }
-keep class com.solenne.app.**Info { *; }
-keep class com.solenne.app.SavedPairing { *; }
-keep class com.solenne.app.PairingUriParams { *; }
-keep class com.solenne.app.SolenneSettings { *; }

# Keep WebView JS/WebMessage bridge interfaces
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}

# OkHttp / Okio optional platform refs
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn javax.annotation.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

# DataStore / Protobuf
-keepclassmembers class * extends androidx.datastore.preferences.protobuf.GeneratedMessageLite {
    <fields>;
}

# Keep ICU / AndroidX WebKit reflective lookups
-keep class androidx.webkit.** { *; }
-dontwarn android.icu.**
