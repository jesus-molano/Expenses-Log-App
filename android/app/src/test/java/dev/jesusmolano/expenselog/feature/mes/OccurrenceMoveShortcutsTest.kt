package dev.jesusmolano.expenselog.feature.mes

import dev.jesusmolano.expenselog.core.domain.OccurrenceMoveRange
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OccurrenceMoveShortcutsTest {
    @Test
    fun buildsExpectedShortcutsDeduplicatedAndClampedToMoveRange() {
        // 2026-10-16 es viernes: Próximo lunes = 2026-10-19.
        val range = OccurrenceMoveRange(min = "2026-10-01", max = "2026-11-30")
        val shortcuts = buildMoveShortcuts(today = "2026-10-16", dueDate = "2026-10-14", moveRange = range)
        assertEquals(
            listOf(
                MoveDateShortcut("Mañana", "2026-10-17"),
                MoveDateShortcut("Próx. lunes", "2026-10-19"),
                MoveDateShortcut("+7 días", "2026-10-23"),
                MoveDateShortcut("Mes siguiente", "2026-11-14"),
            ),
            shortcuts,
        )
    }

    @Test
    fun filtersOutSameDateOutOfRangeAndDuplicates() {
        // 2026-10-18 es domingo: Mañana == Próx. lunes (2026-10-19), se deduplica.
        val range = OccurrenceMoveRange(min = "2026-10-01", max = "2026-10-31")
        val shortcuts = buildMoveShortcuts(today = "2026-10-18", dueDate = "2026-10-19", moveRange = range)
        assertFalse(shortcuts.any { it.date == "2026-10-19" })
        assertFalse(shortcuts.any { it.date > "2026-10-31" })
        assertTrue(shortcuts.all { it.date in range.min..range.max })
        assertEquals(listOf(MoveDateShortcut("+7 días", "2026-10-26")), shortcuts)
    }
}
