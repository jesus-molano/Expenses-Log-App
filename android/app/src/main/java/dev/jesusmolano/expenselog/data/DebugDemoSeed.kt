package dev.jesusmolano.expenselog.data

import dev.jesusmolano.expenselog.core.commands.ExpenseCommands
import dev.jesusmolano.expenselog.core.commands.FinanceCommands
import dev.jesusmolano.expenselog.core.domain.Finance
import dev.jesusmolano.expenselog.core.model.BalanceAccount
import dev.jesusmolano.expenselog.core.model.BalanceAccountRole
import dev.jesusmolano.expenselog.core.model.BalanceCheckin
import dev.jesusmolano.expenselog.core.model.DraftExpense
import dev.jesusmolano.expenselog.core.model.ExpenseReminderSettings
import dev.jesusmolano.expenselog.core.model.ExpenseStore
import dev.jesusmolano.expenselog.core.model.OccurrenceStatus
import dev.jesusmolano.expenselog.core.model.RecurrenceFrequency
import dev.jesusmolano.expenselog.core.model.RecurrenceRule
import dev.jesusmolano.expenselog.core.store.StoreNormalization
import dev.jesusmolano.expenselog.core.util.IsoTimestamps
import java.time.Instant
import java.time.LocalDate

/**
 * Datos realistas en español solo para QA en builds debug (emulador o desarrollo).
 */
