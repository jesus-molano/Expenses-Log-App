package dev.jesusmolano.expenselog.core

import dev.jesusmolano.expenselog.core.commands.AccountCommands
import dev.jesusmolano.expenselog.core.commands.FinanceCommands
import dev.jesusmolano.expenselog.core.domain.BudgetCycles
import dev.jesusmolano.expenselog.core.domain.Finance
import dev.jesusmolano.expenselog.core.domain.SavingsClosePrompt
import dev.jesusmolano.expenselog.core.domain.SavingsInsights
import dev.jesusmolano.expenselog.core.model.AppLanguage
import dev.jesusmolano.expenselog.core.model.BalanceAccount
import dev.jesusmolano.expenselog.core.model.BalanceAccountRole
import dev.jesusmolano.expenselog.core.model.BudgetCycleAnchor
import dev.jesusmolano.expenselog.core.model.ExpenseStore
import dev.jesusmolano.expenselog.core.model.ExpenseTemplate
import dev.jesusmolano.expenselog.core.model.FinanceStore
import dev.jesusmolano.expenselog.core.model.MonthlySalarySettings
import dev.jesusmolano.expenselog.core.model.MonthlySavingsTarget
import dev.jesusmolano.expenselog.core.model.RecurrenceFrequency
import dev.jesusmolano.expenselog.core.model.RecurrenceRule
import dev.jesusmolano.expenselog.core.model.SavingsEntry
import dev.jesusmolano.expenselog.core.store.StoreMerge
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

class SavingsInsightsTest {
    private val rentTemplate =
        ExpenseTemplate(
            id = "exp-rent",
            userId = "user-1",
            name = "Alquiler",
            description = "",
            amount = 1300.0,
            currency = "EUR",
            categoryId = "cat-home",
            startDate = "2026-01-01",
            dueDay = 1,
            recurrence = RecurrenceRule(RecurrenceFrequency.MONTHLY),
            active = true,
            createdAt = "2026-01-01T08:00:00.000Z",
            updatedAt = "2026-01-01T08:00:00.000Z",
        )

    private val annualInsurance =
        ExpenseTemplate(
            id = "exp-ins",
            userId = "user-1",
            name = "Seguro",
            description = "",
            amount = 600.0,
            currency = "EUR",
            categoryId = "cat-car",
            startDate = "2026-06-15",
            dueDay = 15,
            recurrence = RecurrenceRule(RecurrenceFrequency.YEARLY, annualMonth = 6),
            active = true,
            createdAt = "2026-01-01T08:00:00.000Z",
            updatedAt = "2026-01-01T08:00:00.000Z",
        )

    private fun baseStore(
        salary: Double = 2000.0,
        payday: Int = 28,
        target: Double = 450.0,
        targetFrom: String = "2026-01",
        templates: List<ExpenseTemplate> = listOf(rentTemplate),
    ): ExpenseStore = ExpenseStore(
        schemaVersion = 3,
        templates = templates,
        finance =
        FinanceStore(
            monthlySalary = mapOf("2026-01" to MonthlySalarySettings(salary, payday, "2026-01-01T00:00:00.000Z")),
            monthlySavingsTargets = mapOf(targetFrom to MonthlySavingsTarget(target, "2026-01-01T00:00:00.000Z")),
        ),
    )

