package dev.jesusmolano.expenselog.core

import dev.jesusmolano.expenselog.core.commands.ExpenseCommands
import dev.jesusmolano.expenselog.core.commands.FinanceCommands
import dev.jesusmolano.expenselog.core.commands.OccurrenceEditPatch
import dev.jesusmolano.expenselog.core.domain.BudgetCycles
import dev.jesusmolano.expenselog.core.domain.BudgetMonth
import dev.jesusmolano.expenselog.core.domain.Finance
import dev.jesusmolano.expenselog.core.domain.Overrides
import dev.jesusmolano.expenselog.core.domain.Pending
import dev.jesusmolano.expenselog.core.model.AppLanguage
import dev.jesusmolano.expenselog.core.model.ExpenseOccurrenceOverride
import dev.jesusmolano.expenselog.core.model.ExpenseOccurrenceRecord
import dev.jesusmolano.expenselog.core.model.ExpenseStore
import dev.jesusmolano.expenselog.core.model.ExpenseTemplate
import dev.jesusmolano.expenselog.core.model.FinanceStore
import dev.jesusmolano.expenselog.core.model.MonthClosure
import dev.jesusmolano.expenselog.core.model.MonthlySalarySettings
import dev.jesusmolano.expenselog.core.model.MonthlySavingsContribution
import dev.jesusmolano.expenselog.core.model.OccurrenceStatus
import dev.jesusmolano.expenselog.core.model.RecurrenceFrequency
import dev.jesusmolano.expenselog.core.model.RecurrenceRule
import dev.jesusmolano.expenselog.core.store.StoreMerge
import dev.jesusmolano.expenselog.core.store.StoreNormalization
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

/**
 * Tests dedicados a las 11 correcciones de lógica y al modelo incremental `savingsEntries` de Fase 2.
 */
class Phase2LogicTest {
    private val rentTemplate =
        ExpenseTemplate(
            id = "exp-rent",
            userId = "user-1",
            name = "Alquiler",
            description = "",
            amount = 800.0,
            currency = "EUR",
            categoryId = "cat-home",
            startDate = "2026-07-01",
            dueDay = 1,
            recurrence = RecurrenceRule(RecurrenceFrequency.MONTHLY),
            active = true,
            createdAt = "2026-07-01T08:00:00.000Z",
            updatedAt = "2026-07-01T08:00:00.000Z",
        )

    private val powerTemplate =
        ExpenseTemplate(
            id = "exp-power",
            userId = "user-1",
            name = "Luz",
            description = "",
            amount = 58.0,
            currency = "EUR",
            categoryId = "cat-home",
            startDate = "2026-07-01",
            dueDay = 14,
            recurrence = RecurrenceRule(RecurrenceFrequency.MONTHLY),
            active = true,
            createdAt = "2026-07-01T08:00:00.000Z",
            updatedAt = "2026-07-01T08:00:00.000Z",
        )

    private fun baseStore(
        closures: Map<String, MonthClosure> = emptyMap(),
        overrides: List<ExpenseOccurrenceOverride> = emptyList(),
        records: List<ExpenseOccurrenceRecord> = emptyList(),
    ): ExpenseStore = ExpenseStore(
        schemaVersion = 3,
        templates = listOf(rentTemplate, powerTemplate),
        overrides = overrides,
        occurrenceRecords = records,
        finance =
        FinanceStore(
            monthClosures = closures,
            monthlySalary =
            mapOf("2026-01" to MonthlySalarySettings(amount = 1000.0, dayOfMonth = 28, updatedAt = "2026-01-01T00:00:00.000Z")),
        ),
    )

