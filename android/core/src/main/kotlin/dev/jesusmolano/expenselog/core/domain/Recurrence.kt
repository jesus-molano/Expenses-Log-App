package dev.jesusmolano.expenselog.core.domain

import dev.jesusmolano.expenselog.core.model.AppLanguage
import dev.jesusmolano.expenselog.core.model.CustomRecurrenceUnit
import dev.jesusmolano.expenselog.core.model.DraftExpense
import dev.jesusmolano.expenselog.core.model.ExpenseAmountChange
import dev.jesusmolano.expenselog.core.model.ExpenseOccurrence
import dev.jesusmolano.expenselog.core.model.ExpenseOccurrenceOverride
import dev.jesusmolano.expenselog.core.model.ExpensePause
import dev.jesusmolano.expenselog.core.model.ExpenseTemplate
import dev.jesusmolano.expenselog.core.model.OccurrenceStatus
import dev.jesusmolano.expenselog.core.model.RecurrenceFrequency
import dev.jesusmolano.expenselog.core.model.RecurrenceRule
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonPrimitive
import org.dmfs.rfc5545.DateTime
import org.dmfs.rfc5545.recur.Freq
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import org.dmfs.rfc5545.recur.RecurrenceRule as RfcRecurrenceRule

data class ScheduleSpec(
    val startDate: String,
    val endDate: String? = null,
    val dueDay: Int,
    val recurrence: RecurrenceRule,
    val pauses: List<ExpensePause>? = null,
)

fun ExpenseTemplate.toScheduleSpec(): ScheduleSpec = ScheduleSpec(startDate, endDate, dueDay, recurrence, pauses)

fun DraftExpense.toScheduleSpec(defaultStartDate: String): ScheduleSpec = ScheduleSpec(Calendar.normalizeDateOnly(startDate) ?: defaultStartDate, endDate, dueDay, recurrence, null)

object Recurrence {
    private const val MAX_RRULE_DATES = 1000

    private fun nextDate(
        date: LocalDate,
        rule: RecurrenceRule,
    ): LocalDate {
        val interval = maxOf(rule.interval ?: 1, 1).toLong()
        return when (rule.frequency) {
            RecurrenceFrequency.MONTHLY -> {
                date.plusMonths(interval)
            }

            RecurrenceFrequency.QUARTERLY -> {
                date.plusMonths(interval * 3)
            }

            RecurrenceFrequency.YEARLY -> {
                date.plusYears(interval)
            }

            RecurrenceFrequency.CUSTOM -> {
                when (rule.unit ?: CustomRecurrenceUnit.MONTH) {
                    CustomRecurrenceUnit.DAY -> date.plusDays(interval)
                    CustomRecurrenceUnit.WEEK -> date.plusWeeks(interval)
                    CustomRecurrenceUnit.YEAR -> date.plusYears(interval)
                    CustomRecurrenceUnit.MONTH -> date.plusMonths(interval)
                }
            }

            else -> {
                date.plusMonths(1)
            }
        }
    }

    private fun dateForRule(
        date: LocalDate,
        spec: ScheduleSpec,
    ): LocalDate {
        val rule = spec.recurrence
        if (rule.frequency == RecurrenceFrequency.ONCE) return date
        if (rule.frequency == RecurrenceFrequency.CUSTOM &&
            (rule.unit == CustomRecurrenceUnit.DAY || rule.unit == CustomRecurrenceUnit.WEEK)
        ) {
            return date
        }
        return Calendar.buildDateWithDay(date, spec.dueDay)
    }

