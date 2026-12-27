package dev.jesusmolano.expenselog.core.domain

import dev.jesusmolano.expenselog.core.model.AppLanguage
import dev.jesusmolano.expenselog.core.model.ExpenseOccurrence
import dev.jesusmolano.expenselog.core.model.OccurrenceStatus
import dev.jesusmolano.expenselog.core.util.MoneyMath
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

enum class TimelineSectionKind {
    CARRY_OVER,
    OVERDUE,
    TODAY,
    FUTURE,
    PAID,
}

data class TimelineSection(
    val id: String,
    val kind: TimelineSectionKind,
    val title: String,
    val subtitle: String?,
    val anchorDate: String,
    val total: Double,
    val items: List<ExpenseOccurrence>,
    val showSubtotal: Boolean,
    val isTodayAnchor: Boolean,
)

/**
 * Agrupación cronológica por días para la pestaña **Mes** (inspirada en `timeline.ts`):
 * - Cobros atrasados arrastrados de meses abiertos previos arriba, agrupados por mes de origen.
 * - Cobros del mes agrupados por `dueDate` con nota de cargo desplazado y subtotal cuando hay > 1.
 * - Ancla física de «Hoy» garantizada en el mes activo si `includeTodayPlaceholder` es verdadero.
 */
object Timeline {
    private val esMonthFmt = DateTimeFormatter.ofPattern("LLLL", Locale.forLanguageTag("es-ES"))
    private val enMonthFmt = DateTimeFormatter.ofPattern("LLLL", Locale.US)

