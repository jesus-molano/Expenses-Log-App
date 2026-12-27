package dev.jesusmolano.expenselog.reminders

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import dev.jesusmolano.expenselog.MainActivity
import dev.jesusmolano.expenselog.R
import dev.jesusmolano.expenselog.core.model.ExpenseStore
import dev.jesusmolano.expenselog.data.DevicePrefs
import kotlinx.coroutines.runBlocking
import java.time.Instant
import java.util.concurrent.TimeUnit

object ReminderAlarmScheduler {
    const val ACTION_FIRE = "dev.jesusmolano.expenselog.ACTION_FIRE_REMINDER"
    const val ACTION_MARK_PAID = "dev.jesusmolano.expenselog.ACTION_MARK_PAID"
    const val ACTION_SNOOZE = "dev.jesusmolano.expenselog.ACTION_SNOOZE"

    const val EXTRA_KEY = "extra_key"
    const val EXTRA_ID = "extra_id"
    const val EXTRA_TITLE = "extra_title"
    const val EXTRA_BODY = "extra_body"
    const val EXTRA_CHANNEL = "extra_channel"
    const val EXTRA_TEMPLATE_ID = "extra_template_id"
    const val EXTRA_OCCURRENCE_DATE = "extra_occurrence_date"

    private const val DAILY_WORK_NAME = "expense_log_reminder_reconcile"

    fun ensureChannels(context: Context) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val charges =
            NotificationChannel(
                ReminderChannelKind.CHARGES_DUE.channelId,
                "Cobros próximos",
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply {
                description = "Avisos antes de un recibo y el día de cargo previsto"
            }
        val month =
            NotificationChannel(
                ReminderChannelKind.MONTH_REMINDERS.channelId,
                "Nómina y cierre de mes",
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply {
                description = "Recordatorios del día de cobro y cierre mensual"
            }
        manager.createNotificationChannel(charges)
        manager.createNotificationChannel(month)
    }

    fun scheduleDailyReconcile(context: Context) {
        val req = PeriodicWorkRequestBuilder<ReminderReconcileWorker>(24, TimeUnit.HOURS).build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            DAILY_WORK_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            req,
        )
    }

    fun reconcile(
        context: Context,
        store: ExpenseStore,
        deliveredKeys: Set<String>,
        devicePrefs: DevicePrefs? = null,
        now: Instant = Instant.now(),
    ) {
        ensureChannels(context)
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val planned = ReminderPlanner.plan(store, now, deliveredKeys)
        val nextIds = planned.map { it.notificationId }.toSet()

        // Cancela alarmas obsoletas (pagadas, saltadas, borradas o silenciadas) — H7.
        val previousIds =
            devicePrefs?.let {
                runCatching { runBlocking { it.current().scheduledReminderIds.mapNotNull(String::toIntOrNull) } }
                    .getOrDefault(emptyList())
            }.orEmpty()
        for (oldId in previousIds) {
            if (oldId !in nextIds) {
                val cancelIntent = Intent(context, ReminderActionReceiver::class.java).apply { action = ACTION_FIRE }
                val existing =
                    PendingIntent.getBroadcast(
                        context,
                        oldId,
                        cancelIntent,
                        PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
                    )
                if (existing != null) {
                    alarmManager.cancel(existing)
                    existing.cancel()
                }
            }
        }

        for (item in planned) {
            val intent =
                Intent(context, ReminderActionReceiver::class.java).apply {
                    action = ACTION_FIRE
                    putExtra(EXTRA_KEY, item.dedupeKey)
                    putExtra(EXTRA_ID, item.notificationId)
                    putExtra(EXTRA_TITLE, item.title)
                    putExtra(EXTRA_BODY, item.body)
                    putExtra(EXTRA_CHANNEL, item.channel.channelId)
                    item.templateId?.let { putExtra(EXTRA_TEMPLATE_ID, it) }
                    item.occurrenceDate?.let { putExtra(EXTRA_OCCURRENCE_DATE, it) }
                }
            val pi =
                PendingIntent.getBroadcast(
                    context,
                    item.notificationId,
                    intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, item.triggerAtMillis, pi)
        }

        devicePrefs?.let {
            runCatching { runBlocking { it.setScheduledReminderIds(nextIds) } }
        }
    }

