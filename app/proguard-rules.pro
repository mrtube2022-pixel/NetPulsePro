# Keep Kotlinx Serialization models and generated serializers
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt

-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.netpulse.pro.**$$serializer { *; }
-keepclassmembers class com.netpulse.pro.** {
    *** Companion;
}
-keepclasseswithmembers class com.netpulse.pro.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep @kotlinx.serialization.Serializable class com.netpulse.pro.** { *; }

# Keep OkHttp3 / Okio optional references clean
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn javax.annotation.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

# Keep Android services and Activity
-keep public class com.netpulse.pro.MainActivity
-keep public class com.netpulse.pro.dns.SmartDnsVpnService
-keep public class com.netpulse.pro.monitor.LiveMonitorService
-keep public class com.netpulse.pro.turbolink.DualLinkDownloadService
