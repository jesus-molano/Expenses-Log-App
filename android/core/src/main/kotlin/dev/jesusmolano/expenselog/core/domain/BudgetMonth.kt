package dev.jesusmolano.expenselog.core.domain

import dev.jesusmolano.expenselog.core.model.AppLanguage
import dev.jesusmolano.expenselog.core.model.ExpenseOccurrence
import dev.jesusmolano.expenselog.core.model.ExpenseStore
import dev.jesusmolano.expenselog.core.model.FinanceStore
import dev.jesusmolano.expenselog.core.model.MonthClosure
import dev.jesusmolano.expenselog.core.model.MonthlyMoneyPlan
import dev.jesusmolano.expenselog.core.model.OccurrenceStatus
import dev.jesusmolano.expenselog.core.util.MoneyMath
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

data class OccurrenceMoveRange(
    val min: String,
    val max: String,
)

data class MonthCloseStatus(
    val monthId: String,
    val paidCount: Int,
    val pendingCount: Int,
    val pendingTotal: Double,
    val leftovers: List<ExpenseOccurrence>,
)

data class SalaryPrompt(
    val monthId: String,
    val payday: Int,
    val expectedAmount: Double,
    val extraPayAmount: Double,
)

data class PaydayOutlook(
    val payday: String,
    val daysUntil: Int,
    val total: Double,
    val items: List<ExpenseOccurrence>,
)

data class MonthContext(
    val today: String,
    val calendarMonthId: String,
    val activeMonthId: String,
    val nextMonthId: String,
    val closeStatus: MonthCloseStatus,
    val payday: Int?,
    val cycle: BudgetCycle,
)

data class ActiveBudgetMonth(
    val monthId: String,
    val start: String,
    val cycle: BudgetCycle,
)

object BudgetMonth {
    const val ADVANCE_SUGGESTION_DAYS = 10
    const val LEFTOVERS_SUGGESTION_DAYS = 3

    fun monthRange(monthId: String): DateRange = DateRange("${monthId.take(7)}-01", Recurrence.monthEnd(monthId))

    fun isMonthClosed(
        closures: Map<String, MonthClosure>,
        monthId: String,
    ): Boolean {
        val closure = closures[monthId] ?: return false
        return closure.reopenedAt == null || closure.reopenedAt < closure.closedAt
    }

    fun resolveActiveMonth(
        today: String,
        closures: Map<String, MonthClosure>,
        cycle: BudgetCycle = BudgetCycle.Calendar,
    ): String {
        val calendarMonthId = BudgetCycles.periodIdOf(today, cycle)
        return if (isMonthClosed(closures, calendarMonthId)) {
            BudgetCycles.addMonthId(calendarMonthId, 1)
        } else {
            calendarMonthId
        }
    }

    fun activeBudgetMonth(
        finance: FinanceStore,
        today: String,
    ): ActiveBudgetMonth {
        val cycle = BudgetCycles.resolve(finance)
        val monthId = resolveActiveMonth(today, finance.monthClosures, cycle)
        return ActiveBudgetMonth(monthId, BudgetCycles.periodStart(monthId, cycle), cycle)
    }

    fun occurrenceMoveRange(
        openMonthId: String,
        cycle: BudgetCycle = BudgetCycle.Calendar,
        today: String? = null,
    ): OccurrenceMoveRange {
        val openStart = BudgetCycles.periodRange(openMonthId, cycle).start
        val calendarStart = today?.let { "${it.take(7)}-01" } ?: openStart
        return OccurrenceMoveRange(
            min = maxOf(openStart, calendarStart),
            max = BudgetCycles.periodRange(BudgetCycles.addMonthId(openMonthId, 1), cycle).end,
        )
    }

    fun canMoveOccurrence(
        occurrence: ExpenseOccurrence,
        openMonthId: String,
        cycle: BudgetCycle = BudgetCycle.Calendar,
        today: String? = null,
    ): Boolean =
        occurrence.status == OccurrenceStatus.DUE ||
            occurrence.dueDate >= occurrenceMoveRange(openMonthId, cycle, today).min

