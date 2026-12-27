# kotlinx.serialization
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class dev.jesusmolano.expenselog.**$$serializer { *; }
-keepclassmembers class dev.jesusmolano.expenselog.** {
    *** Companion;
}
-keepclasseswithmembers class dev.jesusmolano.expenselog.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# lib-recur
-dontwarn org.dmfs.rfc5545.**

# Ktor / Supabase
-dontwarn io.ktor.**
-dontwarn org.slf4j.**
-dontwarn java.lang.management.**
