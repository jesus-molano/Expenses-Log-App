package dev.jesusmolano.expenselog.core.domain

import dev.jesusmolano.expenselog.core.model.ExpenseOccurrence
import dev.jesusmolano.expenselog.core.model.OccurrenceStatus
import dev.jesusmolano.expenselog.core.util.MoneyMath

data class MonthPendingSummary(
    val total: Double,
    val count: Int,
    val items: List<ExpenseOccurrence>,
    val spillToNextMonthTotal: Double,
    // Desglose de atrasos arrastrados (Fase 2): en paridad Fase 1 quedan en 0 / monthTotal.
    val monthTotal: Double = total,
    val overdueCarryOverTotal: Double = 0.0,
    val overdueCarryOverCount: Int = 0,
)

object Pending {
    fun isOccurrenceOverdue(
        status: OccurrenceStatus,
        estimatedChargeDate: String,
        today: String,
    ): Boolean = status == OccurrenceStatus.DUE && estimatedChargeDate < today

    fun isOccurrenceOverdue(
        occurrence: ExpenseOccurrence,
        today: String,
    ): Boolean = isOccurrenceOverdue(occurrence.status, occurrence.estimatedChargeDate, today)

    fun monthPendingSummary(
        occurrences: List<ExpenseOccurrence>,
        monthId: String,
        range: DateRange = DateRange("$monthId-01", "$monthId-31"),
        includeCarryOver: Boolean = false,
    ): MonthPendingSummary {
        val monthItems =
            occurrences.filter {
                it.status == OccurrenceStatus.DUE && it.dueDate >= range.start && it.dueDate <= range.end
            }
        val carryOverItems =
            if (includeCarryOver) {
                occurrences.filter { it.status == OccurrenceStatus.DUE && it.dueDate < range.start }
            } else {
                emptyList()
            }
        val monthTotal = MoneyMath.roundCents(monthItems.sumOf { it.template.amount })
        val carryTotal = MoneyMath.roundCents(carryOverItems.sumOf { it.template.amount })
        val allItems = if (includeCarryOver) carryOverItems + monthItems else monthItems
        return MonthPendingSummary(
            total = MoneyMath.roundCents(monthTotal + carryTotal),
            count = allItems.size,
            items = allItems,
            spillToNextMonthTotal =
                MoneyMath.roundCents(
                    monthItems.filter { it.estimatedChargeDate > range.end }.sumOf { it.template.amount },
                ),
            monthTotal = monthTotal,
            overdueCarryOverTotal = carryTotal,
            overdueCarryOverCount = carryOverItems.size,
        )
    }
}