    fun monthCloseStatus(
        occurrences: List<ExpenseOccurrence>,
        monthId: String,
        cycle: BudgetCycle = BudgetCycle.Calendar,
    ): MonthCloseStatus {
        val pending =
            Pending.monthPendingSummary(
                occurrences,
                monthId,
                BudgetCycles.periodRange(monthId, cycle),
            )
        val paidCount =
            occurrences.count {
                it.status == OccurrenceStatus.PAID && BudgetCycles.periodIdOf(it.dueDate, cycle) == monthId
            }
        return MonthCloseStatus(monthId, paidCount, pending.count, pending.total, pending.items)
    }

    private fun paydayDate(
        monthId: String,
        payday: Int,
    ): String = Calendar.buildDateWithDay(LocalDate.parse("${monthId.take(7)}-01"), payday).toString()

    fun salaryPaydayOf(
        finance: FinanceStore,
        monthId: String,
        cycle: BudgetCycle = BudgetCycles.resolve(finance),
    ): String? {
        val payday = BudgetCycles.configuredPayday(finance, monthId) ?: return null
        return if (cycle is BudgetCycle.Payday) {
            BudgetCycles.periodStart(monthId, cycle)
        } else {
            paydayDate(monthId, payday)
        }
    }

    fun paydayMonthOn(
        finance: FinanceStore,
        today: String,
    ): String? {
        val cycle = BudgetCycles.resolve(finance)
        val monthId = BudgetCycles.periodIdOf(today, cycle)
        return if (salaryPaydayOf(finance, monthId, cycle) == today) monthId else null
    }

    private fun paydayCountsForMonth(
        cycle: BudgetCycle,
        monthId: String,
        today: String,
        payday: Int?,
    ): Boolean =
        BudgetCycles.cyclePayday(cycle, monthId) == null &&
            payday != null &&
            today >= paydayDate(today.take(7), payday)

    fun salaryPromptFor(
        finance: FinanceStore,
        today: String,
    ): SalaryPrompt? {
        val cycle = BudgetCycles.resolve(finance)
        val monthId = BudgetCycles.periodIdOf(today, cycle)
        val payday = BudgetCycles.configuredPayday(finance, monthId) ?: return null
        val paydayOn = salaryPaydayOf(finance, monthId, cycle) ?: return null
        if (today < paydayOn || Finance.getSalaryReceipt(finance, monthId) != null) return null
        return SalaryPrompt(
            monthId = monthId,
            payday = payday,
            expectedAmount = Finance.getExpectedSalary(finance, monthId),
            extraPayAmount = Finance.getSalaryExtraPay(finance, monthId),
        )
    }

    fun shouldSuggestAdvance(
        status: MonthCloseStatus,
        today: String,
        payday: Int?,
        cycle: BudgetCycle = BudgetCycle.Calendar,
    ): Boolean {
        if (status.monthId != BudgetCycles.periodIdOf(today, cycle)) return false
        if (status.paidCount == 0 || status.pendingCount > 0) return false
        val daysLeft = Calendar.daysBetween(today, BudgetCycles.periodRange(status.monthId, cycle).end)
        return daysLeft <= ADVANCE_SUGGESTION_DAYS || paydayCountsForMonth(cycle, status.monthId, today, payday)
    }

    fun shouldSuggestCloseWithLeftovers(
        status: MonthCloseStatus,
        today: String,
        payday: Int?,
        cycle: BudgetCycle = BudgetCycle.Calendar,
    ): Boolean {
        if (status.monthId != BudgetCycles.periodIdOf(today, cycle)) return false
        if (status.pendingCount == 0) return false
        val daysLeft = Calendar.daysBetween(today, BudgetCycles.periodRange(status.monthId, cycle).end)
        return daysLeft < LEFTOVERS_SUGGESTION_DAYS ||
            (daysLeft <= ADVANCE_SUGGESTION_DAYS && paydayCountsForMonth(cycle, status.monthId, today, payday))
    }

