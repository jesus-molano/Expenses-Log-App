package dev.jesusmolano.expenselog.reminders

import dev.jesusmolano.expenselog.core.commands.ExpenseCommands
import dev.jesusmolano.expenselog.core.model.DraftExpense
import dev.jesusmolano.expenselog.core.model.ExpenseReminderSettings
import dev.jesusmolano.expenselog.core.model.ExpenseStore
import dev.jesusmolano.expenselog.core.model.MonthlySalarySettings
import dev.jesusmolano.expenselog.core.model.RecurrenceFrequency
import dev.jesusmolano.expenselog.core.model.RecurrenceRule
import dev.jesusmolano.expenselog.core.model.ReminderPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class ReminderPlannerTest {
    private fun storeWithUpcomingAndPayday(): ExpenseStore {
        val base = ExpenseStore(
            schemaVersion = 3,
            preferences = dev.jesusmolano.expenselog.core.model.StorePreferences(
                reminders = ReminderPreferences(
                    defaultEnabled = true,
                    defaultDaysBefore = 3,
                    onChargeDay = true,
                    monthClose = true,
                    payday = true,
                    pushHour = 9,
                    timeZone = "Atlantic/Canary",
                    updatedAt = "2026-10-01T00:00:00.000Z",
                ),
            ),
            finance = dev.jesusmolano.expenselog.core.model.FinanceStore(
                monthlySalary = mapOf(
                    "2026-01" to MonthlySalarySettings(2200.0, 29, "2026-01-01T00:00:00.000Z"),
                ),
            ),
        )
        return ExpenseCommands.addExpense(
            store = base,
            draft = DraftExpense(
                name = "Luz",
                amount = 65.0,
                categoryName = "Hogar",
                dueDay = 30,
                startDate = "2026-10-01",
                recurrence = RecurrenceRule(RecurrenceFrequency.MONTHLY),
                reminder = ExpenseReminderSettings(enabled = true, daysBeforeCharge = 2),
            ),
            today = LocalDate.parse("2026-10-29"),
            now = "2026-10-01T08:00:00.000Z",
        )
    }

    @Test
    fun plansOccurrencePaydayAndMonthCloseAndRespectsDedupe() {
        val store = storeWithUpcomingAndPayday()
        val now = Instant.parse("2026-10-29T07:00:00.000Z")
        val first = ReminderPlanner.plan(store, now, emptySet(), ZoneId.of("UTC"))
        assertTrue("must include Luz reminder", first.any { it.title == "Luz" })
        assertTrue("must include payday reminder", first.any { it.title == "Día de cobro" })
        assertTrue("must include month close reminder", first.any { it.title == "Cierre de mes" })

        val delivered = first.map { it.dedupeKey }.toSet()
        val second = ReminderPlanner.plan(store, now, delivered, ZoneId.of("UTC"))
        assertEquals(0, second.size)
    }

    @Test
    fun triggerRespectsConfiguredTimezoneAndHour() {
        val store = storeWithUpcomingAndPayday()
        val earlyUtc = Instant.parse("2026-10-29T07:00:00.000Z")
        val planned = ReminderPlanner.plan(store, earlyUtc, emptySet(), ZoneId.of("UTC"))
        val payday = planned.first { it.title == "Día de cobro" }
        assertEquals(Instant.parse("2026-10-29T09:00:00.000Z").toEpochMilli(), payday.triggerAtMillis)
    }
}
