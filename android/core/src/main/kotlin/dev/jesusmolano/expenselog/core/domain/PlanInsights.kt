package dev.jesusmolano.expenselog.core.domain

import dev.jesusmolano.expenselog.core.model.AppLanguage
import dev.jesusmolano.expenselog.core.model.CustomRecurrenceUnit
import dev.jesusmolano.expenselog.core.model.ExpenseCategory
import dev.jesusmolano.expenselog.core.model.ExpenseOccurrence
import dev.jesusmolano.expenselog.core.model.ExpenseStore
import dev.jesusmolano.expenselog.core.model.ExpenseTemplate
import dev.jesusmolano.expenselog.core.model.OccurrenceStatus
import dev.jesusmolano.expenselog.core.model.PlanPhase
import dev.jesusmolano.expenselog.core.model.RecurrenceFrequency
import dev.jesusmolano.expenselog.core.model.RecurrenceRule
import dev.jesusmolano.expenselog.core.util.MoneyMath
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

data class UpcomingCharge(
    val occurrence: ExpenseOccurrence,
    val template: ExpenseTemplate,
    val amount: Double,
)

data class ProvisionNext(
    val dueDate: String,
    val amount: Double,
    val monthsUntil: Int,
    val perMonthUntilDue: Double,
)

data class ProvisionItem(
    val template: ExpenseTemplate,
    val annual: Double,
    val monthly: Double,
    val next: ProvisionNext?,
)

data class ProvisionPlan(
    val monthlyToSetAside: Double,
    val monthlyTotal: Double,
    val annualTotal: Double,
    val items: List<ProvisionItem>,
)

data class LargeBill(
    val occurrenceId: String,
    val name: String,
    val dueDate: String,
    val chargeDate: String,
    val amount: Double,
    val daysUntil: Int,
    val templateId: String = "",
    val occurrenceDate: String = "",
)

data class LargeBillsResult(
    val items: List<LargeBill>,
    val total: Double,
)

data class ExpenseCost(
    val templateId: String,
    val name: String,
    val annual: Double,
    val monthly: Double,
    val charges: Int,
)

data class CategoryCost(
    val categoryId: String,
    val category: ExpenseCategory?,
    val annual: Double,
    val monthly: Double,
    val share: Double,
    val expenses: List<ExpenseCost>,
)

data class RecurringCostInsights(
    val range: DateRange,
    val annualTotal: Double,
    val monthlyAverage: Double,
    val salaryShare: Double?,
    val categories: List<CategoryCost>,
)

enum class MonthSummaryChangeKind { NEW, GONE, UP, DOWN }

data class MonthSummaryChange(
    val templateId: String,
    val name: String,
    val kind: MonthSummaryChangeKind,
    val amount: Double,
    val previousAmount: Double,
    val delta: Double,
)

data class MonthSummary(
    val monthId: String,
    val previousMonthId: String,
    val phase: PlanPhase,
    val plannedTotal: Double,
    val plannedCount: Int,
    val paidTotal: Double,
    val paidCount: Int,
    val pendingTotal: Double,
    val pendingCount: Int,
    val skippedCount: Int,
    val incomeTotal: Double,
    val savingsActual: Double,
    val savingsTarget: Double,
    val freeAccordingToPlan: Double,
    val plannedDelta: Double,
    val paidDelta: Double,
    val savingsDelta: Double,
    val changes: List<MonthSummaryChange>,
)

data class AnnualMonthItem(
    val monthId: String,
    val label: String,
    val income: Double,
    val expenses: Double,
    val plannedExpenses: Double,
    val paid: Double,
    val pending: Double,
    val savings: Double,
    val capacity: Double,
    val remaining: Double,
    val phase: PlanPhase,
)

object PlanInsights {
    const val COST_WINDOW_MONTHS = 12
    const val LARGE_BILL_DAYS = 90L
    const val LARGE_BILL_MIN_AMOUNT = 50.0
    const val MONTH_SUMMARY_CHANGES = 5