    private fun rruleDates(
        spec: ScheduleSpec,
        from: LocalDate,
        to: LocalDate,
    ): List<String> {
        val raw =
            spec.recurrence.rrule
                ?.trim()
                ?.takeIf { it.isNotEmpty() } ?: return emptyList()
        return runCatching {
            val lines = raw.lines().map { it.trim() }.filter { it.isNotEmpty() }
            var dtStartDate = Calendar.parseDateOrNull(spec.startDate) ?: from
            var ruleLine: String? = null
            for (line in lines) {
                when {
                    line.startsWith("DTSTART", ignoreCase = true) -> {
                        val value = line.substringAfter(":", "")
                        if (value.length >= 8) {
                            val y = value.substring(0, 4).toIntOrNull()
                            val m = value.substring(4, 6).toIntOrNull()
                            val d = value.substring(6, 8).toIntOrNull()
                            if (y != null && m != null && d != null) {
                                dtStartDate = LocalDate.of(y, m, d)
                            }
                        }
                    }

                    line.startsWith("RRULE:", ignoreCase = true) -> {
                        ruleLine = line.substringAfter(":")
                    }

                    line.startsWith("FREQ=", ignoreCase = true) -> {
                        ruleLine = line
                    }
                }
            }
            val rruleBody = ruleLine ?: return emptyList()
            val parsedRule = RfcRecurrenceRule(rruleBody)
            // Rechaza reglas sub-diarias (hora/minuto/segundo) para evitar expansión masiva.
            val freq = parsedRule.freq
            if (freq == Freq.HOURLY || freq == Freq.MINUTELY || freq == Freq.SECONDLY) return emptyList()
            if (parsedRule.getByPart(RfcRecurrenceRule.Part.BYHOUR)?.size ?: 0 > 1 ||
                parsedRule.getByPart(RfcRecurrenceRule.Part.BYMINUTE)?.size ?: 0 > 1 ||
                parsedRule.getByPart(RfcRecurrenceRule.Part.BYSECOND)?.size ?: 0 > 1
            ) {
                return emptyList()
            }

            val startDt = DateTime(dtStartDate.year, dtStartDate.monthValue - 1, dtStartDate.dayOfMonth)
            val iterator = parsedRule.iterator(startDt)
            val result = LinkedHashSet<String>()
            var count = 0
            while (iterator.hasNext() && count < MAX_RRULE_DATES) {
                val next = iterator.nextDateTime()
                val candidate = LocalDate.of(next.year, next.month + 1, next.dayOfMonth)
                if (candidate.isAfter(to)) break
                count += 1
                if (!candidate.isBefore(from)) {
                    val anchored = Calendar.buildDateWithDay(candidate, spec.dueDay)
                    result += anchored.toString()
                }
            }
            result.toList().sorted()
        }.getOrDefault(emptyList())
    }

    private fun annualTemplateDates(
        spec: ScheduleSpec,
        from: LocalDate,
        to: LocalDate,
    ): List<String> {
        val start = Calendar.parseDate(spec.startDate)
        val annualMonth = (spec.recurrence.annualMonth ?: start.monthValue).coerceIn(1, 12)
        val dates = mutableListOf<String>()
        for (year in (from.year - 1)..(to.year + 1)) {
            val candidate = Calendar.buildDateWithDay(year, annualMonth, spec.dueDay)
            if (!candidate.isBefore(from) && !candidate.isAfter(to) && !candidate.isBefore(start)) {
                dates += candidate.toString()
            }
        }
        return dates
    }

    fun generateTemplateDates(
        spec: ScheduleSpec,
        fromDate: String,
        toDate: String,
    ): List<String> {
        val scheduled = scheduledTemplateDates(spec, fromDate, toDate)
        val pauses = spec.pauses
        return if (pauses.isNullOrEmpty()) scheduled else scheduled.filter { !isPausedOn(pauses, it) }
    }

    fun generateTemplateDates(
        template: ExpenseTemplate,
        fromDate: String,
        toDate: String,
    ): List<String> = generateTemplateDates(template.toScheduleSpec(), fromDate, toDate)

