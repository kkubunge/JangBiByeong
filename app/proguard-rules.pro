-keepattributes *Annotation*,InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.kkubunge.jangbibyeong.**$$serializer { *; }
-keepclassmembers class com.kkubunge.jangbibyeong.** {
    *** Companion;
}
-keepclasseswithmembers class com.kkubunge.jangbibyeong.** {
    kotlinx.serialization.KSerializer serializer(...);
}
