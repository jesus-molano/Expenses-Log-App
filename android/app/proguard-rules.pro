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

# WorkManager / Glance / Receivers
-keep class dev.jesusmolano.expenselog.reminders.ReminderReconcileWorker { *; }
-keep class dev.jesusmolano.expenselog.reminders.ReminderActionReceiver { *; }
-keep class dev.jesusmolano.expenselog.reminders.ReminderRescheduleReceiver { *; }
-keep class dev.jesusmolano.expenselog.widget.ExpenseGlanceWidgetReceiver { *; }
-dontwarn com.google.mlkit.genai.**