    private fun scheduledTemplateDates(
        spec: ScheduleSpec,
        fromDate: String,
        toDate: String,
    ): List<String> {
        if (!Calendar.isValidDateOnly(spec.startDate)) return emptyList()
        if (spec.endDate != null && !Calendar.isValidDateOnly(spec.endDate)) return emptyList()

        val from = Calendar.parseDateOrNull(fromDate) ?: return emptyList()
        val configuredTo = Calendar.parseDateOrNull(toDate) ?: return emptyList()
        val end = spec.endDate?.let { Calendar.parseDate(it) } ?: configuredTo
        val to = if (end.isBefore(configuredTo)) end else configuredTo
        val start = Calendar.parseDate(spec.startDate)

        if (to.isBefore(from) || to.isBefore(start)) return emptyList()

        return when (spec.recurrence.frequency) {
            RecurrenceFrequency.ONCE -> {
                if (!start.isBefore(from) && !start.isAfter(to)) listOf(start.toString()) else emptyList()
            }

            RecurrenceFrequency.RRULE -> {
                rruleDates(spec, from, to)
            }

            RecurrenceFrequency.YEARLY -> {
                annualTemplateDates(spec, from, to)
            }

            else -> {
                val dates = mutableListOf<String>()
                var cursor = dateForRule(start, spec)
                val interval = maxOf(spec.recurrence.interval ?: 1, 1).toLong()
                // Fast-forward in O(1) so multi-year daily/weekly series never exhaust loop guards.
                if (cursor.isBefore(from)) {
                    cursor =
                        when (spec.recurrence.frequency) {
                            RecurrenceFrequency.CUSTOM -> {
                                when (spec.recurrence.unit ?: CustomRecurrenceUnit.MONTH) {
                                    CustomRecurrenceUnit.DAY -> {
                                        val skip = (ChronoUnit.DAYS.between(cursor, from) / interval) * interval
                                        cursor.plusDays(skip)
                                    }

                                    CustomRecurrenceUnit.WEEK -> {
                                        val stepDays = interval * 7L
                                        val skip = (ChronoUnit.DAYS.between(cursor, from) / stepDays) * stepDays
                                        cursor.plusDays(skip)
                                    }

                                    CustomRecurrenceUnit.MONTH -> {
                                        val monthGap = (ChronoUnit.MONTHS.between(cursor.withDayOfMonth(1), from.withDayOfMonth(1)) - 1).coerceAtLeast(0L)
                                        val skip = (monthGap / interval) * interval
                                        dateForRule(cursor.plusMonths(skip), spec)
                                    }

                                    CustomRecurrenceUnit.YEAR -> {
                                        val yearGap = (from.year - cursor.year - 1).coerceAtLeast(0).toLong()
                                        val skip = (yearGap / interval) * interval
                                        dateForRule(cursor.plusYears(skip), spec)
                                    }
                                }
                            }

                            RecurrenceFrequency.MONTHLY -> {
                                val monthGap = (ChronoUnit.MONTHS.between(cursor.withDayOfMonth(1), from.withDayOfMonth(1)) - 1).coerceAtLeast(0L)
                                val skip = (monthGap / interval) * interval
                                dateForRule(cursor.plusMonths(skip), spec)
                            }

                            RecurrenceFrequency.QUARTERLY -> {
                                val stepMonths = interval * 3L
                                val monthGap = (ChronoUnit.MONTHS.between(cursor.withDayOfMonth(1), from.withDayOfMonth(1)) - 1).coerceAtLeast(0L)
                                val skip = (monthGap / stepMonths) * stepMonths
                                dateForRule(cursor.plusMonths(skip), spec)
                            }

                            RecurrenceFrequency.ONCE,
                            RecurrenceFrequency.YEARLY,
                            RecurrenceFrequency.RRULE,
                            -> {
                                cursor
                            }
                        }
                }
                var skipGuard = 0
                while (cursor.isBefore(from) && skipGuard < 100) {
                    cursor = dateForRule(nextDate(cursor, spec.recurrence), spec)
                    skipGuard += 1
                }
                while (!cursor.isAfter(to) && dates.size < 2000) {
                    if (!cursor.isBefore(from)) {
                        dates += cursor.toString()
                    }
                    cursor = dateForRule(nextDate(cursor, spec.recurrence), spec)
                }
                dates
            }
        }
    }

    fun firstOccurrenceDate(spec: ScheduleSpec): String? {
        val start = Calendar.parseDateOrNull(spec.startDate) ?: return null
        val horizon = start.plusYears(2).toString()
        return generateTemplateDates(spec, spec.startDate, horizon).firstOrNull()
    }

    fun firstOccurrenceDate(template: ExpenseTemplate): String? = firstOccurrenceDate(template.toScheduleSpec())

