# Keep kotlinx.serialization generated serializers and Companion objects
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.tagplay.**$$serializer { *; }
-keepclassmembers class com.tagplay.** {
    *** Companion;
}
-keepclasseswithmembers class com.tagplay.** {
    kotlinx.serialization.KSerializer serializer(...);
}