    @Test
    fun carryOverIncludesAllOpenPriorMonthsExcludesClosedAndTotalsMatch() {
        val store =
            baseStore(
                closures = mapOf("2026-07" to MonthClosure("2026-08-01T00:00:00.000Z", "2026-08-01T00:00:00.000Z")),
            )
        val today = "2026-10-15"
        val cycle = BudgetCycles.resolve(store.finance)
        val carry = BudgetMonth.selectCarryOverOccurrences(store, today, AppLanguage.ES, "2026-10", cycle, allOpenMonths = true)

        assertTrue("closed July must be excluded", carry.none { it.dueDate.startsWith("2026-07") })
        assertTrue("open August rent must carry over", carry.any { it.id == "exp-rent:2026-08-01" })
        assertTrue("open September power must carry over", carry.any { it.id == "exp-power:2026-09-14" })

        val monthOccs = Finance.occurrencesDueBetween(store, "2026-10-01", "2026-10-31", AppLanguage.ES)
        val summary = Pending.monthPendingSummary(carry + monthOccs, "2026-10", BudgetMonth.monthRange("2026-10"), includeCarryOver = true)
        assertEquals(858.0, summary.monthTotal, 0.001)
        assertEquals(1716.0, summary.overdueCarryOverTotal, 0.001)
        assertEquals(4, summary.overdueCarryOverCount)
        assertEquals(2574.0, summary.total, 0.001)
        assertEquals(6, summary.count)
    }

    @Test
    fun carryOverExcludesPreviousMonthWhenExplicitlyClosed() {
        val store =
            baseStore(
                closures = mapOf("2026-09" to MonthClosure("2026-10-01T00:00:00.000Z", "2026-10-01T00:00:00.000Z")),
            )
        val carry =
            BudgetMonth.selectCarryOverOccurrences(
                store = store,
                today = "2026-10-15",
                language = AppLanguage.ES,
                monthId = "2026-10",
                cycle = BudgetCycles.resolve(store.finance),
                allOpenMonths = true,
            )
        assertTrue("closed September must not bypass exclusion", carry.none { it.dueDate.startsWith("2026-09") })
    }

    @Test
    fun editOccurrencePartialPatchPreservesSeriesLinkAndBlocksClosedMonthMove() {
        val store = baseStore()
        val octPower =
            Finance
                .occurrencesDueBetween(store, "2026-10-01", "2026-10-31", AppLanguage.ES)
                .first { it.template.id == "exp-power" }

        // Mover solo la fecha dejando nombre/importe/categoría iguales a la serie.
        val moved =
            ExpenseCommands.editOccurrence(
                store = store,
                occurrence = octPower,
                patch =
                OccurrenceEditPatch(
                    dueDate = "2026-10-20",
                    name = "Luz",
                    amount = 58.0,
                    categoryId = "cat-home",
                ),
                today = "2026-10-15",
                now = Instant.parse("2026-10-15T10:00:00.000Z"),
            )
        val ovr = moved.overrides.first { it.templateId == "exp-power" && it.occurrenceDate == "2026-10-14" }
        assertEquals("2026-10-20", ovr.dueDate)
        assertNull("name matching series must stay null", ovr.name)
        assertNull("amount matching series must stay null", ovr.amount)
        assertNull("categoryId matching series must stay null", ovr.categoryId)

        // Un cambio posterior en la serie se propaga al cobro movido.
        val repriced =
            ExpenseCommands.updateTemplate(moved, "exp-power", LocalDate.parse("2026-10-15")) {
                it.copy(name = "Luz Iberdrola", amount = 65.0)
            }
        val afterUpdate =
            Finance
                .occurrencesDueBetween(repriced, "2026-10-01", "2026-10-31", AppLanguage.ES)
                .first { it.template.id == "exp-power" }
        assertEquals("Luz Iberdrola", afterUpdate.template.name)
        assertEquals(65.0, afterUpdate.template.amount, 0.001)
        assertEquals("2026-10-20", afterUpdate.dueDate)

        // Mover a un mes cerrado (septiembre) se ignora.
        val blocked =
            ExpenseCommands.editOccurrence(
                store = moved,
                occurrence = afterUpdate,
                patch = OccurrenceEditPatch(dueDate = "2026-09-20"),
                today = "2026-10-15",
                now = Instant.parse("2026-10-15T10:05:00.000Z"),
            )
        val stillOct =
            Finance
                .occurrencesDueBetween(blocked, "2026-10-01", "2026-10-31", AppLanguage.ES)
                .first { it.template.id == "exp-power" }
        assertEquals("2026-10-20", stillOct.dueDate)
    }