    fun passedChargeThisMonth(
        spec: ScheduleSpec,
        today: String,
    ): String? {
        val monthStart = "${today.take(7)}-01"
        if (today <= monthStart) return null
        val effectiveStart = Calendar.normalizeDateOnly(spec.startDate) ?: monthStart
        val yesterday = Calendar.parseDate(today).minusDays(1).toString()
        return generateTemplateDates(spec.copy(startDate = effectiveStart), monthStart, yesterday).firstOrNull()
    }

    fun firstChargeAlreadyPassed(
        draft: DraftExpense,
        today: String,
    ): Boolean = passedChargeThisMonth(draft.toScheduleSpec("${today.take(7)}-01"), today) != null

    fun previousMonthsChargeDates(
        spec: ScheduleSpec,
        today: String,
    ): List<String> {
        val startDate = Calendar.normalizeDateOnly(spec.startDate) ?: return emptyList()
        val monthStart = "${today.take(7)}-01"
        if (startDate >= monthStart) return emptyList()
        val previousMonthEnd = Calendar.parseDate(monthStart).minusDays(1).toString()
        return generateTemplateDates(spec.copy(startDate = startDate), startDate, previousMonthEnd)
    }

    fun isPausedOn(
        pauses: List<ExpensePause>?,
        date: String,
    ): Boolean = pauses.orEmpty().any { it.from <= date && (it.to == null || date <= it.to) }

    fun currentOrNextPause(
        pauses: List<ExpensePause>?,
        today: String,
    ): Pair<ExpensePause, Boolean>? {
        val sorted = pauses.orEmpty().sortedBy { it.from }
        sorted.firstOrNull { isPausedOn(listOf(it), today) }?.let { return it to true }
        sorted.firstOrNull { it.from > today }?.let { return it to false }
        return null
    }

    fun withPause(
        pauses: List<ExpensePause>?,
        pause: ExpensePause,
    ): List<ExpensePause> = (pauses.orEmpty().filter { it.from != pause.from } + pause).sortedBy { it.from }

    fun resumePausesOn(
        pauses: List<ExpensePause>?,
        today: String,
    ): List<ExpensePause> {
        val yesterday = Calendar.parseDate(today).minusDays(1).toString()
        return pauses.orEmpty().flatMap { pause ->
            if (!isPausedOn(listOf(pause), today)) {
                listOf(pause)
            } else if (pause.from > yesterday) {
                emptyList()
            } else {
                listOf(ExpensePause(from = pause.from, to = yesterday))
            }
        }
    }

    fun templateAmountOn(
        template: ExpenseTemplate,
        date: String,
    ): Double = templateAmountOn(template.amount, template.amountChanges, date)

    fun templateAmountOn(
        baseAmount: Double,
        changes: List<ExpenseAmountChange>?,
        date: String,
    ): Double {
        var amount = baseAmount
        var effectiveFrom = ""
        for (change in changes.orEmpty()) {
            if (change.from <= date && change.from >= effectiveFrom) {
                amount = change.amount
                effectiveFrom = change.from
            }
        }
        return amount
    }

    fun withAmountChange(
        changes: List<ExpenseAmountChange>?,
        change: ExpenseAmountChange,
    ): List<ExpenseAmountChange> = (changes.orEmpty().filter { it.from != change.from } + change).sortedBy { it.from }

    fun normalizeAmountChanges(array: JsonArray?): List<ExpenseAmountChange>? {
        if (array == null) return null
        val byDate = LinkedHashMap<String, ExpenseAmountChange>()
        for (entry in array) {
            val obj = entry as? JsonObject ?: continue
            val from = Calendar.normalizeDateOnly(obj["from"]?.jsonPrimitive?.contentOrNull()) ?: continue
            val amount = obj["amount"]?.jsonPrimitive?.doubleOrNull ?: continue
            if (!amount.isFinite() || amount <= 0.0) continue
            byDate[from] = ExpenseAmountChange(from, amount)
        }
        return byDate.values.sortedBy { it.from }.takeIf { it.isNotEmpty() }
    }

