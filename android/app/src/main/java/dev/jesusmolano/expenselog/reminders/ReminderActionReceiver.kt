package dev.jesusmolano.expenselog.reminders

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationManagerCompat
import dev.jesusmolano.expenselog.ExpenseAppContainer
import dev.jesusmolano.expenselog.core.domain.Finance
import dev.jesusmolano.expenselog.core.domain.ReminderSchedule
import dev.jesusmolano.expenselog.core.model.AppLanguage
import dev.jesusmolano.expenselog.core.model.ExpenseOccurrence
import dev.jesusmolano.expenselog.core.model.ExpenseStore
import dev.jesusmolano.expenselog.core.model.OccurrenceStatus
import dev.jesusmolano.expenselog.data.LocalStoreReadResult
import kotlinx.coroutines.launch
import java.time.LocalDate

/**
 * Ejecuta en segundo plano y sin conexión las entregas de alarma y las acciones «Pagado» / «Mañana».
 * Revalida el estado real del cobro antes de disparar (H7) y solo marca entregado si se mostró (M6).
 */
class ReminderActionReceiver : BroadcastReceiver() {
    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        val pending = goAsync()
        val container = ExpenseAppContainer.get(context)
        val notificationId = intent.getIntExtra(ReminderAlarmScheduler.EXTRA_ID, 0)
        val key = intent.getStringExtra(ReminderAlarmScheduler.EXTRA_KEY).orEmpty()
        val title = intent.getStringExtra(ReminderAlarmScheduler.EXTRA_TITLE) ?: "Recordatorio"
        val body = intent.getStringExtra(ReminderAlarmScheduler.EXTRA_BODY).orEmpty()
        val channel =
            intent.getStringExtra(ReminderAlarmScheduler.EXTRA_CHANNEL)
                ?: ReminderChannelKind.CHARGES_DUE.channelId
        val templateId = intent.getStringExtra(ReminderAlarmScheduler.EXTRA_TEMPLATE_ID)
        val occurrenceDate = intent.getStringExtra(ReminderAlarmScheduler.EXTRA_OCCURRENCE_DATE)

        container.scope.launch {
            try {
                when (intent.action) {
                    ReminderAlarmScheduler.ACTION_FIRE -> {
                        val liveStore =
                            (container.localStorage.read(LocalDate.now()) as? LocalStoreReadResult.Loaded)?.envelope?.store
                                ?: container.expenseRepository.store.value
                        if (!templateId.isNullOrBlank() && !occurrenceDate.isNullOrBlank()) {
                            val tpl = liveStore.templates.firstOrNull { it.id == templateId } ?: return@launch
                            val globalPrefs = liveStore.preferences.reminders ?: ReminderSchedule.DEFAULT_PREFERENCES
                            val enabled = tpl.reminder?.enabled ?: globalPrefs.defaultEnabled
                            if (!enabled) return@launch
                            val occ = findOccurrence(liveStore, templateId, occurrenceDate) ?: return@launch
                            if (occ.status != OccurrenceStatus.DUE) return@launch
                        }
                        val shown =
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
                        if (shown && key.isNotBlank()) container.devicePrefs.markReminderDelivered(key)
                    }

                    ReminderAlarmScheduler.ACTION_MARK_PAID -> {
                        if (!templateId.isNullOrBlank() && !occurrenceDate.isNullOrBlank()) {
                            val store = container.expenseRepository.store.value
                            val occ = findOccurrence(store, templateId, occurrenceDate)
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

    private fun findOccurrence(
        store: ExpenseStore,
        templateId: String,
        occurrenceDate: String,
    ): ExpenseOccurrence? {
        val targetDate =
            store.overrides
                .firstOrNull { it.templateId == templateId && it.occurrenceDate == occurrenceDate }
                ?.dueDate
                ?: occurrenceDate
        return Finance
            .generateStoreOccurrences(store, targetDate, targetDate, AppLanguage.ES)
            .firstOrNull { it.template.id == templateId && it.occurrenceDate == occurrenceDate }
    }
}