    fun scheduleSnooze(
        context: Context,
        key: String,
        notificationId: Int,
        title: String,
        body: String,
        channelId: String,
        templateId: String?,
        occurrenceDate: String?,
    ) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val triggerAt = System.currentTimeMillis() + TimeUnit.HOURS.toMillis(24)
        val intent =
            Intent(context, ReminderActionReceiver::class.java).apply {
                action = ACTION_FIRE
                putExtra(EXTRA_KEY, "$key:snooze")
                putExtra(EXTRA_ID, notificationId)
                putExtra(EXTRA_TITLE, title)
                putExtra(EXTRA_BODY, body)
                putExtra(EXTRA_CHANNEL, channelId)
                templateId?.let { putExtra(EXTRA_TEMPLATE_ID, it) }
                occurrenceDate?.let { putExtra(EXTRA_OCCURRENCE_DATE, it) }
            }
        val pi =
            PendingIntent.getBroadcast(
                context,
                notificationId + 1,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
    }

    /**
     * Devuelve `true` solo si la notificación se entregó realmente (M6: evita marcar entregada sin permiso).
     */
    fun showNotification(
        context: Context,
        key: String,
        notificationId: Int,
        title: String,
        body: String,
        channelId: String,
        templateId: String? = null,
        occurrenceDate: String? = null,
    ): Boolean {
        ensureChannels(context)
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return false
        }

        val openAppIntent =
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            }
        val openPi =
            PendingIntent.getActivity(
                context,
                notificationId,
                openAppIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )

        val builder =
            NotificationCompat
                .Builder(context, channelId)
                .setSmallIcon(R.drawable.ic_stat_expenselog)
                .setContentTitle(title)
                .setContentText(body)
                .setAutoCancel(true)
                .setContentIntent(openPi)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)

        if (!templateId.isNullOrBlank() && !occurrenceDate.isNullOrBlank()) {
            val paidIntent =
                Intent(context, ReminderActionReceiver::class.java).apply {
                    action = ACTION_MARK_PAID
                    putExtra(EXTRA_ID, notificationId)
                    putExtra(EXTRA_TEMPLATE_ID, templateId)
                    putExtra(EXTRA_OCCURRENCE_DATE, occurrenceDate)
                }
            val paidPi =
                PendingIntent.getBroadcast(
                    context,
                    notificationId + 2,
                    paidIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
            val snoozeIntent =
                Intent(context, ReminderActionReceiver::class.java).apply {
                    action = ACTION_SNOOZE
                    putExtra(EXTRA_KEY, key)
                    putExtra(EXTRA_ID, notificationId)
                    putExtra(EXTRA_TITLE, title)
                    putExtra(EXTRA_BODY, body)
                    putExtra(EXTRA_CHANNEL, channelId)
                    putExtra(EXTRA_TEMPLATE_ID, templateId)
                    putExtra(EXTRA_OCCURRENCE_DATE, occurrenceDate)
                }
            val snoozePi =
                PendingIntent.getBroadcast(
                    context,
                    notificationId + 3,
                    snoozeIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
            builder.addAction(0, "Pagado", paidPi)
            builder.addAction(0, "Mañana", snoozePi)
        }

        NotificationManagerCompat.from(context).notify(notificationId, builder.build())
        return true
    }

    fun sendTestNotification(context: Context): Boolean = showNotification(
        context = context,
        key = "test:${System.currentTimeMillis()}",
        notificationId = 9001,
        title = "Expense Log · Prueba de aviso",
        body = "Los avisos locales offline están activos en este dispositivo.",
        channelId = ReminderChannelKind.CHARGES_DUE.channelId,
    )
}