    fun normalizePauses(array: JsonArray?): List<ExpensePause>? {
        if (array == null) return null
        val byStart = LinkedHashMap<String, ExpensePause>()
        for (entry in array) {
            val obj = entry as? JsonObject ?: continue
            val from = Calendar.normalizeDateOnly(obj["from"]?.jsonPrimitive?.contentOrNull()) ?: continue
            val toRaw = obj["to"]?.jsonPrimitive?.contentOrNull()
            if (toRaw == null) {
                byStart[from] = ExpensePause(from = from, to = null)
                continue
            }
            val to = Calendar.normalizeDateOnly(toRaw) ?: continue
            if (to < from) continue
            byStart[from] = ExpensePause(from = from, to = to)
        }
        return byStart.values.sortedBy { it.from }.takeIf { it.isNotEmpty() }
    }

    private fun kotlinx.serialization.json.JsonPrimitive.contentOrNull(): String? = if (isString) {
        content
    } else if (content == "null") {
        null
    } else {
        content
    }

    fun generateOccurrences(
        templates: List<ExpenseTemplate>,
        overrides: List<ExpenseOccurrenceOverride>,
        fromDate: String,
        toDate: String,
        language: AppLanguage = AppLanguage.ES,
    ): List<ExpenseOccurrence> {
        val overrideByKey = overrides.associateBy { Overrides.occurrenceKeyOf(it) }
        return templates
            .withIndex()
            .filter { it.value.active }
            .flatMap { (templateIndex, template) ->
                generateTemplateDates(template, fromDate, toDate).map { date ->
                    val override = overrideByKey[Overrides.occurrenceKeyOf(template.id, date)]
                    val dueDate = override?.dueDate ?: date
                    val estimate = Calendar.estimateChargeDate(dueDate, language)
                    val defaultSortOrder = templateIndex * 1024
                    val effectiveTemplate =
                        template.copy(
                            name = override?.name ?: template.name,
                            amount = override?.amount ?: templateAmountOn(template, date),
                            categoryId = override?.categoryId ?: template.categoryId,
                        )
                    ExpenseOccurrence(
                        id = "${template.id}:$date",
                        template = effectiveTemplate,
                        occurrenceDate = date,
                        dueDate = dueDate,
                        estimatedChargeDate = estimate.date,
                        estimatedChargeLabel = estimate.label,
                        status = override?.status ?: OccurrenceStatus.DUE,
                        sortOrder = override?.sortOrder ?: defaultSortOrder,
                        override = override,
                    )
                }
            }.sortedBy { it.dueDate }
    }

    fun recurrenceLabel(rule: RecurrenceRule): String = when (rule.frequency) {
        RecurrenceFrequency.ONCE -> {
            "Puntual"
        }

        RecurrenceFrequency.MONTHLY -> {
            "Mensual"
        }

        RecurrenceFrequency.QUARTERLY -> {
            "Trimestral"
        }

        RecurrenceFrequency.YEARLY -> {
            "Anual"
        }

        RecurrenceFrequency.RRULE -> {
            "Personalizada"
        }

        RecurrenceFrequency.CUSTOM -> {
            val interval = maxOf(rule.interval ?: 1, 1)
            val unit = rule.unit ?: CustomRecurrenceUnit.MONTH
            when (unit) {
                CustomRecurrenceUnit.DAY -> {
                    if (interval == 1) "Diario" else "Cada $interval días"
                }

                CustomRecurrenceUnit.WEEK -> {
                    if (interval == 1) {
                        "Semanal"
                    } else if (interval == 2) {
                        "Quincenal"
                    } else {
                        "Cada $interval semanas"
                    }
                }

                CustomRecurrenceUnit.MONTH -> {
                    if (interval == 1) {
                        "Mensual"
                    } else if (interval == 2) {
                        "Bimestral"
                    } else {
                        "Cada $interval meses"
                    }
                }

                CustomRecurrenceUnit.YEAR -> {
                    if (interval == 1) "Anual" else "Cada $interval años"
                }
            }
        }
    }

    fun monthEnd(monthId: String): String {
        val ym = YearMonth.parse(monthId.take(7))
        return ym.atEndOfMonth().toString()
    }
}