    @Test
    fun availableToSetAsideExhaustsProperlyAcrossMultipleContributions() {
        val base =
            baseStore(
                salary = 2000.0,
                target = 450.0,
                templates = listOf(rentTemplate.copy(startDate = "2026-03-01")),
            )
        val today = "2026-03-10"
        val cycle = BudgetCycles.resolve(base.finance)

        // 2000 - 1300 = 700 apartable inicial
        val i0 = SavingsInsights.buildMonthInsight(base, "2026-03", today, cycle, "2026-03", AppLanguage.ES)
        assertEquals(700.0, i0.availableToSetAside, 0.001)
        assertEquals(450.0, i0.suggestedQuickAmount, 0.001)

        val s1 =
            FinanceCommands.addSavingsEntry(
                base,
                "2026-03",
                "2026-03-10",
                250.0,
                "Parte 1",
                "sav-1",
                Instant.parse("2026-03-10T10:00:00.000Z"),
            )
        val i1 = SavingsInsights.buildMonthInsight(s1, "2026-03", today, cycle, "2026-03", AppLanguage.ES)
        assertEquals(450.0, i1.availableToSetAside, 0.001)
        assertEquals(200.0, i1.remainingToTarget, 0.001)
        assertEquals(200.0, i1.suggestedQuickAmount, 0.001)

        val s2 =
            FinanceCommands.addSavingsEntry(
                s1,
                "2026-03",
                "2026-03-12",
                250.0,
                "Parte 2",
                "sav-2",
                Instant.parse("2026-03-12T10:00:00.000Z"),
            )
        val i2 = SavingsInsights.buildMonthInsight(s2, "2026-03", today, cycle, "2026-03", AppLanguage.ES)
        assertEquals(200.0, i2.availableToSetAside, 0.001)
        assertEquals(0.0, i2.remainingToTarget, 0.001)
        assertEquals(50.0, i2.overTargetAmount, 0.001)
        assertEquals(200.0, i2.suggestedQuickAmount, 0.001)

        val s3 =
            FinanceCommands.addSavingsEntry(
                s2,
                "2026-03",
                "2026-03-15",
                200.0,
                "Resto",
                "sav-3",
                Instant.parse("2026-03-15T10:00:00.000Z"),
            )
        val i3 = SavingsInsights.buildMonthInsight(s3, "2026-03", today, cycle, "2026-03", AppLanguage.ES)
        assertEquals(0.0, i3.availableToSetAside, 0.001)
    }

    @Test
    fun availableToSetAsideDeductsCarryOverAndProvision() {
        val store =
            baseStore(
                salary = 2000.0,
                target = 300.0,
                templates = listOf(rentTemplate.copy(amount = 800.0, startDate = "2026-02-01"), annualInsurance),
            )
        // Febrero sin pagar = 800 de atraso. Marzo = 800. Capacidad = 2000 - 800 = 1200.
        // Antes de provisión = 1200 - 800 = 400. Seguro 600 en junio desde marzo (4 meses) = 150/mes.
        // Apartable final = 400 - 150 = 250.
        val cycle = BudgetCycles.resolve(store.finance)
        val insight = SavingsInsights.buildMonthInsight(store, "2026-03", "2026-03-10", cycle, "2026-03", AppLanguage.ES)
        assertEquals(800.0, insight.carryOverPending, 0.001)
        assertEquals(150.0, insight.provisionMonthly, 0.001)
        assertEquals(400.0, insight.availableBeforeProvision, 0.001)
        assertEquals(250.0, insight.availableToSetAside, 0.001)
    }

    @Test
    fun nonActiveMonthsReportZeroAvailableAndPaydayFlagsAwaitingSalary() {
        val store = baseStore(salary = 2000.0, payday = 28, target = 450.0)
        val cycle = BudgetCycles.resolve(store.finance)

        val past = SavingsInsights.buildMonthInsight(store, "2026-02", "2026-03-10", cycle, "2026-03", AppLanguage.ES)
        val future = SavingsInsights.buildMonthInsight(store, "2026-04", "2026-03-10", cycle, "2026-03", AppLanguage.ES)
        assertEquals(0.0, past.availableToSetAside, 0.001)
        assertEquals(0.0, past.availableBeforeProvision, 0.001)
        assertEquals(0.0, future.availableToSetAside, 0.001)
        assertFalse(past.isActiveMonth)

        val beforePayday = SavingsInsights.buildMonthInsight(store, "2026-03", "2026-03-20", cycle, "2026-03", AppLanguage.ES)
        assertTrue("before payday without receipt must be awaiting salary", beforePayday.awaitingSalary)

        val onPayday = SavingsInsights.buildMonthInsight(store, "2026-03", "2026-03-28", cycle, "2026-03", AppLanguage.ES)
        assertTrue(onPayday.awaitingSalary)

        val withReceipt =
            FinanceCommands.recordSalaryReceipt(
                store,
                "2026-03",
                2000.0,
                "2026-03-28",
                Instant.parse("2026-03-28T09:00:00.000Z"),
            )
        val confirmed = SavingsInsights.buildMonthInsight(withReceipt, "2026-03", "2026-03-28", cycle, "2026-03", AppLanguage.ES)
        assertFalse(confirmed.awaitingSalary)
    }

