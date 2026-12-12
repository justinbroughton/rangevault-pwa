# Keep kotlinx.serialization models & serializers
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** { *** Companion; }
-keepclasseswithmembers class kotlinx.serialization.json.** { kotlinx.serialization.KSerializer serializer(...); }
-keep,includedescriptorclasses class com.rangevault.**$$serializer { *; }
-keepclassmembers class com.rangevault.** { *** Companion; }
-keepclasseswithmembers class com.rangevault.** { kotlinx.serialization.KSerializer serializer(...); }
