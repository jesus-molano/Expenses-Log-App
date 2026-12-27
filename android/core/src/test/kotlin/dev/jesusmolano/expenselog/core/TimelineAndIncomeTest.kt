package dev.jesusmolano.expenselog.core

import dev.jesusmolano.expenselog.core.commands.CategoryCommands
import dev.jesusmolano.expenselog.core.commands.ExpenseCommands
import dev.jesusmolano.expenselog.core.commands.FinanceCommands
import dev.jesusmolano.expenselog.core.domain.BudgetCycle
import dev.jesusmolano.expenselog.core.domain.CategoryInput
import dev.jesusmolano.expenselog.core.domain.Finance
import dev.jesusmolano.expenselog.core.domain.Timeline
import dev.jesusmolano.expenselog.core.domain.TimelineSectionKind
import dev.jesusmolano.expenselog.core.model.AppLanguage
import dev.jesusmolano.expenselog.core.model.CategoryTone
import dev.jesusmolano.expenselog.core.model.DraftExpense
import dev.jesusmolano.expenselog.core.model.ExpenseStore
import dev.jesusmolano.expenselog.core.model.OccurrenceStatus
import dev.jesusmolano.expenselog.core.model.RecurrenceFrequency
import dev.jesusmolano.expenselog.core.model.RecurrenceRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

class TimelineAndIncomeTest {
    private val today = "2026-10-15"

    @Test
    fun groupsCarryOverSameDaySubtotalsShiftedChargeAndTodayPlaceholder() {
        var store = ExpenseStore(schemaVersion = 3)
        store =
            ExpenseCommands.addExpense(
                store = store,
                draft =
                DraftExpense(
                    name = "Luz",
                    amount = 60.0,
                    categoryName = "Servicios",
                    dueDay = 10,
                    startDate = "2026-09-01",
                    recurrence = RecurrenceRule(RecurrenceFrequency.MONTHLY),
                ),
                initialStatus = OccurrenceStatus.DUE,
                today = LocalDate.parse(today),
                now = "2026-09-01T08:00:00.000Z",
            )
        store =
            ExpenseCommands.addExpense(
                store = store,
                draft =
                DraftExpense(
                    name = "Gimnasio",
                    amount = 35.0,
                    categoryName = "Deporte",
                    dueDay = 20,
                    startDate = "2026-10-01",
                    recurrence = RecurrenceRule(RecurrenceFrequency.MONTHLY),
                ),
                initialStatus = OccurrenceStatus.DUE,
                today = LocalDate.parse(today),
                now = "2026-10-01T08:00:00.000Z",
            )
        store =
            ExpenseCommands.addExpense(
                store = store,
                draft =
                DraftExpense(
                    name = "Fibra",
                    amount = 49.0,
                    categoryName = "Servicios",
                    dueDay = 20,
                    startDate = "2026-10-01",
                    recurrence = RecurrenceRule(RecurrenceFrequency.MONTHLY),
                ),
                initialStatus = OccurrenceStatus.DUE,
                today = LocalDate.parse(today),
                now = "2026-10-01T08:00:00.000Z",
            )
        // Domingo 18 oct -> cargo estimado lunes 19 oct.
        store =
            ExpenseCommands.addExpense(
                store = store,
                draft =
                DraftExpense(
                    name = "Dominical",
                    amount = 15.0,
                    categoryName = "Suscripciones",
                    dueDay = 18,
                    startDate = "2026-10-01",
                    recurrence = RecurrenceRule(RecurrenceFrequency.MONTHLY),
                ),
                initialStatus = OccurrenceStatus.DUE,
                today = LocalDate.parse(today),
                now = "2026-10-01T08:00:00.000Z",
            )

        val occs = Finance.occurrencesDueBetween(store, "2026-09-01", "2026-10-31", AppLanguage.ES)
        val sections =
            Timeline.buildSections(
                occurrences = occs,
                today = today,
                monthId = "2026-10",
                cycle = BudgetCycle.Calendar,
                includeTodayPlaceholder = true,
                language = AppLanguage.ES,
            )

        val carry = sections.first()
        assertEquals(TimelineSectionKind.CARRY_OVER, carry.kind)
        assertTrue(carry.title.contains("septiembre"))

        val todaySection = sections.firstOrNull { it.isTodayAnchor }
        assertNotNull(todaySection)
        assertEquals("day-2026-10-15", todaySection!!.id)
        assertTrue(todaySection.items.isEmpty())

        val sunday = sections.first { it.id == "day-2026-10-18" }
        assertNotNull(sunday.subtitle)
        assertTrue(sunday.subtitle!!.contains("lunes 19"))
        assertFalse(sunday.showSubtotal)

        val day20 = sections.first { it.id == "day-2026-10-20" }
        assertTrue(day20.showSubtotal)
        assertEquals(84.0, day20.total, 0.001)
        assertTrue(sections.indexOf(todaySection) < sections.indexOf(sunday))
        assertTrue(sections.indexOf(sunday) < sections.indexOf(day20))
    }

    @Test
    fun incomeEventUpdateAndRestoreRoundTrip() {
        val base = FinanceCommands.addIncomeEvent(ExpenseStore(schemaVersion = 3), "Bonus", 200.0, "2026-10-10", "Trimestral")
        val added = base.finance.incomeEvents.first()
        val updated =
            FinanceCommands.updateIncomeEvent(
                store = base,
                eventId = added.id,
                name = "Venta bici",
                amount = 150.5,
                receivedAt = "2026-10-12",
                note = "Wallapop",
                now = Instant.parse("2026-10-12T10:00:00.000Z"),
            )
        val afterUpdate = updated.finance.incomeEvents.first()
        assertEquals("Venta bici", afterUpdate.name)
        assertEquals(150.5, afterUpdate.amount, 0.001)
        assertEquals("2026-10-12", afterUpdate.receivedAt)
        assertEquals("Wallapop", afterUpdate.note)

        val deleted = FinanceCommands.deleteIncomeEvent(updated, added.id)
        assertTrue(deleted.finance.incomeEvents.isEmpty())
        assertTrue(added.id in deleted.deleted.incomeEvents)

        val restored = FinanceCommands.restoreIncomeEvent(deleted, afterUpdate, Instant.parse("2026-10-12T11:00:00.000Z"))
        assertEquals(1, restored.finance.incomeEvents.size)
        assertFalse(added.id in restored.deleted.incomeEvents)
        assertEquals("Venta bici", restored.finance.incomeEvents.first().name)
    }

    @Test
    fun categoryCreateAndUpdatePreserveCustomIconAndTone() {
        val (created, id) =
            CategoryCommands.create(
                store = ExpenseStore(schemaVersion = 3),
                input = CategoryInput(name = "Viajes", tone = CategoryTone.BLUE, icon = "Flight"),
                now = "2026-10-15T10:00:00.000Z",
            )
        assertNotNull(id)
        val cat = created.categories.first { it.id == id }
        assertEquals("Flight", cat.icon)
        assertEquals(CategoryTone.BLUE, cat.tone)

        val updated =
            CategoryCommands.update(
                store = created,
                categoryId = id!!,
                name = "Escapadas",
                tone = CategoryTone.ORANGE,
                icon = "Coffee",
                now = "2026-10-15T11:00:00.000Z",
            )
        val after = updated.categories.first { it.id == id }
        assertEquals("Escapadas", after.name)
        assertEquals(CategoryTone.ORANGE, after.tone)
        assertEquals("Coffee", after.icon)
    }
}