    @Test
    fun savingsEntryCommandsDeriveMonthIdFromDateAndReconcileBothMonths() {
        val base = baseStore()
        // Alta en marzo pero con fecha de febrero -> debe vivir en 2026-02.
        val added =
            FinanceCommands.addSavingsEntry(
                base,
                "2026-03",
                "2026-02-20",
                150.0,
                "Ajuste feb",
                "sav-1",
                Instant.parse("2026-03-01T10:00:00.000Z"),
            )
        assertEquals("2026-02", added.finance.savingsEntries["sav-1"]?.monthId)
        assertEquals(150.0, Finance.getMonthlySavingsAmount(added.finance, "2026-02"), 0.001)
        assertEquals(0.0, Finance.getMonthlySavingsAmount(added.finance, "2026-03"), 0.001)
        assertEquals(150.0, added.finance.monthlySavingsContributions["2026-02"]?.amount)
        assertNull(added.finance.monthlySavingsContributions["2026-03"])

        // Editar moviendo la fecha a marzo -> deja lápida en febrero y crea un apunte nuevo en marzo.
        val moved =
            FinanceCommands.updateSavingsEntry(
                added,
                "sav-1",
                "2026-03-05",
                180.0,
                "Movido a mar",
                Instant.parse("2026-03-05T10:00:00.000Z"),
                movedEntryId = "sav-1-moved",
            )
        assertNotNull("original id must be tombstoned in origin month", moved.finance.savingsEntries["sav-1"]?.deletedAt)
        assertEquals("2026-02", moved.finance.savingsEntries["sav-1"]?.monthId)
        assertEquals("2026-03", moved.finance.savingsEntries["sav-1-moved"]?.monthId)
        assertEquals(0.0, Finance.getMonthlySavingsAmount(moved.finance, "2026-02"), 0.001)
        assertEquals(180.0, Finance.getMonthlySavingsAmount(moved.finance, "2026-03"), 0.001)
        assertNull(moved.finance.monthlySavingsContributions["2026-02"])
        assertEquals(180.0, moved.finance.monthlySavingsContributions["2026-03"]?.amount)

        // Editar solo nota o importe NO cambia el monthId heredado aunque date esté en otro mes.
        val legacyCrossMonth =
            base.copy(
                finance =
                base.finance.copy(
                    savingsEntries =
                    mapOf(
                        "legacy:2026-03" to
                            SavingsEntry(
                                id = "legacy:2026-03",
                                monthId = "2026-03",
                                date = "2026-04-02",
                                amount = 300.0,
                                note = null,
                                createdAt = "2026-04-02T10:00:00.000Z",
                                updatedAt = "2026-04-02T10:00:00.000Z",
                            ),
                    ),
                ),
            )
        val editedNoteOnly =
            FinanceCommands.updateSavingsEntry(
                legacyCrossMonth,
                "legacy:2026-03",
                "2026-04-02",
                310.0,
                "Nota corregida",
                Instant.parse("2026-04-03T10:00:00.000Z"),
            )
        assertEquals("2026-03", editedNoteOnly.finance.savingsEntries["legacy:2026-03"]?.monthId)

        // Merge entre dos dispositivos al mover de mes:
        // Caso 1: A mueve sav-1 de feb a mar mientras B añade 70 € en feb sin sincronizar.
        val devA =
            FinanceCommands.addSavingsEntry(
                added,
                "2026-02",
                "2026-02-10",
                100.0,
                "Otro feb",
                "sav-keep",
                Instant.parse("2026-02-10T10:00:00.000Z"),
            )
        val devAMoved =
            FinanceCommands.updateSavingsEntry(
                devA,
                "sav-1",
                "2026-03-05",
                150.0,
                "Movido",
                Instant.parse("2026-03-05T10:00:00.000Z"),
                movedEntryId = "sav-1-mar",
            )
        val devBAdded =
            FinanceCommands.addSavingsEntry(
                devA,
                "2026-02",
                "2026-02-22",
                70.0,
                "Extra B",
                "sav-b",
                Instant.parse("2026-02-22T10:00:00.000Z"),
            )
        val merged1 = StoreMerge.merge(devAMoved, devBAdded, LocalDate.parse("2026-03-10"), migrateSavingsToEntries = true)
        assertEquals(170.0, Finance.getMonthlySavingsAmount(merged1.finance, "2026-02"), 0.001)
        assertEquals(150.0, Finance.getMonthlySavingsAmount(merged1.finance, "2026-03"), 0.001)
        assertTrue("must not fabricate adj entry", merged1.finance.savingsEntries.keys.none { it.startsWith("adj:") })

        // Caso 2: A mueve sav-1 a mar; luego B borra sav-1-mar tras sincronizar -> no resucita como legacy.
        val devBDeleted =
            FinanceCommands.deleteSavingsEntry(
                devAMoved,
                "sav-1-mar",
                Instant.parse("2026-03-06T10:00:00.000Z"),
            )
        val merged2 = StoreMerge.merge(devBDeleted, devAMoved, LocalDate.parse("2026-03-10"), migrateSavingsToEntries = true)
        assertEquals(0.0, Finance.getMonthlySavingsAmount(merged2.finance, "2026-03"), 0.001)
        assertTrue("must not resurrect deleted moved entry", merged2.finance.savingsEntries.keys.none { it.startsWith("legacy:") })

        // En ciclo Payday (día 28): el 29 de marzo pertenece a 2026-04.
        val paydayStore = FinanceCommands.updateBudgetCycle(base, BudgetCycleAnchor.PAYDAY)
        val paydayEntry =
            FinanceCommands.addSavingsEntry(
                paydayStore,
                "2026-03",
                "2026-03-29",
                200.0,
                "Ciclo nómina",
                "sav-p",
                Instant.parse("2026-03-29T10:00:00.000Z"),
            )
        val expectedPeriod = BudgetCycles.periodIdOf("2026-03-29", BudgetCycles.resolve(paydayStore.finance))
        assertEquals(expectedPeriod, paydayEntry.finance.savingsEntries["sav-p"]?.monthId)
    }

