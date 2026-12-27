package dev.jesusmolano.expenselog.core.domain

import dev.jesusmolano.expenselog.core.model.ExpensePause
import dev.jesusmolano.expenselog.core.model.ExpenseStore
import dev.jesusmolano.expenselog.core.model.ExpenseTemplate
import dev.jesusmolano.expenselog.core.model.FinanceStore
import dev.jesusmolano.expenselog.core.model.OccurrenceStatus
import dev.jesusmolano.expenselog.core.model.RecurrenceFrequency
import java.time.LocalDate

data class SeriesAmountPrompt(
    val templateId: String,
    val name: String,
    val from: Double,
    val to: Double,
)

data class ChargeChoice(
    val date: String,
    val paid: Boolean,
)

data class SeriesEndInfo(
    val date: String,
    val lastCharge: String?,
    val past: Boolean,
)

data class SeriesPauseInfo(
    val pause: ExpensePause,
    val active: Boolean,
    val firstSkipped: String?,
    val resumesOn: String?,
)

data class SeriesLifecycleInfo(
    val end: SeriesEndInfo?,
    val pause: SeriesPauseInfo?,
)

object SeriesLifecycle {
    private const val PREPAID_HORIZON_MONTHS = 13L
    private const val CHOICE_HORIZON_YEARS = 3L

    fun currentSeriesAmount(
        template: ExpenseTemplate,
        today: String,
        finance: FinanceStore,
    ): Double {
        val active = BudgetMonth.activeBudgetMonth(finance, today)
        val effectiveDate = if (active.start > today) active.start else today
        return Recurrence.templateAmountOn(template, effectiveDate)
    }

    fun seriesHasUpcomingCharges(
        template: ExpenseTemplate,
        today: String,
    ): Boolean =
        template.recurrence.frequency != RecurrenceFrequency.ONCE &&
            (template.endDate == null || template.endDate >= today)

    fun seriesAmountPromptFor(
        store: ExpenseStore,
        templateId: String,
        paidAmount: Double,
        today: String,
    ): SeriesAmountPrompt? {
        val template = store.templates.firstOrNull { it.id == templateId } ?: return null
        if (!seriesHasUpcomingCharges(template, today)) return null
        val from = currentSeriesAmount(template, today, store.finance)
        return if (from == paidAmount) null else SeriesAmountPrompt(templateId, template.name, from, paidAmount)
    }

    fun seriesOccurrencesFrom(
        store: ExpenseStore,
        templateId: String,
        from: String,
        today: LocalDate,
    ) = Finance
        .generateStoreOccurrences(
            store,
            from,
            maxOf(Calendar.parseDate(from), today).plusMonths(PREPAID_HORIZON_MONTHS).let {
                it.withDayOfMonth(it.lengthOfMonth()).toString()
            },
        ).filter { it.template.id == templateId }

    fun latestPaidChargeDate(
        store: ExpenseStore,
        templateId: String,
        today: LocalDate,
    ): String? =
        seriesOccurrencesFrom(store, templateId, "${today.toString().take(7)}-01", today)
            .filter { it.status == OccurrenceStatus.PAID }
            .maxOfOrNull { it.occurrenceDate }

    fun endChargeChoices(
        store: ExpenseStore,
        template: ExpenseTemplate,
        today: LocalDate,
        count: Int = 6,
    ): List<ChargeChoice> {
        val monthStart = "${today.toString().take(7)}-01"
        val monthStartDate = LocalDate.parse(monthStart)
        val lastPaid = latestPaidChargeDate(store, template.id, today)
        val previous =
            Recurrence
                .generateTemplateDates(
                    template,
                    monthStartDate.minusYears(CHOICE_HORIZON_YEARS).toString(),
                    monthStartDate.minusDays(1).toString(),
                ).lastOrNull()
        val upcoming =
            Recurrence.generateTemplateDates(
                template,
                monthStart,
                today.plusYears(CHOICE_HORIZON_YEARS).toString(),
            )
        val statusByDate =
            seriesOccurrencesFrom(store, template.id, previous ?: monthStart, today)
                .associate { it.occurrenceDate to it.status }
        return (listOfNotNull(previous) + upcoming)
            .filter { lastPaid == null || it >= lastPaid }
            .take(count)
            .map { ChargeChoice(it, statusByDate[it] == OccurrenceStatus.PAID) }
    }

    fun pauseStartChoices(
        store: ExpenseStore,
        template: ExpenseTemplate,
        today: LocalDate,
        count: Int = 6,
    ): List<String> {
        val lastPaid = latestPaidChargeDate(store, template.id, today)
        return Recurrence
            .generateTemplateDates(
                template,
                "${today.toString().take(7)}-01",
                today.plusYears(CHOICE_HORIZON_YEARS).toString(),
            ).filter { lastPaid == null || it > lastPaid }
            .take(count)
    }

    fun pauseResumeChoices(
        template: ExpenseTemplate,
        from: String,
        count: Int = 12,
    ): List<String> {
        val start = Calendar.parseDate(from)
        return Recurrence
            .generateTemplateDates(
                template,
                start.plusDays(1).toString(),
                start.plusYears(CHOICE_HORIZON_YEARS).toString(),
            ).take(count)
    }

    fun pauseUntilResume(
        from: String,
        resumeOn: String?,
    ): ExpensePause =
        if (resumeOn != null) {
            ExpensePause(from = from, to = Calendar.parseDate(resumeOn).minusDays(1).toString())
        } else {
            ExpensePause(from = from, to = null)
        }