    @Test
    fun skippedOccurrencesAreListedForRestore() {
        val store = baseStore()
        val octPower =
            Finance
                .occurrencesDueBetween(store, "2026-10-01", "2026-10-31", AppLanguage.ES)
                .first { it.template.id == "exp-power" }
        val skippedStore = ExpenseCommands.skipOccurrence(store, octPower, "2026-10-15T09:00:00.000Z")
        val skipped = BudgetMonth.selectSkippedOccurrences(skippedStore, "2026-10")
        assertEquals(listOf("exp-power:2026-10-14"), skipped.map { it.id })
    }

    @Test
    fun undoSnapshotRestoresPriorStateWithNewerTimestampAndClearsDeletedIds() {
        val initialOvr =
            ExpenseOccurrenceOverride(
                id = Overrides.overrideIdFor("exp-power", "2026-10-14"),
                userId = "user-1",
                templateId = "exp-power",
                occurrenceDate = "2026-10-14",
                status = OccurrenceStatus.PAID,
                amountPaid = 61.5,
                paidAt = "2026-10-14T08:00:00.000Z",
                updatedAt = "2026-10-14T08:00:00.000Z",
                statusUpdatedAt = "2026-10-14T08:00:00.000Z",
            )
        val store = baseStore(overrides = listOf(initialOvr))
        val occ =
            Finance
                .occurrencesDueBetween(store, "2026-10-01", "2026-10-31", AppLanguage.ES)
                .first { it.template.id == "exp-power" }

        val snap = ExpenseCommands.captureUndoSnapshot(store, occ)
        val skipped = ExpenseCommands.skipOccurrence(store, occ, "2026-10-15T10:00:00.000Z")
        val skippedWithTombstone =
            skipped.copy(
                deleted = skipped.deleted.copy(overrides = skipped.deleted.overrides + initialOvr.id),
            )

        val restored = ExpenseCommands.applyUndoSnapshot(skippedWithTombstone, snap, Instant.parse("2026-10-15T10:00:05.000Z"))
        val restoredOvr = restored.overrides.first { it.templateId == "exp-power" && it.occurrenceDate == "2026-10-14" }
        assertEquals(OccurrenceStatus.PAID, restoredOvr.status)
        assertEquals(61.5, restoredOvr.amountPaid!!, 0.001)
        assertTrue("timestamp must be newer than skip", restoredOvr.updatedAt!! > "2026-10-15T10:00:00.000Z")
        assertFalse("restored override id must leave deleted.overrides", initialOvr.id in restored.deleted.overrides)

        val winning = Overrides.pickWinningOverride(skippedWithTombstone.overrides.first(), restoredOvr)
        assertEquals(OccurrenceStatus.PAID, winning.status)

        val merged = StoreMerge.merge(restored, skipped, LocalDate.parse("2026-10-15"))
        val mergedOvr = merged.overrides.firstOrNull { it.id == initialOvr.id }
        assertNotNull("merged override must survive", mergedOvr)
        assertEquals(OccurrenceStatus.PAID, mergedOvr!!.status)
    }

    @Test
    fun payOccurrenceSupportsCustomPaidAtAndEditingPaidAmountWithoutUnmarking() {
        val store = baseStore()
        val occ =
            Finance
                .occurrencesDueBetween(store, "2026-10-01", "2026-10-31", AppLanguage.ES)
                .first { it.template.id == "exp-power" }
        val paid =
            ExpenseCommands.payOccurrence(
                store = store,
                occurrence = occ,
                amountPaid = 62.4,
                paidAt = "2026-10-12",
                now = Instant.parse("2026-10-15T10:00:00.000Z"),
            )
        val paidOcc =
            Finance
                .occurrencesDueBetween(paid, "2026-10-01", "2026-10-31", AppLanguage.ES)
                .first { it.template.id == "exp-power" }
        assertEquals(OccurrenceStatus.PAID, paidOcc.status)
        assertEquals(62.4, paidOcc.override!!.amountPaid!!, 0.001)
        assertEquals("2026-10-12T12:00:00.000Z", paidOcc.override!!.paidAt)

        // Editar importe real de un cobro ya pagado conserva el estado PAID y la fecha paidAt.
        val corrected =
            ExpenseCommands.payOccurrence(
                store = paid,
                occurrence = paidOcc,
                amountPaid = 64.1,
                paidAt = null,
                now = Instant.parse("2026-10-15T11:00:00.000Z"),
            )
        val correctedOvr = corrected.overrides.first { it.templateId == "exp-power" }
        assertEquals(OccurrenceStatus.PAID, correctedOvr.status)
        assertEquals(64.1, correctedOvr.amountPaid!!, 0.001)
        assertEquals("2026-10-12T12:00:00.000Z", correctedOvr.paidAt)
    }

