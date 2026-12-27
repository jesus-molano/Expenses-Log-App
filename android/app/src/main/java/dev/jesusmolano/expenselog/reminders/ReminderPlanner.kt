package dev.jesusmolano.expenselog.reminders

import dev.jesusmolano.expenselog.core.domain.BudgetCycles
import dev.jesusmolano.expenselog.core.domain.BudgetMonth
import dev.jesusmolano.expenselog.core.domain.Calendar
import dev.jesusmolano.expenselog.core.domain.Finance
import dev.jesusmolano.expenselog.core.domain.ReminderSchedule
import dev.jesusmolano.expenselog.core.model.AppLanguage
import dev.jesusmolano.expenselog.core.model.ExpenseStore
import dev.jesusmolano.expenselog.core.util.MoneyMath
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

enum class ReminderChannelKind(
    val channelId: String,
) {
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
 * Mira 7 días por adelantado (H6) para respetar `pushHour` y `timeZone` aunque la app esté cerrada.
 */
object ReminderPlanner {
    private const val LOOKAHEAD_DAYS = 6L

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
        val byKey = LinkedHashMap<String, PlannedReminder>()

        for (offset in 0L..LOOKAHEAD_DAYS) {
            val day = localToday.plusDays(offset)
            val triggerMillis = computeTriggerMillis(day, fireTime, zone, now, isToday = offset == 0L)

            // 1. Avisos de recibos próximos o del día de cargo.
            val occurrenceReminders = ReminderSchedule.buildOccurrenceReminders(store, day, AppLanguage.ES)
            for (item in occurrenceReminders) {
                val occ = item.occurrence
                val key = "occ:${occ.id}:${item.stage.wire}:${occ.estimatedChargeDate}"
                if (key in deliveredKeys || key in byKey) continue
                val body =
                    when (item.daysUntilCharge) {
                        0 -> "Cargo previsto hoy · ${MoneyMath.formatEur(occ.template.amount)}"
                        1 -> "Cargo previsto mañana · ${MoneyMath.formatEur(occ.template.amount)}"
                        else -> "En ${item.daysUntilCharge} días · ${MoneyMath.formatEur(occ.template.amount)}"
                    }
                byKey[key] =
                    PlannedReminder(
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
                val paydayMonth = BudgetMonth.paydayMonthOn(store.finance, day.toString())
                if (paydayMonth != null) {
                    val key = "payday:$paydayMonth"
                    if (key !in deliveredKeys && key !in byKey) {
                        byKey[key] =
                            PlannedReminder(
                                dedupeKey = key,
                                notificationId = key.hashCode(),
                                triggerAtMillis = triggerMillis,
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
                val activeMonthId = BudgetMonth.resolveActiveMonth(day.toString(), store.finance.monthClosures, cycle)
                val range = BudgetCycles.periodRange(activeMonthId, cycle)
                val occs = Finance.occurrencesDueBetween(store, range.start, range.end, AppLanguage.ES)
                val status = BudgetMonth.monthCloseStatus(occs, activeMonthId, cycle)
                val payday = BudgetCycles.configuredPayday(store.finance, activeMonthId)
                if (BudgetMonth.shouldSuggestCloseWithLeftovers(status, day.toString(), payday, cycle)) {
                    val key = "month-close:$activeMonthId"
                    if (key !in deliveredKeys && key !in byKey) {
                        byKey[key] =
                            PlannedReminder(
                                dedupeKey = key,
                                notificationId = key.hashCode(),
                                triggerAtMillis = triggerMillis,
                                title = "Cierre de mes",
                                body = "Quedan ${status.pendingCount} recibos (${MoneyMath.formatEur(status.pendingTotal)}) por resolver.",
                                channel = ReminderChannelKind.MONTH_REMINDERS,
                            )
                    }
                } else if (
                    BudgetMonth.shouldSuggestAdvance(status, day.toString(), payday, cycle) &&
                    Finance.getMonthlySavingsTarget(store.finance, activeMonthId) > 0.0 &&
                    Finance.getMonthlySavingsAmount(store.finance, activeMonthId) <= 0.0
                ) {
                    val key = "month-close-savings:$activeMonthId"
                    if (key !in deliveredKeys && key !in byKey) {
                        byKey[key] =
                            PlannedReminder(
                                dedupeKey = key,
                                notificationId = key.hashCode(),
                                triggerAtMillis = triggerMillis,
                                title = "Cierre de mes",
                                body = "Todo al día. Buen momento para apartar el ahorro y cerrar el mes.",
                                channel = ReminderChannelKind.MONTH_REMINDERS,
                            )
                    }
                }
            }
        }

        return byKey.values.toList()
    }

    private fun computeTriggerMillis(
        date: LocalDate,
        time: LocalTime,
        zone: ZoneId,
        now: Instant,
        isToday: Boolean,
    ): Long {
        val candidate = ZonedDateTime.of(date, time, zone).toInstant()
        return if (!isToday || candidate.isAfter(now)) {
            candidate.toEpochMilli()
        } else {
            now.plusSeconds(15).toEpochMilli()
        }
    }

    fun validZoneId(raw: String?): ZoneId = if (Calendar.isValidTimeZone(raw)) ZoneId.of(raw) else ZoneId.systemDefault()
}