    @Test
    fun annualSummaryUsesYtdTargetAndKeepsNegativeMonths() {
        var store = baseStore(salary = 2000.0, target = 300.0)
        store =
            FinanceCommands.addSavingsEntry(store, "2026-01", "2026-01-05", 300.0, "Ene", "s1", Instant.parse("2026-01-05T10:00:00Z"))
        store =
            FinanceCommands.addSavingsEntry(store, "2026-02", "2026-02-10", -50.0, "Retirada", "s2", Instant.parse("2026-02-10T10:00:00Z"))
        store =
            FinanceCommands.addSavingsEntry(store, "2026-03", "2026-03-04", 350.0, "Mar", "s3", Instant.parse("2026-03-04T10:00:00Z"))

        val currentYear = SavingsInsights.buildAnnualSummary(store, 2026, "2026-03", AppLanguage.ES)
        assertEquals(900.0, currentYear.ytdTarget, 0.001)
        assertEquals(3600.0, currentYear.fullYearTarget, 0.001)
        assertEquals(600.0, currentYear.ytdSaved, 0.001)
        assertEquals(-50.0, currentYear.months[1].netSaved, 0.001)
        assertEquals(-350.0, currentYear.months[1].delta, 0.001)
        assertEquals(0.1, currentYear.ytdSavingsRate!!, 0.001)

        val pastYear = SavingsInsights.buildAnnualSummary(store, 2026, "2027-01", AppLanguage.ES)
        assertEquals(3600.0, pastYear.ytdTarget, 0.001)

        val futureYear = SavingsInsights.buildAnnualSummary(store, 2027, "2026-03", AppLanguage.ES)
        assertEquals(0.0, futureYear.ytdTarget, 0.001)
        assertEquals(3600.0, futureYear.fullYearTarget, 0.001)
    }