    @Test
    fun hasActiveTemplateReturnsFalseForOrphanRecord() {
        val orphanRecord =
            ExpenseOccurrenceRecord(
                id = "record:deleted-tpl:2026-09-01",
                userId = "user-1",
                templateId = "deleted-tpl",
                occurrenceDate = "2026-09-01",
                monthId = "2026-09",
                dueDate = "2026-09-01",
                name = "Antiguo",
                description = "",
                plannedAmount = 20.0,
                currency = "EUR",
                categoryId = "cat-home",
                categoryName = "Hogar",
                status = OccurrenceStatus.PAID,
                sortOrder = 0,
                paidAt = "2026-09-01T10:00:00.000Z",
                amountPaid = 20.0,
                source = "native",
                createdAt = "2026-09-01T10:00:00.000Z",
                updatedAt = "2026-09-01T10:00:00.000Z",
            )
        val store = baseStore(records = listOf(orphanRecord))
        val occ =
            Finance
                .occurrencesDueBetween(store, "2026-09-01", "2026-09-30", AppLanguage.ES)
                .first { it.template.id == "deleted-tpl" }
        assertFalse(ExpenseCommands.hasActiveTemplate(store, occ))
    }

    @Test
    fun rawFreeAccordingToPlanExposesDeficitAndShouldPromptSavingsOnSettledMonth() {
        val store =
            baseStore().copy(
                templates = listOf(rentTemplate.copy(amount = 1200.0)),
            )
        val plan = BudgetMonth.buildMonthPlan(store, "2026-10", "2026-10-15")
        assertEquals(0.0, plan.freeAccordingToPlan, 0.001)
        assertEquals(-200.0, plan.rawFreeAccordingToPlan, 0.001)

        assertTrue(BudgetMonth.shouldPromptSavingsOnClose(store, "2026-10"))
        val withSaving =
            FinanceCommands.addSavingsEntry(
                store,
                "2026-10",
                "2026-10-15",
                100.0,
                "Transferencia",
                "sav-1",
                Instant.parse("2026-10-15T10:00:00.000Z"),
            )
        assertFalse(BudgetMonth.shouldPromptSavingsOnClose(withSaving, "2026-10"))
    }

