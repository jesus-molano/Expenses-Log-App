package dev.jesusmolano.expenselog.reminders

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import dev.jesusmolano.expenselog.ExpenseAppContainer
import kotlinx.coroutines.launch

/**
 * Recalcula alarmas y el worker diario tras reiniciar, cambiar hora/zona o actualizar la app.
 */
class ReminderRescheduleReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val allowed = setOf(
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
        )
        if (intent.action !in allowed) return
        val pending = goAsync()
        val container = ExpenseAppContainer.get(context)
        container.scope.launch {
            try {
                ReminderAlarmScheduler.scheduleDailyReconcile(context)
                val prefs = container.devicePrefs.current()
                ReminderAlarmScheduler.reconcile(
                    context,
                    container.expenseRepository.store.value,
                    prefs.deliveredReminders,
                    container.devicePrefs,
                )
            } finally {
                pending.finish()
            }
        }
    }
}