    fun costWindow(
        monthId: String,
        cycle: BudgetCycle = BudgetCycle.Calendar,
        months: Int = COST_WINDOW_MONTHS,
    ): DateRange = DateRange(
        start = BudgetCycles.periodRange(monthId, cycle).start,
        end = BudgetCycles.periodRange(BudgetCycles.addMonthId(monthId, months - 1), cycle).end,
    )

    fun isLongCycleRule(rule: RecurrenceRule): Boolean {
        val interval = maxOf(rule.interval ?: 1, 1)
        return when (rule.frequency) {
            RecurrenceFrequency.QUARTERLY, RecurrenceFrequency.YEARLY -> {
                true
            }

            RecurrenceFrequency.MONTHLY -> {
                interval > 1
            }

            RecurrenceFrequency.CUSTOM -> {
                when (rule.unit ?: CustomRecurrenceUnit.MONTH) {
                    CustomRecurrenceUnit.YEAR -> true
                    CustomRecurrenceUnit.WEEK -> interval >= 5
                    CustomRecurrenceUnit.DAY -> interval > 31
                    CustomRecurrenceUnit.MONTH -> interval > 1
                }
            }

            else -> {
                false
            }
        }
    }

    fun upcomingRecurringCharges(
        store: ExpenseStore,
        range: DateRange,
        language: AppLanguage = AppLanguage.ES,
        includeOnce: Boolean = false,
    ): List<UpcomingCharge> {
        val templates = store.templates.associateBy { it.id }
        return Finance.occurrencesDueBetween(store, range.start, range.end, language).mapNotNull { occurrence ->
            val template = templates[occurrence.template.id] ?: return@mapNotNull null
            if (!template.active || occurrence.status == OccurrenceStatus.SKIPPED) return@mapNotNull null
            if (!includeOnce && template.recurrence.frequency == RecurrenceFrequency.ONCE) return@mapNotNull null
            UpcomingCharge(occurrence, template, Finance.occurrenceAmount(occurrence))
        }
    }

    fun buildProvisionPlan(
        store: ExpenseStore,
        monthId: String,
        cycle: BudgetCycle = BudgetCycle.Calendar,
        language: AppLanguage = AppLanguage.ES,
    ): ProvisionPlan {
        val window = costWindow(monthId, cycle)
        val horizon = costWindow(monthId, cycle, COST_WINDOW_MONTHS * 2)
        val byTemplate = LinkedHashMap<String, ProvisionItem>()

        for ((occurrence, template, amount) in upcomingRecurringCharges(store, horizon, language)) {
            if (!isLongCycleRule(template.recurrence)) continue
            val current = byTemplate[template.id] ?: ProvisionItem(template, 0.0, 0.0, null)
            val updatedAnnual = if (occurrence.dueDate <= window.end) current.annual + amount else current.annual
            val updatedNext =
                if (current.next == null && occurrence.status == OccurrenceStatus.DUE) {
                    val monthsUntil = maxOf(monthDistance(monthId, BudgetCycles.periodIdOf(occurrence.dueDate, cycle)) + 1, 1)
                    ProvisionNext(
                        dueDate = occurrence.dueDate,
                        amount = amount,
                        monthsUntil = monthsUntil,
                        perMonthUntilDue = MoneyMath.roundCents(amount / monthsUntil),
                    )
                } else {
                    current.next
                }
            byTemplate[template.id] = current.copy(annual = updatedAnnual, next = updatedNext)
        }

        val items =
            byTemplate.values
                .map {
                    val annual = MoneyMath.roundCents(it.annual)
                    it.copy(annual = annual, monthly = MoneyMath.roundCents(annual / COST_WINDOW_MONTHS))
                }.filter { it.annual > 0.0 || it.next != null }
                .sortedWith(compareBy({ it.next?.dueDate ?: "9999" }, { it.template.name }))
        val annualTotal = MoneyMath.roundCents(items.sumOf { it.annual })
        val monthlyToSetAside =
            MoneyMath.roundCents(
                items.sumOf { item ->
                    val next = item.next
                    if (next == null) {
                        item.monthly
                    } else if (next.monthsUntil <= 1) {
                        0.0
                    } else {
                        next.perMonthUntilDue
                    }
                },
            )
        return ProvisionPlan(
            monthlyToSetAside = monthlyToSetAside,
            monthlyTotal = MoneyMath.roundCents(annualTotal / COST_WINDOW_MONTHS),
            annualTotal = annualTotal,
            items = items,
        )
    }

