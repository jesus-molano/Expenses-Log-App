package dev.jesusmolano.expenselog.reminders

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationManagerCompat
import dev.jesusmolano.expenselog.ExpenseAppContainer
import dev.jesusmolano.expenselog.core.domain.Finance
import dev.jesusmolano.expenselog.core.model.AppLanguage
import dev.jesusmolano.expenselog.core.model.OccurrenceStatus
import kotlinx.coroutines.launch

/**
 * Ejecuta en segundo plano y sin conexión las entregas de alarma y las acciones «Pagado» / «Mañana».
 */
class ReminderActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        val container = ExpenseAppContainer.get(context)
        val notificationId = intent.getIntExtra(ReminderAlarmScheduler.EXTRA_ID, 0)
        val key = intent.getStringExtra(ReminderAlarmScheduler.EXTRA_KEY).orEmpty()
        val title = intent.getStringExtra(ReminderAlarmScheduler.EXTRA_TITLE) ?: "Recordatorio"
        val body = intent.getStringExtra(ReminderAlarmScheduler.EXTRA_BODY).orEmpty()
        val channel = intent.getStringExtra(ReminderAlarmScheduler.EXTRA_CHANNEL)
            ?: ReminderChannelKind.CHARGES_DUE.channelId
        val templateId = intent.getStringExtra(ReminderAlarmScheduler.EXTRA_TEMPLATE_ID)
        val occurrenceDate = intent.getStringExtra(ReminderAlarmScheduler.EXTRA_OCCURRENCE_DATE)

        container.scope.launch {
            try {
                when (intent.action) {
                    ReminderAlarmScheduler.ACTION_FIRE -> {
                        ReminderAlarmScheduler.showNotification(
                            context,
                            key,
                            notificationId,
                            title,
                            body,
                            channel,
                            templateId,
                            occurrenceDate,
                        )
                        if (key.isNotBlank()) container.devicePrefs.markReminderDelivered(key)
                    }

                    ReminderAlarmScheduler.ACTION_MARK_PAID -> {
                        if (!templateId.isNullOrBlank() && !occurrenceDate.isNullOrBlank()) {
                            val store = container.expenseRepository.store.value
                            val occ = Finance.generateStoreOccurrences(store, occurrenceDate, occurrenceDate, AppLanguage.ES)
                                .firstOrNull { it.template.id == templateId && it.occurrenceDate == occurrenceDate }
                            if (occ != null && occ.status != OccurrenceStatus.PAID) {
                                container.expenseRepository.togglePaid(occ)
                            }
                        }
                        NotificationManagerCompat.from(context).cancel(notificationId)
                    }

                    ReminderAlarmScheduler.ACTION_SNOOZE -> {
                        NotificationManagerCompat.from(context).cancel(notificationId)
                        ReminderAlarmScheduler.scheduleSnooze(
                            context,
                            key,
                            notificationId,
                            title,
                            body,
                            channel,
                            templateId,
                            occurrenceDate,
                        )
                    }
                }
            } finally {
                pending.finish()
            }
        }
    }
}
