package dev.jesusmolano.expenselog.core.domain

import dev.jesusmolano.expenselog.core.model.AppLanguage
import dev.jesusmolano.expenselog.core.model.CustomRecurrenceUnit
import dev.jesusmolano.expenselog.core.model.ExpenseOccurrence
import dev.jesusmolano.expenselog.core.model.ExpenseReminderSettings
import dev.jesusmolano.expenselog.core.model.ExpenseStore
import dev.jesusmolano.expenselog.core.model.ExpenseTemplate
import dev.jesusmolano.expenselog.core.model.OccurrenceStatus
import dev.jesusmolano.expenselog.core.model.RecurrenceFrequency
import dev.jesusmolano.expenselog.core.model.RecurrenceRule
import dev.jesusmolano.expenselog.core.model.ReminderPreferences
import dev.jesusmolano.expenselog.core.util.IsoTimestamps
import java.time.LocalDate
import kotlin.math.abs

enum class ReminderStage(
    val wire: String,
    val order: Int,
) {
    CHARGE_CHECK("charge_check", 0),
    CHARGE_DAY("charge_day", 1),
    BEFORE("before", 2),
}

data class ResolvedReminder(
    val enabled: Boolean,
    val daysBeforeCharge: Int,
    val fromTemplate: Boolean,
)

data class ScheduledReminder(
    val stage: ReminderStage,
    val occurrence: ExpenseOccurrence,
    val daysUntilCharge: Int,
)

data class MonthCloseNotice(
    val monthId: String,
    val nextMonthId: String,
    val paidCount: Int,
)

data class PaydayNotice(
    val monthId: String,
    val pendingCount: Int,
    val pendingTotal: Double,
)

object ReminderSchedule {
    val SHORT_CYCLE_LEAD_DAYS = listOf(1, 2, 3, 4, 5)
    val LONG_CYCLE_LEAD_DAYS = listOf(7, 14, 30)
    val LONG_CYCLE_FORM_LEAD_DAYS = listOf(1, 3, 7, 14, 30)
    const val MAX_REMINDER_LEAD_DAYS = 30
    const val CHARGE_CHECK_WINDOW_DAYS = 3

    val DEFAULT_PREFERENCES =
        ReminderPreferences(
            defaultEnabled = false,
            defaultDaysBefore = 3,
            longCycleDaysBefore = 14,
            onChargeDay = true,
            askIfCharged = true,
            monthClose = false,
            payday = false,
            pushHour = 8,
            timeZone = Calendar.APP_TIME_ZONE,
            updatedAt = IsoTimestamps.EPOCH,
        )

    fun clampLeadDays(
        value: Int?,
        fallback: Int = 3,
    ): Int = (value ?: fallback).coerceIn(1, MAX_REMINDER_LEAD_DAYS)

    fun isLongCycleRecurrence(rule: RecurrenceRule): Boolean {
        if (rule.frequency == RecurrenceFrequency.QUARTERLY || rule.frequency == RecurrenceFrequency.YEARLY) return true
        if (rule.frequency != RecurrenceFrequency.CUSTOM) return false
        val interval = maxOf(rule.interval ?: 1, 1)
        val unit = rule.unit ?: CustomRecurrenceUnit.MONTH
        return unit == CustomRecurrenceUnit.YEAR || (unit == CustomRecurrenceUnit.MONTH && interval >= 3)
    }

    fun leadDayOptions(rule: RecurrenceRule): List<Int> =
        if (isLongCycleRecurrence(rule)) LONG_CYCLE_FORM_LEAD_DAYS else SHORT_CYCLE_LEAD_DAYS

    fun snapLeadDays(
        rule: RecurrenceRule,
        days: Int,
    ): Int = leadDayOptions(rule).minBy { abs(it - days) }

    fun resolvePreferences(store: ExpenseStore): ReminderPreferences = store.preferences.reminders ?: DEFAULT_PREFERENCES

    fun resolveTemplateReminder(
        template: ExpenseTemplate,
        preferences: ReminderPreferences,
    ): ResolvedReminder {
        template.reminder?.let {
            return ResolvedReminder(it.enabled, clampLeadDays(it.daysBeforeCharge), fromTemplate = true)
        }
        return ResolvedReminder(
            enabled = preferences.defaultEnabled,
            daysBeforeCharge =
                if (isLongCycleRecurrence(template.recurrence)) {
                    preferences.longCycleDaysBefore
                } else {
                    preferences.defaultDaysBefore
                },
            fromTemplate = false,
        )
    }