    fun buildLargeUpcomingBills(
        store: ExpenseStore,
        today: String,
        language: AppLanguage = AppLanguage.ES,
        days: Long = LARGE_BILL_DAYS,
        minAmount: Double = LARGE_BILL_MIN_AMOUNT,
    ): LargeBillsResult {
        val base = LocalDate.parse(today)
        val range = DateRange(base.minusDays(7).toString(), base.plusDays(days).toString())
        val items =
            upcomingRecurringCharges(store, range, language, includeOnce = true)
                .filter { (occ, tpl, amount) ->
                    occ.status == OccurrenceStatus.DUE &&
                        occ.estimatedChargeDate >= today &&
                        occ.dueDate <= range.end &&
                        amount >= minAmount &&
                        (tpl.recurrence.frequency == RecurrenceFrequency.ONCE || isLongCycleRule(tpl.recurrence))
                }.map { (occ, tpl, amount) ->
                    LargeBill(
                        occurrenceId = occ.id,
                        name = occ.template.name.ifEmpty { tpl.name },
                        dueDate = occ.dueDate,
                        chargeDate = occ.estimatedChargeDate,
                        amount = amount,
                        daysUntil = Calendar.daysBetween(today, occ.estimatedChargeDate),
                        templateId = occ.template.id,
                        occurrenceDate = occ.occurrenceDate,
                    )
                }.sortedWith(compareBy({ it.chargeDate }, { it.name }))
        return LargeBillsResult(items, MoneyMath.roundCents(items.sumOf { it.amount }))
    }

    fun buildRecurringCostInsights(
        store: ExpenseStore,
        monthId: String,
        cycle: BudgetCycle = BudgetCycle.Calendar,
        language: AppLanguage = AppLanguage.ES,
    ): RecurringCostInsights {
        val range = costWindow(monthId, cycle)
        val categoriesById = store.categories.associateBy { it.id }
        val byCategory = LinkedHashMap<String, LinkedHashMap<String, ExpenseCost>>()
        for ((occ, tpl, amount) in upcomingRecurringCharges(store, range, language)) {
            val catMap = byCategory.getOrPut(occ.template.categoryId) { LinkedHashMap() }
            val current = catMap[tpl.id] ?: ExpenseCost(tpl.id, tpl.name, 0.0, 0.0, 0)
            catMap[tpl.id] = current.copy(annual = current.annual + amount, charges = current.charges + 1)
        }

        val annualTotal = MoneyMath.roundCents(byCategory.values.sumOf { m -> m.values.sumOf { it.annual } })
        val categories =
            byCategory.entries
                .map { (categoryId, expenses) ->
                    val items =
                        expenses.values
                            .map {
                                val ann = MoneyMath.roundCents(it.annual)
                                it.copy(annual = ann, monthly = MoneyMath.roundCents(ann / COST_WINDOW_MONTHS))
                            }.sortedWith(compareByDescending<ExpenseCost> { it.annual }.thenBy { it.name })
                    val annual = MoneyMath.roundCents(items.sumOf { it.annual })
                    CategoryCost(
                        categoryId = categoryId,
                        category = categoriesById[categoryId],
                        annual = annual,
                        monthly = MoneyMath.roundCents(annual / COST_WINDOW_MONTHS),
                        share = if (annualTotal > 0.0) annual / annualTotal else 0.0,
                        expenses = items,
                    )
                }.sortedWith(compareByDescending<CategoryCost> { it.annual }.thenBy { it.category?.name.orEmpty() })
        val monthlyAverage = MoneyMath.roundCents(annualTotal / COST_WINDOW_MONTHS)
        val salary = Finance.getMonthSalary(store.finance, monthId)
        return RecurringCostInsights(
            range = range,
            annualTotal = annualTotal,
            monthlyAverage = monthlyAverage,
            salaryShare = if (salary > 0.0) monthlyAverage / salary else null,
            categories = categories,
        )
    }