    @Test
    fun savingsEntriesCrudWithdrawalsTombstonesAndMigrationAreIdempotent() {
        val base = baseStore()
        val s1 =
            FinanceCommands.addSavingsEntry(
                base,
                "2026-10",
                "2026-10-05",
                300.0,
                "Nómina",
                "sav-1",
                Instant.parse("2026-10-05T09:00:00.000Z"),
            )
        val s2 =
            FinanceCommands.addSavingsEntry(
                s1,
                "2026-10",
                "2026-10-12",
                -50.0,
                "Retirada viaje",
                "sav-2",
                Instant.parse("2026-10-12T09:00:00.000Z"),
            )
        assertEquals(250.0, Finance.getMonthlySavingsAmount(s2.finance, "2026-10"), 0.001)
        assertEquals(250.0, s2.finance.monthlySavingsContributions["2026-10"]!!.amount, 0.001)

        val edited =
            FinanceCommands.updateSavingsEntry(
                s2,
                "sav-1",
                "2026-10-05",
                400.0,
                "Nómina extra",
                Instant.parse("2026-10-13T09:00:00.000Z"),
            )
        assertEquals(350.0, Finance.getMonthlySavingsAmount(edited.finance, "2026-10"), 0.001)

        val deletedOne = FinanceCommands.deleteSavingsEntry(edited, "sav-1", Instant.parse("2026-10-14T09:00:00.000Z"))
        assertNotNull(deletedOne.finance.savingsEntries["sav-1"]?.deletedAt)
        assertEquals(-50.0, Finance.getMonthlySavingsAmount(deletedOne.finance, "2026-10"), 0.001)
        assertNull("negative derived total removes contribution", deletedOne.finance.monthlySavingsContributions["2026-10"])

        val restored =
            FinanceCommands.restoreSavingsEntry(
                deletedOne,
                edited.finance.savingsEntries["sav-1"]!!,
                Instant.parse("2026-10-15T09:00:00.000Z"),
            )
        assertNull(restored.finance.savingsEntries["sav-1"]?.deletedAt)
        assertEquals(350.0, Finance.getMonthlySavingsAmount(restored.finance, "2026-10"), 0.001)

        // Migración legacy:<monthId> idempotente + ajuste adj:<monthId>:<updatedAt> desde web congelada.
        val legacyContrib =
            MonthlySavingsContribution(
                id = "saving:2026-09",
                userId = "user-1",
                monthId = "2026-09",
                amount = 200.0,
                transferredAt = "2026-09-28",
                source = "manual",
                createdAt = "2026-09-28T09:00:00.000Z",
                updatedAt = "2026-09-28T09:00:00.000Z",
            )
        val firstMig = StoreNormalization.migrateSavingsEntries(mapOf("2026-09" to legacyContrib), emptyMap())
        val secondMig = StoreNormalization.migrateSavingsEntries(mapOf("2026-09" to legacyContrib), firstMig)
        assertEquals(1, secondMig.size)
        assertTrue("legacy:2026-09" in secondMig)

        val bumpedContrib = legacyContrib.copy(amount = 275.0, updatedAt = "2026-10-02T12:00:00.000Z")
        val afterWebBump = StoreNormalization.migrateSavingsEntries(mapOf("2026-09" to bumpedContrib), secondMig)
        assertEquals(2, afterWebBump.size)
        val adjKey = "adj:2026-09:2026-10-02T12:00:00.000Z"
        assertEquals(75.0, afterWebBump[adjKey]!!.amount, 0.001)

        // Merge concurrente en dos dispositivos: suma ambos apuntes y actualiza la contribución derivada.
        val devA =
            FinanceCommands.addSavingsEntry(
                base,
                "2026-10",
                "2026-10-05",
                120.0,
                "A",
                "sav-a",
                Instant.parse("2026-10-05T10:00:00.000Z"),
            )
        val devB =
            FinanceCommands.addSavingsEntry(
                base,
                "2026-10",
                "2026-10-06",
                80.0,
                "B",
                "sav-b",
                Instant.parse("2026-10-06T10:00:00.000Z"),
            )
        val merged = StoreMerge.merge(devA, devB, LocalDate.parse("2026-10-15"), migrateSavingsToEntries = true)
        assertEquals(200.0, Finance.getMonthlySavingsAmount(merged.finance, "2026-10"), 0.001)
        assertEquals(200.0, merged.finance.monthlySavingsContributions["2026-10"]!!.amount, 0.001)
        assertEquals("2026-10-06T10:00:00.000Z", merged.finance.monthlySavingsContributions["2026-10"]!!.updatedAt)
    }

    @Test
    fun undoDeletedSeriesAllocatesFreshIdSoCloudTombstoneNeverReDeletesIt() {
        val base = baseStore()
        val snap = ExpenseCommands.captureUndoSnapshot(base, templateId = "exp-rent")
        val deleted = ExpenseCommands.deleteExpense(base, "exp-rent")
        // Simula que la lápida ya subió a Supabase antes de pulsar Deshacer.
        val cloudWithTombstone = deleted
        val undone = ExpenseCommands.applyUndoSnapshot(deleted, snap, Instant.parse("2026-10-15T10:00:04.000Z"))
        val restoredTpl = undone.templates.firstOrNull { it.name == "Alquiler" }
        assertNotNull("Alquiler must survive undo", restoredTpl)
        assertTrue("new ID must avoid cloud tombstone", restoredTpl!!.id != "exp-rent")
        assertTrue("old ID remains tombstoned", "exp-rent" in undone.deleted.templates)

        val merged = StoreMerge.merge(undone, cloudWithTombstone, LocalDate.parse("2026-10-15"))
        assertTrue("undone series must survive sync merge", merged.templates.any { it.id == restoredTpl.id })
    }
}