    fun getNextPayday(
        finance: FinanceStore,
        today: String,
    ): String? {
        val cycle = BudgetCycles.resolve(finance)
        val monthId = BudgetCycles.periodIdOf(today, cycle)
        for (candidate in listOf(monthId, BudgetCycles.addMonthId(monthId, 1))) {
            val payday = salaryPaydayOf(finance, candidate, cycle)
            if (payday != null && payday > today) return payday
        }
        return null
    }

    fun buildPaydayOutlook(
        store: ExpenseStore,
        today: String,
        language: AppLanguage = AppLanguage.ES,
        allOpenCarryOver: Boolean = false,
    ): PaydayOutlook? {
        val payday = getNextPayday(store.finance, today) ?: return null
        val cycle = BudgetCycles.resolve(store.finance)
        val monthId = BudgetCycles.periodIdOf(today, cycle)
        val seenIds = mutableSetOf<String>()
        val items =
            (
                selectCarryOverOccurrences(store, today, language, monthId, cycle, allOpenCarryOver) +
                    Finance.occurrencesDueBetween(store, BudgetCycles.periodRange(monthId, cycle).start, payday, language)
            ).filter { occurrence ->
                occurrence.status == OccurrenceStatus.DUE &&
                    occurrence.estimatedChargeDate < payday &&
                    seenIds.add(occurrence.id)
            }
        return PaydayOutlook(
            payday = payday,
            daysUntil = Calendar.daysBetween(today, payday),
            total = MoneyMath.roundCents(items.sumOf { it.template.amount }),
            items = items,
        )
    }

    fun defaultDateInMonth(
        monthId: String,
        today: String,
        cycle: BudgetCycle = BudgetCycle.Calendar,
    ): String {
        val range = BudgetCycles.periodRange(monthId, cycle)
        return when {
            today < range.start -> range.start
            today > range.end -> range.end
            else -> today
        }
    }

    fun buildMonthPlan(
        store: ExpenseStore,
        monthId: String,
        today: String,
        cycle: BudgetCycle = BudgetCycles.resolve(store.finance),
        activeMonthId: String = resolveActiveMonth(today, store.finance.monthClosures, cycle),
        language: AppLanguage = AppLanguage.ES,
        includeExtraIncome: Boolean = true,
    ): MonthlyMoneyPlan {
        val range = BudgetCycles.periodRange(monthId, cycle)
        return Finance.buildMonthlyMoneyPlan(
            monthId = monthId,
            finance = store.finance,
            occurrences = Finance.occurrencesDueBetween(store, range.start, range.end, language),
            today = today,
            activeMonthId = activeMonthId,
            includeExtraIncome = includeExtraIncome,
            range = range,
        )
    }

    /**
     * Cobros pendientes que arrastran de meses anteriores (con `allOpenMonths = false` mantiene
     * paridad exacta con TS: solo el mes anterior). En Fase 2 se activa `allOpenMonths = true`.
     */
    fun selectCarryOverOccurrences(
        store: ExpenseStore,
        today: String,
        language: AppLanguage = AppLanguage.ES,
        monthId: String = today.take(7),
        cycle: BudgetCycle = BudgetCycle.Calendar,
        allOpenMonths: Boolean = false,
    ): List<ExpenseOccurrence> {
        val previousMonth = BudgetCycles.periodRange(BudgetCycles.addMonthId(monthId, -1), cycle)
        val rangeStart =
            if (!allOpenMonths) {
                previousMonth.start
            } else {
                val earliest = Finance.earliestOccurrenceDate(store)
                val limitStart = BudgetCycles.periodRange(BudgetCycles.addMonthId(monthId, -24), cycle).start
                val candidate = if (earliest != null && earliest > limitStart) earliest else limitStart
                minOf(candidate, previousMonth.start)
            }
        val templateIds = store.templates.map { it.id }.toSet()
        return Finance
            .occurrencesDueBetween(store, rangeStart, previousMonth.end, language)
            .filter { occurrence ->
                occurrence.template.id in templateIds &&
                    (
                        (
                            occurrence.status == OccurrenceStatus.DUE &&
                                (previousMonth.end < today || Pending.isOccurrenceOverdue(occurrence, today)) &&
                                (
                                    !allOpenMonths ||
                                        !isMonthClosed(
                                            store.finance.monthClosures,
                                            BudgetCycles.periodIdOf(occurrence.dueDate, cycle),
                                        )
                                )
                        ) ||
                            (occurrence.status == OccurrenceStatus.PAID && paidOn(occurrence) == today)
                    )
            }
    }