    fun buildSections(
        occurrences: List<ExpenseOccurrence>,
        today: String,
        monthId: String,
        cycle: BudgetCycle = BudgetCycle.Calendar,
        includeTodayPlaceholder: Boolean = true,
        language: AppLanguage = AppLanguage.ES,
    ): List<TimelineSection> {
        val activeMonthId = BudgetCycles.periodIdOf(today, cycle)
        val isTodayMonth = monthId == activeMonthId
        val tomorrow = LocalDate.parse(today).plusDays(1).toString()

        val carryOverGroups = LinkedHashMap<String, MutableList<ExpenseOccurrence>>()
        val dayGroups = LinkedHashMap<String, MutableList<ExpenseOccurrence>>()

        for (occ in occurrences) {
            val dueMonthId = BudgetCycles.periodIdOf(occ.dueDate, cycle)
            val isCarryOver =
                occ.status == OccurrenceStatus.DUE &&
                    Pending.isOccurrenceOverdue(occ, today) &&
                    dueMonthId < monthId
            if (isCarryOver) {
                carryOverGroups.getOrPut(dueMonthId) { mutableListOf() }.add(occ)
            } else {
                dayGroups.getOrPut(occ.dueDate) { mutableListOf() }.add(occ)
            }
        }

        val sections = mutableListOf<TimelineSection>()

        carryOverGroups.entries
            .sortedBy { it.key }
            .forEach { (originMonthId, rawItems) ->
                val items = sortItems(rawItems)
                val monthLabel = monthName(originMonthId, language)
                sections.add(
                    TimelineSection(
                        id = "carry-over-$originMonthId",
                        kind = TimelineSectionKind.CARRY_OVER,
                        title = if (language == AppLanguage.EN) "Overdue from $monthLabel" else "Atrasados de $monthLabel",
                        subtitle = if (language == AppLanguage.EN) "Carried over from previous month" else "Pendiente del mes anterior",
                        anchorDate = items.first().dueDate,
                        total = MoneyMath.roundCents(items.sumOf { Finance.occurrenceAmount(it) }),
                        items = items,
                        showSubtotal = items.size > 1,
                        isTodayAnchor = false,
                    ),
                )
            }

        dayGroups.entries
            .sortedBy { it.key }
            .forEach { (date, rawItems) ->
                val items = sortItems(rawItems)
                val isToday = isTodayMonth && date == today
                val isTomorrow = isTodayMonth && date == tomorrow
                val hasDue = items.any { it.status == OccurrenceStatus.DUE }
                val allPaid = items.all { it.status == OccurrenceStatus.PAID }
                val hasOverdue = items.any { it.status == OccurrenceStatus.DUE && Pending.isOccurrenceOverdue(it, today) }
                val shiftedDue = items.firstOrNull { it.status == OccurrenceStatus.DUE && it.estimatedChargeDate != it.dueDate }
                val includeMonth = date.take(7) != monthId
                val shortDay =
                    if (includeMonth) {
                        Calendar.formatWeekdayDayMonth(date, language)
                    } else {
                        Calendar.formatWeekdayDay(date, language)
                    }
                val title =
                    when {
                        isToday -> if (language == AppLanguage.EN) "Today · $shortDay" else "Hoy · $shortDay"
                        isTomorrow -> if (language == AppLanguage.EN) "Tomorrow · $shortDay" else "Mañana · $shortDay"
                        else -> shortDay
                    }
                val subtitle =
                    when {
                        shiftedDue != null -> {
                            val est = Calendar.formatWeekdayDay(shiftedDue.estimatedChargeDate, language)
                            if (language == AppLanguage.EN) "Est. charge $est" else "Cargo est. $est"
                        }

                        allPaid -> {
                            if (language == AppLanguage.EN) "Paid" else "Pagado"
                        }

                        else -> {
                            null
                        }
                    }
                val kind =
                    when {
                        isToday -> TimelineSectionKind.TODAY
                        allPaid -> TimelineSectionKind.PAID
                        hasOverdue -> TimelineSectionKind.OVERDUE
                        else -> TimelineSectionKind.FUTURE
                    }
                val subtotal =
                    if (hasDue) {
                        MoneyMath.roundCents(items.filter { it.status == OccurrenceStatus.DUE }.sumOf { Finance.occurrenceAmount(it) })
                    } else {
                        MoneyMath.roundCents(items.sumOf { Finance.occurrenceAmount(it) })
                    }
                sections.add(
                    TimelineSection(
                        id = "day-$date",
                        kind = kind,
                        title = title,
                        subtitle = subtitle,
                        anchorDate = date,
                        total = subtotal,
                        items = items,
                        showSubtotal = items.size > 1,
                        isTodayAnchor = isToday,
                    ),
                )
            }

        if (includeTodayPlaceholder && isTodayMonth && sections.none { it.isTodayAnchor }) {
            val todayLabel =
                if (language == AppLanguage.EN) {
                    "Today · ${Calendar.formatWeekdayDay(today, language)}"
                } else {
                    "Hoy · ${Calendar.formatWeekdayDay(today, language)}"
                }
            val placeholder =
                TimelineSection(
                    id = "day-$today",
                    kind = TimelineSectionKind.TODAY,
                    title = todayLabel,
                    subtitle = null,
                    anchorDate = today,
                    total = 0.0,
                    items = emptyList(),
                    showSubtotal = false,
                    isTodayAnchor = true,
                )
            val insertIdx =
                sections.indexOfFirst { it.kind != TimelineSectionKind.CARRY_OVER && it.anchorDate > today }
            if (insertIdx >= 0) {
                sections.add(insertIdx, placeholder)
            } else {
                sections.add(placeholder)
            }
        }

        return sections
    }

    private fun sortItems(items: List<ExpenseOccurrence>): List<ExpenseOccurrence> = items.sortedWith(
        compareBy<ExpenseOccurrence> { it.estimatedChargeDate }
            .thenBy { it.sortOrder }
            .thenBy { it.template.name },
    )

    private fun monthName(
        monthId: String,
        language: AppLanguage,
    ): String {
        val date = Calendar.parseDateOrNull("${monthId.take(7)}-01") ?: return monthId
        val fmt = if (language == AppLanguage.EN) enMonthFmt else esMonthFmt
        return date.format(fmt).replace(".", "")
    }
}