    fun toggledTemplateReminder(
        template: ExpenseTemplate,
        preferences: ReminderPreferences,
    ): ExpenseReminderSettings {
        val current = resolveTemplateReminder(template, preferences)
        return ExpenseReminderSettings(enabled = !current.enabled, daysBeforeCharge = current.daysBeforeCharge)
    }

    fun stageFor(
        daysUntilCharge: Int,
        leadDays: Int,
        preferences: ReminderPreferences,
    ): ReminderStage? =
        when {
            daysUntilCharge == 0 && preferences.onChargeDay -> {
                ReminderStage.CHARGE_DAY
            }

            daysUntilCharge in 0..leadDays -> {
                ReminderStage.BEFORE
            }

            daysUntilCharge < 0 && daysUntilCharge >= -CHARGE_CHECK_WINDOW_DAYS && preferences.askIfCharged -> {
                ReminderStage.CHARGE_CHECK
            }

            else -> {
                null
            }
        }

    fun buildOccurrenceReminders(
        store: ExpenseStore,
        today: LocalDate,
        language: AppLanguage = store.preferences.language,
    ): List<ScheduledReminder> {
        val preferences = resolvePreferences(store)
        val todayKey = today.toString()
        val templatesById = store.templates.associateBy { it.id }
        val from = today.minusDays((CHARGE_CHECK_WINDOW_DAYS + Holidays.MAX_CHARGE_DELAY_DAYS).toLong()).toString()
        val to = today.plusDays(MAX_REMINDER_LEAD_DAYS.toLong()).toString()

        return Finance
            .occurrencesDueBetween(store, from, to, language)
            .mapNotNull { occurrence ->
                if (occurrence.status != OccurrenceStatus.DUE) return@mapNotNull null
                val template = templatesById[occurrence.template.id] ?: return@mapNotNull null
                if (!template.active) return@mapNotNull null
                val reminder = resolveTemplateReminder(template, preferences)
                if (!reminder.enabled) return@mapNotNull null

                val daysUntil = Calendar.daysBetween(todayKey, occurrence.estimatedChargeDate)
                val stage = stageFor(daysUntil, reminder.daysBeforeCharge, preferences) ?: return@mapNotNull null
                val dismissed = occurrence.override?.reminderDismissedChargeDate == occurrence.estimatedChargeDate
                if (dismissed && stage != ReminderStage.CHARGE_CHECK) return@mapNotNull null
                ScheduledReminder(stage, occurrence, daysUntil)
            }.sortedWith(
                compareBy({ it.stage.order }, { it.daysUntilCharge }, { it.occurrence.dueDate }),
            )
    }

    fun buildMonthCloseNotice(
        store: ExpenseStore,
        today: String,
        language: AppLanguage = AppLanguage.ES,
    ): MonthCloseNotice? {
        val context = BudgetMonth.buildMonthContext(store, today, language)
        if (context.activeMonthId != context.calendarMonthId) return null
        if (!BudgetMonth.shouldSuggestAdvance(context.closeStatus, today, context.payday, context.cycle)) return null
        return MonthCloseNotice(context.calendarMonthId, context.nextMonthId, context.closeStatus.paidCount)
    }

    fun buildPaydayNotice(
        store: ExpenseStore,
        today: String,
        language: AppLanguage = AppLanguage.ES,
    ): PaydayNotice? {
        val monthId = BudgetMonth.paydayMonthOn(store.finance, today) ?: return null
        val range = BudgetCycles.periodRange(monthId, BudgetCycles.resolve(store.finance))
        val pending =
            Pending.monthPendingSummary(
                Finance.occurrencesDueBetween(store, range.start, range.end, language),
                monthId,
                range,
            )
        return PaydayNotice(monthId, pending.count, pending.total)
    }

    fun countAttentionOccurrences(
        store: ExpenseStore,
        today: LocalDate,
        language: AppLanguage = AppLanguage.ES,
    ): Int {
        val todayKey = today.toString()
        val cycle = BudgetCycles.resolve(store.finance)
        val from =
            BudgetCycles
                .periodRange(
                    BudgetCycles.addMonthId(BudgetCycles.periodIdOf(todayKey, cycle), -1),
                    cycle,
                ).start
        val templateIds = store.templates.map { it.id }.toSet()
        return Finance
            .occurrencesDueBetween(store, from, todayKey, language)
            .count { it.status == OccurrenceStatus.DUE && it.template.id in templateIds }
    }
}
