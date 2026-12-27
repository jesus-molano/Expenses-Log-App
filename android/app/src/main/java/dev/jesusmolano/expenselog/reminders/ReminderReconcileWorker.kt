package dev.jesusmolano.expenselog.reminders

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import dev.jesusmolano.expenselog.ExpenseAppContainer
import dev.jesusmolano.expenselog.widget.ExpenseGlanceWidget

/**
 * Reconciliación diaria en `WorkManager`: reprograma alarmas y refresca el widget de inicio.
 */
class ReminderReconcileWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val container = ExpenseAppContainer.get(applicationContext)
        val prefs = container.devicePrefs.current()
        ReminderAlarmScheduler.reconcile(
            applicationContext,
            container.expenseRepository.store.value,
            prefs.deliveredReminders,
            container.devicePrefs,
        )
        ExpenseGlanceWidget.refreshAll(applicationContext)
        return Result.success()
    }
}
