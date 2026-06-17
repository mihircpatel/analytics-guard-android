# Privacy Analytics VPN - ProGuard Rules

# Keep Room entities
-keep class com.privacyvpn.core.database.entity.** { *; }

# Keep VPN service
-keep class com.privacyvpn.core.network.PrivacyProxyVpnService { *; }
-keep class com.privacyvpn.core.network.tun.** { *; }

# Keep proxy server classes
-keep class com.privacyvpn.core.proxy.** { *; }
-keep class com.privacyvpn.core.proxy.tls.** { *; }

# Keep privacy transformer engine
-keep class com.privacyvpn.core.privacy.** { *; }

# Keep database
-keep class com.privacyvpn.core.database.** { *; }

# Keep Bouncy Castle
-keep class org.bouncycastle.** { *; }
-dontwarn org.bouncycastle.**

# Keep OkHttp
-dontwarn okhttp3.**
-dontwarn okio.**

# Keep Coroutines
-keepnames class kotlinx.coroutines.internal.MainDispatcherFactory {}
-keepnames class kotlinx.coroutines.CoroutineExceptionHandler {}

# Kotlin Serialization/Reflection
-keep class kotlin.Metadata { *; }
-keepclassmembers class kotlin.Metadata { *; }

# General Android
-keep public class * extends android.app.Service
-keep public class * extends android.content.BroadcastReceiver
-keep public class * extends android.app.Application

# Remove logging in release
-assumenosideeffects class android.util.Log {
    public static boolean isLoggable(java.lang.String, int);
    public static int v(...);
    public static int d(...);
    public static int i(...);
}