    fun describe(
        template: ExpenseTemplate,
        today: String,
    ): SeriesLifecycleInfo {
        val end =
            template.endDate?.let { endDate ->
                val lastCharge =
                    Recurrence
                        .generateTemplateDates(
                            template,
                            Calendar.parseDate(endDate).minusYears(CHOICE_HORIZON_YEARS).toString(),
                            endDate,
                        ).lastOrNull()
                SeriesEndInfo(endDate, lastCharge, endDate < today)
            }
        val pausePair = Recurrence.currentOrNextPause(template.pauses, today)
        val pauseInfo =
            pausePair?.let { (pause, active) ->
                val unpaused = template.copy(pauses = null)
                val firstSkipped =
                    Recurrence
                        .generateTemplateDates(
                            unpaused,
                            pause.from,
                            pause.to ?: Calendar.parseDate(pause.from).plusYears(CHOICE_HORIZON_YEARS).toString(),
                        ).firstOrNull()
                val resumesOn =
                    pause.to?.let { to ->
                        Recurrence
                            .generateTemplateDates(
                                template,
                                Calendar.parseDate(to).plusDays(1).toString(),
                                Calendar.parseDate(to).plusYears(CHOICE_HORIZON_YEARS).toString(),
                            ).firstOrNull()
                    }
                SeriesPauseInfo(pause, active, firstSkipped, resumesOn)
            }
        return SeriesLifecycleInfo(end, pauseInfo)
    }

    fun reanchorLifecycleForSchedule(
        previous: ExpenseTemplate,
        next: ExpenseTemplate,
    ): Pair<String?, List<ExpensePause>?> {
        val before = previous.copy(endDate = null, pauses = null)
        val after = next.copy(endDate = null, pauses = null)

        fun chargesInMonth(
            spec: ExpenseTemplate,
            date: String,
        ): List<String> {
            val ym = date.take(7)
            return Recurrence.generateTemplateDates(spec, "$ym-01", Recurrence.monthEnd(ym))
        }

        fun beforeCharge(date: String): String? =
            Recurrence
                .generateTemplateDates(
                    before,
                    Calendar.parseDate(date).minusYears(CHOICE_HORIZON_YEARS).toString(),
                    Calendar.parseDate(date).minusDays(1).toString(),
                ).lastOrNull()

        fun fromCharge(date: String): String? =
            Recurrence
                .generateTemplateDates(
                    before,
                    date,
                    Calendar.parseDate(date).plusYears(CHOICE_HORIZON_YEARS).toString(),
                ).firstOrNull()

        fun mapCharge(charge: String): String? {
            val old = chargesInMonth(before, charge)
            val mapped = chargesInMonth(after, charge)
            return if (old.size == 1 && mapped.size == 1) mapped.first() else null
        }

        fun shiftDays(
            date: String,
            days: Long,
        ): String = Calendar.parseDate(date).plusDays(days).toString()

        val reanchoredEnd =
            previous.endDate?.let { endDate ->
                if (!Calendar.isValidDateOnly(endDate)) return@let endDate
                val last = beforeCharge(shiftDays(endDate, 1)) ?: return@let endDate
                val lastMapped = mapCharge(last) ?: return@let endDate
                val following = fromCharge(shiftDays(endDate, 1))
                val followingMapped = following?.let(::mapCharge)
                if (following != null && followingMapped == null) return@let endDate
                val fits = lastMapped <= endDate && (followingMapped == null || endDate < followingMapped)
                if (endDate == last || !fits) lastMapped else endDate
            }

        val reanchoredPauses =
            previous.pauses
                ?.flatMap { pause ->
                    if (!Calendar.isValidDateOnly(pause.from) || (pause.to != null && !Calendar.isValidDateOnly(pause.to))) {
                        return@flatMap listOf(pause)
                    }
                    val prev = beforeCharge(pause.from)
                    val prevMapped = prev?.let(::mapCharge)
                    if (prev != null && prevMapped == null) return@flatMap listOf(pause)
                    val first = fromCharge(pause.from)
                    val firstMapped = first?.let(::mapCharge)
                    if (first != null && firstMapped == null) return@flatMap listOf(pause)

                    if (first == null || (pause.to != null && first > pause.to)) {
                        val to = pause.to ?: return@flatMap listOf(pause)
                        val nextFrom = if (prevMapped != null && pause.from <= prevMapped) shiftDays(prevMapped, 1) else pause.from
                        val nextTo = if (firstMapped != null && to >= firstMapped) shiftDays(firstMapped, -1) else to
                        return@flatMap if (nextFrom <= nextTo) listOf(ExpensePause(nextFrom, nextTo)) else emptyList()
                    }

                    val fromFits = (prevMapped == null || pause.from > prevMapped) && pause.from <= firstMapped!!
                    val nextFrom = if (pause.from == first || !fromFits) firstMapped!! else pause.from
                    val to = pause.to ?: return@flatMap listOf(ExpensePause(nextFrom, null))

                    val last = beforeCharge(shiftDays(to, 1)) ?: return@flatMap listOf(pause)
                    val lastMapped = mapCharge(last) ?: return@flatMap listOf(pause)
                    val resume = fromCharge(shiftDays(to, 1))
                    val resumeMapped = resume?.let(::mapCharge)
                    if (resume != null && resumeMapped == null) return@flatMap listOf(pause)

                    val toFits = lastMapped <= to && (resumeMapped == null || to < resumeMapped)
                    val untilResume = resume != null && to == shiftDays(resume, -1)
                    val nextTo =
                        when {
                            resumeMapped != null && (untilResume || !toFits) -> shiftDays(resumeMapped, -1)
                            toFits -> to
                            else -> lastMapped
                        }
                    listOf(ExpensePause(nextFrom, nextTo))
                }?.takeIf { it.isNotEmpty() }

        return reanchoredEnd to reanchoredPauses
    }
}