object DebugDemoSeed {
    fun build(today: LocalDate = LocalDate.now()): ExpenseStore {
        val month = today.withDayOfMonth(1)
        val prevMonth = month.minusMonths(1)
        val twoMonthsAgo = month.minusMonths(2)
        val now = Instant.now()
        val nowIso = IsoTimestamps.format(now)

        var store = ExpenseStore(schemaVersion = 3)
        store =
            FinanceCommands.updateMonthlySalary(
                store = store,
                monthId = twoMonthsAgo.toString().take(7),
                salaryAmount = 2450.0,
                salaryDay = 28,
                now = now,
            )
        store =
            FinanceCommands.updateSavingsTarget(
                store = store,
                monthId = twoMonthsAgo.toString().take(7),
                target = 450.0,
                now = now,
            )

        val drafts =
            listOf(
                DraftExpense(
                    name = "Alquiler",
                    amount = 850.0,
                    categoryName = "Casa",
                    dueDay = 1,
                    startDate = twoMonthsAgo.toString(),
                    recurrence = RecurrenceRule(RecurrenceFrequency.MONTHLY),
                    reminder = ExpenseReminderSettings(enabled = true, daysBeforeCharge = 2),
                ),
                DraftExpense(
                    name = "Luz Endesa",
                    amount = 62.40,
                    categoryName = "Servicios",
                    dueDay = 14,
                    startDate = twoMonthsAgo.toString(),
                    recurrence = RecurrenceRule(RecurrenceFrequency.MONTHLY),
                    reminder = ExpenseReminderSettings(enabled = true, daysBeforeCharge = 3),
                ),
                DraftExpense(
                    name = "Fibra y móvil",
                    amount = 49.00,
                    categoryName = "Servicios",
                    dueDay = 8,
                    startDate = twoMonthsAgo.toString(),
                    recurrence = RecurrenceRule(RecurrenceFrequency.MONTHLY),
                ),
                DraftExpense(
                    name = "Gimnasio",
                    amount = 34.90,
                    categoryName = "Deporte",
                    dueDay = 5,
                    startDate = twoMonthsAgo.toString(),
                    recurrence = RecurrenceRule(RecurrenceFrequency.MONTHLY),
                ),
                DraftExpense(
                    name = "Spotify Duo",
                    amount = 14.99,
                    categoryName = "Suscripciones",
                    dueDay = 21,
                    startDate = twoMonthsAgo.toString(),
                    recurrence = RecurrenceRule(RecurrenceFrequency.MONTHLY),
                ),
                DraftExpense(
                    name = "Agua",
                    amount = 24.50,
                    categoryName = "Servicios",
                    dueDay = 14,
                    startDate = twoMonthsAgo.toString(),
                    recurrence = RecurrenceRule(RecurrenceFrequency.MONTHLY),
                    reminder = ExpenseReminderSettings(enabled = true, daysBeforeCharge = 2),
                ),
                DraftExpense(
                    name = "Nube fotos",
                    amount = 9.99,
                    categoryName = "Suscripciones",
                    dueDay = 29,
                    startDate = twoMonthsAgo.toString(),
                    recurrence = RecurrenceRule(RecurrenceFrequency.MONTHLY),
                ),
                DraftExpense(
                    name = "Seguro coche",
                    amount = 420.00,
                    categoryName = "Vehiculo",
                    dueDay = 18,
                    startDate = month.plusMonths(2).withDayOfMonth(18).toString(),
                    recurrence = RecurrenceRule(RecurrenceFrequency.YEARLY, annualMonth = month.plusMonths(2).monthValue),
                    reminder = ExpenseReminderSettings(enabled = true, daysBeforeCharge = 14),
                ),
                DraftExpense(
                    name = "IBI",
                    amount = 280.00,
                    categoryName = "Casa",
                    dueDay = 10,
                    startDate = month.plusMonths(4).withDayOfMonth(10).toString(),
                    recurrence = RecurrenceRule(RecurrenceFrequency.YEARLY, annualMonth = month.plusMonths(4).monthValue),
                    reminder = ExpenseReminderSettings(enabled = true, daysBeforeCharge = 14),
                ),
            )
        for (draft in drafts) {
            store =
                ExpenseCommands.addExpense(
                    store = store,
                    draft = draft,
                    initialStatus = OccurrenceStatus.DUE,
                    today = today,
                    now = nowIso,
                )
        }

        // Marca el mes de hace 2 meses pagado para que no arrastre basura antigua.
        val oldOccs =
            Finance.occurrencesDueBetween(
                store,
                twoMonthsAgo.toString(),
                twoMonthsAgo.withDayOfMonth(twoMonthsAgo.lengthOfMonth()).toString(),
            )
        store = ExpenseCommands.markOccurrencesPaid(store, oldOccs, nowIso) { "${it.dueDate}T10:00:00.000Z" }

        // Mes pasado: paga todo menos Luz (crea un atraso arrastrado visible).
        val prevOccs =
            Finance.occurrencesDueBetween(
                store,
                prevMonth.toString(),
                prevMonth.withDayOfMonth(prevMonth.lengthOfMonth()).toString(),
            )
        val prevPaid = prevOccs.filterNot { it.template.name.startsWith("Luz") }
        store = ExpenseCommands.markOccurrencesPaid(store, prevPaid, nowIso) { "${it.dueDate}T10:00:00.000Z" }

        // Mes actual: paga Alquiler y Fibra, salta Spotify para mostrar bloque «Saltados (1)».
        val curOccs = Finance.occurrencesDueBetween(store, month.toString(), month.withDayOfMonth(month.lengthOfMonth()).toString())
        curOccs.firstOrNull { it.template.name == "Alquiler" }?.let {
            store = ExpenseCommands.payOccurrence(store, it, 850.0, month.withDayOfMonth(2).toString(), now)
        }
        curOccs.firstOrNull { it.template.name.startsWith("Fibra") }?.let {
            store = ExpenseCommands.payOccurrence(store, it, 52.10, month.withDayOfMonth(8).toString(), now)
        }
        curOccs.firstOrNull { it.template.name.startsWith("Spotify") }?.let {
            store = ExpenseCommands.skipOccurrence(store, it, nowIso)
        }

        // Apuntes de ahorro del mes actual: 3 depósitos y 1 retirada.
        val curMonthId = month.toString().take(7)
        store =
            FinanceCommands.addSavingsEntry(
                store,
                curMonthId,
                month.withDayOfMonth(1).toString(),
                250.0,
                "Traspaso nómina",
                "sav-demo-1",
                now,
            )
        store =
            FinanceCommands.addSavingsEntry(
                store,
                curMonthId,
                month.withDayOfMonth(6).toString(),
                110.0,
                "Venta Wallapop",
                "sav-demo-2",
                now,
            )
        store =
            FinanceCommands.addSavingsEntry(
                store,
                curMonthId,
                month.withDayOfMonth(11).toString(),
                -40.0,
                "Regalo cumple",
                "sav-demo-3",
                now,
            )
        store =
            FinanceCommands.addSavingsEntry(
                store,
                curMonthId,
                month.withDayOfMonth(14).toString(),
                80.0,
                "Redondeo semana",
                "sav-demo-4",
                now,
            )

        val prevMonthId = prevMonth.toString().take(7)
        store =
            FinanceCommands.addSavingsEntry(
                store,
                prevMonthId,
                prevMonth.withDayOfMonth(2).toString(),
                320.0,
                "Mes anterior",
                "sav-demo-prev",
                now,
            )

        store =
            FinanceCommands.addIncomeEvent(
                store,
                "Venta bici",
                120.0,
                month.withDayOfMonth(9).toString(),
                "Extra puntual",
            )

        // Saldo manual reciente para probar el indicador opcional de cobertura en Mes y Ahorro.
        store =
            store.copy(
                finance =
                store.finance.copy(
                    balanceCheckins =
                    mapOf(
                        today.toString() to BalanceCheckin(1420.50, nowIso),
                    ),
                    balanceAccounts =
                    mapOf(
                        "acc-ahorro" to
                            BalanceAccount(
                                name = "Cuenta remunerada",
                                role = BalanceAccountRole.SAVINGS,
                                order = 1,
                                createdAt = nowIso,
                                updatedAt = nowIso,
                            ),
                    ),
                    accountCheckins =
                    mapOf(
                        "acc-ahorro:$today" to BalanceCheckin(6450.0, nowIso),
                    ),
                ),
            )
        return StoreNormalization.normalize(store, today, migrateSavingsToEntries = true)
    }
}
