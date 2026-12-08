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

# ---- Radio_Timer (Tur 5 T10) ----
# Okunabilir stack trace (mapping.txt ile birlikte arşivlenir).
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
# Ek kural gerekmiyor: yansıma/Gson yok (org.json platformda). Room (AppDatabase_Impl), Media3, Material,
# AppCompat ve core-splashscreen tüketici kurallarını AAR'larında taşıyor; manifest bileşenleri, layout'taki
# özel View'lar ve android:onClick metotları AAPT keep kurallarıyla korunuyor.