    fun buildMonthSummary(
        store: ExpenseStore,
        monthId: String,
        today: String,
        cycle: BudgetCycle = BudgetCycle.Calendar,
        language: AppLanguage = AppLanguage.ES,
        excludeOneOffChanges: Boolean = false,
    ): MonthSummary {
        val previousMonthId = BudgetCycles.addMonthId(monthId, -1)
        val activeMonthId = BudgetMonth.resolveActiveMonth(today, store.finance.monthClosures, cycle)
        val plan = BudgetMonth.buildMonthPlan(store, monthId, today, cycle, activeMonthId, language)
        val previous = BudgetMonth.buildMonthPlan(store, previousMonthId, today, cycle, activeMonthId, language)
        val currentRange = BudgetCycles.periodRange(monthId, cycle)
        val prevRange = BudgetCycles.periodRange(previousMonthId, cycle)
        val occurrences = Finance.occurrencesDueBetween(store, currentRange.start, currentRange.end, language)
        val previousOccurrences = Finance.occurrencesDueBetween(store, prevRange.start, prevRange.end, language)
        // Closed-month records synthesize RecurrenceFrequency.ONCE on occ.template, so check live templates.
        val excludedTemplateIds =
            if (excludeOneOffChanges) {
                store.templates
                    .filter { it.recurrence.frequency == RecurrenceFrequency.ONCE }
                    .map { it.id }
                    .toSet()
            } else {
                emptySet()
            }

        return MonthSummary(
            monthId = monthId,
            previousMonthId = previousMonthId,
            phase = plan.phase,
            plannedTotal = plan.plannedExpensesTotal,
            plannedCount = plan.plannedExpenseCount,
            paidTotal = plan.paidExpensesTotal,
            paidCount = plan.paidExpenseCount,
            pendingTotal = plan.pendingExpensesTotal,
            pendingCount = plan.pendingExpenseCount,
            skippedCount = occurrences.count { it.status == OccurrenceStatus.SKIPPED },
            incomeTotal = plan.incomeTotal,
            savingsActual = plan.savingsActual,
            savingsTarget = plan.savingsTarget,
            freeAccordingToPlan = plan.freeAccordingToPlan,
            plannedDelta = MoneyMath.roundCents(plan.plannedExpensesTotal - previous.plannedExpensesTotal),
            paidDelta = MoneyMath.roundCents(plan.paidExpensesTotal - previous.paidExpensesTotal),
            savingsDelta = MoneyMath.roundCents(plan.savingsActual - previous.savingsActual),
            changes = biggestChanges(occurrences, previousOccurrences, excludedTemplateIds = excludedTemplateIds),
        )
    }

