# Preserve line numbers & file names for readable Play Console crash reports
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Keep kotlinx.serialization models, companions & serializers
-keepattributes *Annotation*, InnerClasses, Signature, EnclosingMethod
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** { *** Companion; }
-keepclasseswithmembers class kotlinx.serialization.json.** { kotlinx.serialization.KSerializer serializer(...); }
-keep,includedescriptorclasses class com.rangevault.**$$serializer { *; }
-keepclassmembers class com.rangevault.** { *** Companion; }
-keepclasseswithmembers class com.rangevault.** { kotlinx.serialization.KSerializer serializer(...); }

# Preserve RangeVault manifest entry points (defense-in-depth alongside AAPT2 generated rules)
-keep class com.rangevault.app.MainActivity { *; }
-keep class com.rangevault.platform.RangeGeofenceReceiver { *; }
-keep class com.rangevault.platform.RangeBootReceiver { *; }

# Keep @Serializable enums intact for kotlinx.serialization reflection fallback
-keepclassmembers enum com.rangevault.** {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}