    /** Ofrece apuntar ahorro al cerrar un mes aunque ya esté saldado sin recibos pendientes. */
    fun shouldPromptSavingsOnClose(
        store: ExpenseStore,
        monthId: String,
    ): Boolean = Finance.getMonthlySavingsAmount(store.finance, monthId) <= 0.0

    /** Cobros saltados del mes (para el bloque plegable «Saltados (n)» de Fase 2). */
    fun selectSkippedOccurrences(
        store: ExpenseStore,
        monthId: String,
        cycle: BudgetCycle = BudgetCycles.resolve(store.finance),
        language: AppLanguage = AppLanguage.ES,
    ): List<ExpenseOccurrence> {
        val range = BudgetCycles.periodRange(monthId, cycle)
        return Finance
            .occurrencesDueBetween(store, range.start, range.end, language)
            .filter { it.status == OccurrenceStatus.SKIPPED }
    }

    private fun paidOn(occurrence: ExpenseOccurrence): String? {
        val raw = occurrence.override?.paidAt ?: occurrence.record?.paidAt ?: return null
        return runCatching {
            Instant
                .parse(raw)
                .atZone(ZoneId.systemDefault())
                .toLocalDate()
                .toString()
        }.getOrNull()
    }

    fun buildMonthContext(
        store: ExpenseStore,
        today: String,
        language: AppLanguage = AppLanguage.ES,
    ): MonthContext {
        val cycle = BudgetCycles.resolve(store.finance)
        val calendarMonthId = BudgetCycles.periodIdOf(today, cycle)
        val nextMonthId = BudgetCycles.addMonthId(calendarMonthId, 1)
        return MonthContext(
            today = today,
            calendarMonthId = calendarMonthId,
            activeMonthId = resolveActiveMonth(today, store.finance.monthClosures, cycle),
            nextMonthId = nextMonthId,
            closeStatus =
                monthCloseStatus(
                    Finance.occurrencesDueBetween(
                        store,
                        BudgetCycles.periodRange(calendarMonthId, cycle).start,
                        BudgetCycles.periodRange(nextMonthId, cycle).end,
                        language,
                    ),
                    calendarMonthId,
                    cycle,
                ),
            payday = BudgetCycles.configuredPayday(store.finance, calendarMonthId),
            cycle = cycle,
        )
    }

    fun paymentSettlesMonth(
        context: MonthContext,
        occurrence: ExpenseOccurrence,
    ): Boolean =
        occurrence.status == OccurrenceStatus.DUE &&
            BudgetCycles.periodIdOf(occurrence.dueDate, context.cycle) == context.calendarMonthId &&
            context.closeStatus.pendingCount == 1 &&
            shouldSuggestAdvance(
                status =
                    context.closeStatus.copy(
                        pendingCount = 0,
                        pendingTotal = 0.0,
                        paidCount = context.closeStatus.paidCount + 1,
                    ),
                today = context.today,
                payday = context.payday,
                cycle = context.cycle,
            )
}
