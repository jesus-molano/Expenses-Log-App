package dev.jesusmolano.expenselog.core.domain

import dev.jesusmolano.expenselog.core.model.BudgetCycleAnchor
import dev.jesusmolano.expenselog.core.model.FinanceStore
import dev.jesusmolano.expenselog.core.model.MonthlySalarySettings
import java.time.LocalDate
import java.time.YearMonth

data class DateRange(
    val start: String,
    val end: String,
) {
    fun contains(date: String): Boolean = date >= start && date <= end
}

sealed interface BudgetCycle {
    data object Calendar : BudgetCycle

    data class Payday(
        val monthlySalary: Map<String, MonthlySalarySettings>,
    ) : BudgetCycle
}

object BudgetCycles {
    const val LATE_PAYDAY_FROM = 16

    fun addMonthId(
        monthId: String,
        delta: Int,
    ): String = YearMonth.parse(monthId.take(7)).plusMonths(delta.toLong()).toString()

    fun configuredPayday(
        monthlySalary: Map<String, MonthlySalarySettings>,
        monthId: String,
    ): Int? {
        val hasSalary = monthlySalary.keys.any { it <= monthId }
        val salary = Finance.getMonthlySalarySettings(monthlySalary, monthId)
        return if (hasSalary && salary.amount > 0.0) salary.dayOfMonth else null
    }

    fun configuredPayday(
        finance: FinanceStore,
        monthId: String,
    ): Int? = configuredPayday(finance.monthlySalary, monthId)

    fun resolve(finance: FinanceStore): BudgetCycle =
        if (finance.budgetCycle?.anchor == BudgetCycleAnchor.PAYDAY) {
            BudgetCycle.Payday(finance.monthlySalary)
        } else {
            BudgetCycle.Calendar
        }

    fun cyclePayday(
        cycle: BudgetCycle,
        monthId: String,
    ): Int? =
        when (cycle) {
            BudgetCycle.Calendar -> null
            is BudgetCycle.Payday -> configuredPayday(cycle.monthlySalary, monthId)
        }

    fun periodStart(
        monthId: String,
        cycle: BudgetCycle = BudgetCycle.Calendar,
    ): String {
        val payday = cyclePayday(cycle, monthId) ?: return "${monthId.take(7)}-01"
        val anchorMonthId = if (payday >= LATE_PAYDAY_FROM) addMonthId(monthId, -1) else monthId.take(7)
        val anchorDate = LocalDate.parse("$anchorMonthId-01")
        return Calendar.buildDateWithDay(anchorDate, payday).toString()
    }

    fun periodRange(
        monthId: String,
        cycle: BudgetCycle = BudgetCycle.Calendar,
    ): DateRange {
        val start = periodStart(monthId, cycle)
        val nextStart = periodStart(addMonthId(monthId, 1), cycle)
        val end = LocalDate.parse(nextStart).minusDays(1).toString()
        return DateRange(start, end)
    }

    fun periodIdOf(
        date: String,
        cycle: BudgetCycle = BudgetCycle.Calendar,
    ): String {
        val monthId = date.take(7)
        if (cycle is BudgetCycle.Calendar) return monthId
        val nextMonthId = addMonthId(monthId, 1)
        if (date >= periodStart(nextMonthId, cycle)) return nextMonthId
        if (date < periodStart(monthId, cycle)) return addMonthId(monthId, -1)
        return monthId
    }

    fun isInRange(
        date: String,
        range: DateRange,
    ): Boolean = date >= range.start && date <= range.end
}
