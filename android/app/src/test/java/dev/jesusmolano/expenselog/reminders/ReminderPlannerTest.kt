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

    @Test
    fun looksAheadSevenDaysAndExcludesPaidOrSkippedCharges() {
        val base =
            ExpenseStore(
                schemaVersion = 3,
                preferences =
                dev.jesusmolano.expenselog.core.model.StorePreferences(
                    reminders =
                    ReminderPreferences(
                        defaultEnabled = true,
                        defaultDaysBefore = 1,
                        onChargeDay = true,
                        pushHour = 8,
                        timeZone = "UTC",
                        updatedAt = "2026-10-01T00:00:00.000Z",
                    ),
                ),
            )
        val withUpcoming =
            ExpenseCommands.addExpense(
                store = base,
                draft =
                DraftExpense(
                    name = "Internet",
                    amount = 40.0,
                    categoryName = "Servicios",
                    dueDay = 18,
                    startDate = "2026-10-01",
                    recurrence = RecurrenceRule(RecurrenceFrequency.MONTHLY),
                    reminder = ExpenseReminderSettings(enabled = true, daysBeforeCharge = 1),
                ),
                today = LocalDate.parse("2026-10-14"),
                now = "2026-10-01T08:00:00.000Z",
            )
        val now = Instant.parse("2026-10-14T20:00:00.000Z")
        val planned = ReminderPlanner.plan(withUpcoming, now, emptySet(), ZoneId.of("UTC"))
        val upcoming = planned.firstOrNull { it.title == "Internet" }
        assertTrue("must schedule future day reminder ahead of time", upcoming != null)
        // 2026-10-18 es domingo: el cargo estimado pasa al lunes 19 y el aviso de 1 día antes cae el domingo 18 a las 08:00 UTC.
        assertEquals(Instant.parse("2026-10-18T08:00:00.000Z").toEpochMilli(), upcoming!!.triggerAtMillis)

        // Si el cobro ya está pagado, no se planifica ningún aviso.
        val occ =
            dev.jesusmolano.expenselog.core.domain.Finance
                .occurrencesDueBetween(withUpcoming, "2026-10-01", "2026-10-31")
                .first()
        val paid = ExpenseCommands.togglePaid(withUpcoming, occ, now)
        val afterPaid = ReminderPlanner.plan(paid, now, emptySet(), ZoneId.of("UTC"))
        assertTrue("paid occurrence must not be reminded", afterPaid.none { it.title == "Internet" })
    }

    @Test
    fun remindsToSaveAndCloseWhenMonthIsSettledWithoutSavings() {
        val base = storeWithUpcomingAndPayday()
        val occ =
            dev.jesusmolano.expenselog.core.domain.Finance
                .occurrencesDueBetween(base, "2026-10-01", "2026-10-31")
                .first()
        val now = Instant.parse("2026-10-29T07:00:00.000Z")
        val settledNoTarget = ExpenseCommands.togglePaid(base, occ, now)
        val noTargetPlanned = ReminderPlanner.plan(settledNoTarget, now, emptySet(), ZoneId.of("UTC"))
        assertTrue(
            "must not remind without a savings target",
            noTargetPlanned.none { it.dedupeKey == "month-close-savings:2026-10" },
        )

        val settled =
            dev.jesusmolano.expenselog.core.commands.FinanceCommands.updateSavingsTarget(
                settledNoTarget,
                "2026-10",
                300.0,
                now,
            )
        val planned = ReminderPlanner.plan(settled, now, emptySet(), ZoneId.of("UTC"))
        assertTrue(
            "must remind to save when month is settled with target and no savings",
            planned.any { it.dedupeKey == "month-close-savings:2026-10" },
        )

        val withSavings =
            dev.jesusmolano.expenselog.core.commands.FinanceCommands.addSavingsEntry(
                store = settled,
                monthId = "2026-10",
                date = "2026-10-29",
                amount = 200.0,
                note = "Nómina",
                id = "sav-1",
                now = now,
            )
        val afterSavings = ReminderPlanner.plan(withSavings, now, emptySet(), ZoneId.of("UTC"))
        assertTrue(
            "must not remind once savings exist",
            afterSavings.none { it.dedupeKey == "month-close-savings:2026-10" },
        )
    }
}