    @Test
    fun closePromptHandlesNoEntriesBelowTargetAndMetTarget() {
        val base = baseStore(salary = 2000.0, target = 450.0)
        val cycle = BudgetCycles.resolve(base.finance)

        val p0 = SavingsInsights.closePromptFor(base, "2026-03", "2026-03-30", cycle)
        assertTrue(p0 is SavingsClosePrompt.NoEntries)
        assertEquals(450.0, (p0 as SavingsClosePrompt.NoEntries).suggestedAmount, 0.001)

        val partial =
            FinanceCommands.addSavingsEntry(base, "2026-03", "2026-03-10", 100.0, null, "s1", Instant.parse("2026-03-10T10:00:00Z"))
        val p1 = SavingsInsights.closePromptFor(partial, "2026-03", "2026-03-30", cycle)
        assertTrue(p1 is SavingsClosePrompt.BelowTarget)
        assertEquals(350.0, (p1 as SavingsClosePrompt.BelowTarget).remaining, 0.001)
        assertEquals(350.0, p1.suggestedAmount, 0.001)

        val met =
            FinanceCommands.addSavingsEntry(partial, "2026-03", "2026-03-20", 350.0, null, "s2", Instant.parse("2026-03-20T10:00:00Z"))
        val p2 = SavingsInsights.closePromptFor(met, "2026-03", "2026-03-30", cycle)
        assertEquals(SavingsClosePrompt.None, p2)

        // Con retirada neta (-50 €) existen apuntes activos: BelowTarget, no NoEntries.
        val netNegative =
            FinanceCommands.addSavingsEntry(base, "2026-03", "2026-03-10", -50.0, "Retirada", "s-neg", Instant.parse("2026-03-10T10:00:00Z"))
        val pNeg = SavingsInsights.closePromptFor(netNegative, "2026-03", "2026-03-30", cycle)
        assertTrue(pNeg is SavingsClosePrompt.BelowTarget)
        assertEquals(500.0, (pNeg as SavingsClosePrompt.BelowTarget).remaining, 0.001)
    }