    fun biggestChanges(
        occurrences: List<ExpenseOccurrence>,
        previousOccurrences: List<ExpenseOccurrence>,
        limit: Int = MONTH_SUMMARY_CHANGES,
        excludedTemplateIds: Set<String> = emptySet(),
    ): List<MonthSummaryChange> {
        fun totals(list: List<ExpenseOccurrence>): Map<String, Pair<String, Double>> {
            val map = LinkedHashMap<String, Pair<String, Double>>()
            for (occ in list) {
                if (occ.status == OccurrenceStatus.SKIPPED || occ.template.id in excludedTemplateIds) continue
                val prev = map[occ.template.id]
                val nextAmt = MoneyMath.roundCents((prev?.second ?: 0.0) + Finance.occurrenceAmount(occ))
                map[occ.template.id] = occ.template.name to nextAmt
            }
            return map
        }

        val current = totals(occurrences)
        val previous = totals(previousOccurrences)
        val ids = (current.keys + previous.keys).toSet()
        return ids
            .mapNotNull { id ->
                val now = current[id]
                val before = previous[id]
                val amount = now?.second ?: 0.0
                val previousAmount = before?.second ?: 0.0
                val delta = MoneyMath.roundCents(amount - previousAmount)
                if (delta == 0.0) return@mapNotNull null
                val kind =
                    when {
                        previousAmount == 0.0 -> MonthSummaryChangeKind.NEW
                        amount == 0.0 -> MonthSummaryChangeKind.GONE
                        delta > 0.0 -> MonthSummaryChangeKind.UP
                        else -> MonthSummaryChangeKind.DOWN
                    }
                MonthSummaryChange(id, now?.first ?: before?.first ?: id, kind, amount, previousAmount, delta)
            }.sortedWith(compareByDescending<MonthSummaryChange> { abs(it.delta) }.thenBy { it.name })
            .take(limit)
    }

    fun buildAnnualSeries(
        store: ExpenseStore,
        year: Int,
        today: String,
        activeMonthId: String,
        cycle: BudgetCycle = BudgetCycles.resolve(store.finance),
        language: AppLanguage = AppLanguage.ES,
    ): List<AnnualMonthItem> {
        val locale = if (language == AppLanguage.EN) Locale.US else Locale.forLanguageTag("es-ES")
        val shortFmt = DateTimeFormatter.ofPattern("MMM", locale)
        return (1..12).map { month ->
            val ym = YearMonth.of(year, month)
            val monthId = ym.toString()
            val plan =
                BudgetMonth.buildMonthPlan(
                    store = store,
                    monthId = monthId,
                    today = today,
                    cycle = cycle,
                    activeMonthId = activeMonthId,
                    language = language,
                    includeExtraIncome = monthId <= activeMonthId,
                )
            AnnualMonthItem(
                monthId = monthId,
                label = ym.atDay(1).format(shortFmt).replace(".", ""),
                income = plan.plannedIncomeTotal,
                expenses = plan.expectedExpensesTotal,
                plannedExpenses = plan.plannedExpensesTotal,
                paid = plan.paidExpensesTotal,
                pending = plan.pendingExpensesTotal,
                savings = plan.savingsActual,
                capacity = plan.maxSavingsCapacity,
                remaining = plan.freeAccordingToPlan,
                phase = plan.phase,
            )
        }
    }

    fun availableYears(
        store: ExpenseStore,
        today: LocalDate,
        extraMonthIds: List<String> = emptyList(),
    ): List<Int> {
        val years = mutableSetOf(today.year)
        if (today.monthValue == 12) years += today.year + 1
        extraMonthIds.forEach { it.take(4).toIntOrNull()?.let(years::add) }
        store.templates.forEach {
            it.startDate
                .take(4)
                .toIntOrNull()
                ?.let(years::add)
        }
        store.finance.incomeEvents.forEach {
            it.receivedAt
                .take(4)
                .toIntOrNull()
                ?.let(years::add)
        }
        store.occurrenceRecords.forEach {
            it.dueDate
                .take(4)
                .toIntOrNull()
                ?.let(years::add)
        }
        return years.sortedDescending()
    }

    private fun monthDistance(
        fromMonthId: String,
        toMonthId: String,
    ): Int {
        val from = YearMonth.parse(fromMonthId.take(7))
        val to = YearMonth.parse(toMonthId.take(7))
        return (to.year - from.year) * 12 + (to.monthValue - from.monthValue)
    }
}
