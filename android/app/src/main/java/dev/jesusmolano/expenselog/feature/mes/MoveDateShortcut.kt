package dev.jesusmolano.expenselog.feature.mes

import dev.jesusmolano.expenselog.core.domain.OccurrenceMoveRange
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

data class MoveDateShortcut(
    val label: String,
    val date: String,
)

/**
 * Calcula atajos rápidos inline para mover un cobro («Mañana», «Próx. lunes», «+7 días», «Mes siguiente»),
 * respetando estrictamente `occurrenceMoveRange` y evitando fechas duplicadas o idénticas al vencimiento actual.
 */
fun buildMoveShortcuts(
    today: String,
    dueDate: String,
    moveRange: OccurrenceMoveRange,
): List<MoveDateShortcut> {
    val todayDate = runCatching { LocalDate.parse(today) }.getOrNull() ?: return emptyList()
    val due = runCatching { LocalDate.parse(dueDate) }.getOrNull() ?: return emptyList()
    val nextMonthBase = due.plusMonths(1)
    val nextMonthClamped =
        nextMonthBase.withDayOfMonth(due.dayOfMonth.coerceAtMost(nextMonthBase.lengthOfMonth()))

    val candidates =
        listOf(
            MoveDateShortcut("Mañana", todayDate.plusDays(1).toString()),
            MoveDateShortcut("Próx. lunes", todayDate.with(TemporalAdjusters.next(DayOfWeek.MONDAY)).toString()),
            MoveDateShortcut("+7 días", maxOf(due, todayDate).plusDays(7).toString()),
            MoveDateShortcut("Mes siguiente", nextMonthClamped.toString()),
        )

    val seen = mutableSetOf<String>()
    return candidates.filter { item ->
        item.date in moveRange.min..moveRange.max &&
            item.date != dueDate &&
            seen.add(item.date)
    }
}