    @Test
    fun vaultSummaryAggregatesSavingsAccountsCoverageAndReconciliationHint() {
        var store = baseStore(salary = 2000.0, target = 450.0, templates = listOf(rentTemplate.copy(amount = 1000.0)))
        store = AccountCommands.addAccount(store, "Remunerada", BalanceAccountRole.SAVINGS, Instant.parse("2026-01-01T00:00:00Z"), "acc-1")
        store = AccountCommands.addAccount(store, "Colchón", BalanceAccountRole.SAVINGS, Instant.parse("2026-01-01T00:00:00Z"), "acc-2")
        store = AccountCommands.addAccount(store, "Gastos", BalanceAccountRole.SPENDING, Instant.parse("2026-01-01T00:00:00Z"), "acc-3")

        store = AccountCommands.recordBalance(store, "acc-1", "2026-02-28", 4000.0, Instant.parse("2026-02-28T10:00:00Z"))
        store = AccountCommands.recordBalance(store, "acc-1", "2026-03-20", 4380.0, Instant.parse("2026-03-20T10:00:00Z"))
        store = AccountCommands.recordBalance(store, "acc-2", "2026-02-28", 1120.0, Instant.parse("2026-02-28T10:00:00Z"))
        store = AccountCommands.recordBalance(store, "acc-2", "2026-03-20", 1120.0, Instant.parse("2026-03-20T10:00:00Z"))
        store = AccountCommands.recordBalance(store, "acc-3", "2026-03-20", 500.0, Instant.parse("2026-03-20T10:00:00Z"))

        store =
            FinanceCommands.addSavingsEntry(store, "2026-03", "2026-03-05", 400.0, "Traspaso", "s1", Instant.parse("2026-03-05T10:00:00Z"))

        val cycle = BudgetCycles.resolve(store.finance)
        val vault = SavingsInsights.buildVaultSummary(store, "2026-03", cycle, AppLanguage.ES)
        assertEquals(2, vault.accounts.size)
        assertTrue("otherAccounts must include primary and spending", vault.otherAccounts.size >= 2)
        assertEquals(5500.0, vault.totalBalance!!, 0.001)
        assertEquals("2026-03-20", vault.latestDate)
        assertEquals(380.0, vault.totalDelta!!, 0.001)
        assertEquals(5.5, vault.monthsOfFixedExpensesCovered!!, 0.001)

        assertNotNull(vault.reconciliationHint)
        val hint = vault.reconciliationHint!!
        assertEquals(380.0, hint.accountDelta, 0.001)
        assertEquals(400.0, hint.loggedNet, 0.001)
        assertEquals(-20.0, hint.diff, 0.001)
        assertEquals("2026-03-20", hint.windowEnd)

        // Aplicar el ajuste con `hint.windowEnd` (incluso cuando hoy es posterior, ej. 27 mar) cierra la diferencia.
        val reconciled =
            FinanceCommands.addSavingsEntry(
                store = store,
                monthId = "2026-03",
                date = hint.windowEnd,
                amount = hint.diff,
                note = "Ajuste de saldo",
                id = "sav-rec",
                now = Instant.parse("2026-03-27T10:00:00Z"),
            )
        assertNull(SavingsInsights.buildVaultSummary(reconciled, "2026-03", cycle, AppLanguage.ES).reconciliationHint)

        // N2: si `primary` tiene rol SAVINGS, no debe duplicarse en `otherAccounts`.
        val primaryAsSavings =
            baseStore().copy(
                finance =
                baseStore().finance.copy(
                    balanceAccounts =
                    mapOf(
                        "primary" to
                            BalanceAccount(
                                name = "Mi hucha",
                                role = BalanceAccountRole.SAVINGS,
                                order = 0,
                                createdAt = "2026-01-01T00:00:00Z",
                                updatedAt = "2026-01-01T00:00:00Z",
                            ),
                    ),
                ),
            )
        val primaryVault = SavingsInsights.buildVaultSummary(primaryAsSavings, "2026-03", cycle, AppLanguage.ES)
        assertEquals(listOf("primary"), primaryVault.accounts.map { it.account.id })
        assertTrue(primaryVault.otherAccounts.none { it.account.id == "primary" })

        // Sin falsos positivos: saldo antiguo (31 ene -> 20 mar = +400) con 200 € en feb + 200 € en mar cuadra.
        var multiMonth = baseStore(salary = 2000.0, target = 450.0)
        multiMonth = AccountCommands.addAccount(multiMonth, "Ahorro", BalanceAccountRole.SAVINGS, Instant.parse("2026-01-01T00:00:00Z"), "a1")
        multiMonth = AccountCommands.recordBalance(multiMonth, "a1", "2026-01-31", 1000.0, Instant.parse("2026-01-31T10:00:00Z"))
        multiMonth = AccountCommands.recordBalance(multiMonth, "a1", "2026-03-20", 1400.0, Instant.parse("2026-03-20T10:00:00Z"))
        multiMonth = FinanceCommands.addSavingsEntry(multiMonth, "2026-02", "2026-02-10", 200.0, null, "sf", Instant.parse("2026-02-10T10:00:00Z"))
        multiMonth = FinanceCommands.addSavingsEntry(multiMonth, "2026-03", "2026-03-10", 200.0, null, "sm", Instant.parse("2026-03-10T10:00:00Z"))
        assertNull(SavingsInsights.buildVaultSummary(multiMonth, "2026-03", cycle, AppLanguage.ES).reconciliationHint)

        // Sin falsos positivos: apunte posterior al último saldo del mes (saldo 3 mar, apunte 5 mar).
        var afterBalance = baseStore(salary = 2000.0, target = 450.0)
        afterBalance = AccountCommands.addAccount(afterBalance, "Ahorro", BalanceAccountRole.SAVINGS, Instant.parse("2026-01-01T00:00:00Z"), "a1")
        afterBalance = AccountCommands.recordBalance(afterBalance, "a1", "2026-02-28", 1000.0, Instant.parse("2026-02-28T10:00:00Z"))
        afterBalance = AccountCommands.recordBalance(afterBalance, "a1", "2026-03-03", 1000.0, Instant.parse("2026-03-03T10:00:00Z"))
        afterBalance = FinanceCommands.addSavingsEntry(afterBalance, "2026-03", "2026-03-05", 200.0, null, "s5", Instant.parse("2026-03-05T10:00:00Z"))
        assertNull(SavingsInsights.buildVaultSummary(afterBalance, "2026-03", cycle, AppLanguage.ES).reconciliationHint)

        // Sin falsos positivos: cuenta nueva sin saldo base.
        var noBaseline = AccountCommands.addAccount(afterBalance, "Nueva", BalanceAccountRole.SAVINGS, Instant.parse("2026-03-01T00:00:00Z"), "a2")
        noBaseline = AccountCommands.recordBalance(noBaseline, "a2", "2026-03-03", 500.0, Instant.parse("2026-03-03T10:00:00Z"))
        assertNull(SavingsInsights.buildVaultSummary(noBaseline, "2026-03", cycle, AppLanguage.ES).reconciliationHint)
    }
}
