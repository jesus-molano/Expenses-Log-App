package dev.jesusmolano.expenselog.reminders

import dev.jesusmolano.expenselog.core.domain.BudgetCycles
import dev.jesusmolano.expenselog.core.domain.BudgetMonth
import dev.jesusmolano.expenselog.core.domain.Calendar
import dev.jesusmolano.expenselog.core.domain.ReminderSchedule
import dev.jesusmolano.expenselog.core.model.AppLanguage
import dev.jesusmolano.expenselog.core.model.ExpenseStore
import dev.jesusmolano.expenselog.core.util.MoneyMath
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

enum class ReminderChannelKind(val channelId: String) {
    CHARGES_DUE("charges_due"),
    MONTH_REMINDERS("month_reminders"),
}

data class PlannedReminder(
    val dedupeKey: String,
    val notificationId: Int,
    val triggerAtMillis: Long,
    val title: String,
    val body: String,
    val channel: ReminderChannelKind,
    val templateId: String? = null,
    val occurrenceDate: String? = null,
)

/**
 * Planificador puro y testable de avisos locales offline (`AlarmManager` inexacto).
 * Respeta `pushHour`, `timeZone` y las claves ya entregadas en `deliveredReminders`.
 */
object ReminderPlanner {
    fun plan(
        store: ExpenseStore,
        now: Instant,
        deliveredKeys: Set<String> = emptySet(),
        fallbackZoneId: ZoneId = ZoneId.systemDefault(),
    ): List<PlannedReminder> {
        val prefs = store.preferences.reminders ?: ReminderSchedule.DEFAULT_PREFERENCES
        val zone = runCatching { ZoneId.of(prefs.timeZone) }.getOrDefault(fallbackZoneId)
        val localToday = now.atZone(zone).toLocalDate()
        val fireTime = LocalTime.of(prefs.pushHour.coerceIn(0, 23), 0)
        val planned = mutableListOf<PlannedReminder>()

        // 1. Avisos de recibos próximos o del día de cargo.
        val occurrenceReminders = ReminderSchedule.buildOccurrenceReminders(store, localToday, AppLanguage.ES)
        for (item in occurrenceReminders) {
            val occ = item.occurrence
            val key = "occ:${occ.id}:${item.stage.wire}:${occ.estimatedChargeDate}"
            if (key in deliveredKeys) continue
            val triggerMillis = computeTriggerMillis(localToday, fireTime, zone, now)
            val body = when (item.daysUntilCharge) {
                0 -> "Cargo previsto hoy · ${MoneyMath.formatEur(occ.template.amount)}"
                1 -> "Cargo previsto mañana · ${MoneyMath.formatEur(occ.template.amount)}"
                else -> "En ${item.daysUntilCharge} días · ${MoneyMath.formatEur(occ.template.amount)}"
            }
            planned += PlannedReminder(
                dedupeKey = key,
                notificationId = key.hashCode(),
                triggerAtMillis = triggerMillis,
                title = occ.template.name,
                body = body,
                channel = ReminderChannelKind.CHARGES_DUE,
                templateId = occ.template.id,
                occurrenceDate = occ.occurrenceDate,
            )
        }

        // 2. Día de cobro de nómina.
        if (prefs.payday) {
            val paydayMonth = BudgetMonth.paydayMonthOn(store.finance, localToday.toString())
            if (paydayMonth != null) {
                val key = "payday:$paydayMonth"
                if (key !in deliveredKeys) {
                    planned += PlannedReminder(
                        dedupeKey = key,
                        notificationId = key.hashCode(),
                        triggerAtMillis = computeTriggerMillis(localToday, fireTime, zone, now),
                        title = "Día de cobro",
                        body = "Confirma la nómina de $paydayMonth en Expense Log.",
                        channel = ReminderChannelKind.MONTH_REMINDERS,
                    )
                }
            }
        }

        // 3. Cierre de mes con recibos pendientes.
        if (prefs.monthClose) {
            val cycle = BudgetCycles.resolve(store.finance)
            val activeMonthId = BudgetMonth.resolveActiveMonth(localToday.toString(), store.finance.monthClosures, cycle)
            val range = BudgetCycles.periodRange(activeMonthId, cycle)
            val occs = dev.jesusmolano.expenselog.core.domain.Finance.occurrencesDueBetween(store, range.start, range.end, AppLanguage.ES)
            val status = BudgetMonth.monthCloseStatus(occs, activeMonthId, cycle)
            val payday = BudgetCycles.configuredPayday(store.finance, activeMonthId)
            if (BudgetMonth.shouldSuggestCloseWithLeftovers(status, localToday.toString(), payday, cycle)) {
                val key = "month-close:$activeMonthId"
                if (key !in deliveredKeys) {
                    planned += PlannedReminder(
                        dedupeKey = key,
                        notificationId = key.hashCode(),
                        triggerAtMillis = computeTriggerMillis(localToday, fireTime, zone, now),
                        title = "Cierre de mes",
                        body = "Quedan ${status.pendingCount} recibos (${MoneyMath.formatEur(status.pendingTotal)}) por resolver.",
                        channel = ReminderChannelKind.MONTH_REMINDERS,
                    )
                }
            }
        }

        return planned
    }

    private fun computeTriggerMillis(
        date: LocalDate,
        time: LocalTime,
        zone: ZoneId,
        now: Instant,
    ): Long {
        val candidate = ZonedDateTime.of(date, time, zone).toInstant()
        // Si ya pasó la hora configurada hoy, se programa unos segundos después para entregarse hoy.
        return if (candidate.isAfter(now)) candidate.toEpochMilli() else now.plusSeconds(15).toEpochMilli()
    }

    fun validZoneId(raw: String?): ZoneId = if (Calendar.isValidTimeZone(raw)) ZoneId.of(raw) else ZoneId.systemDefault()
}
