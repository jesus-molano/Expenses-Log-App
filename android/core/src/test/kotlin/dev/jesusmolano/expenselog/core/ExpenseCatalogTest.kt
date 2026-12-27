package dev.jesusmolano.expenselog.core

import dev.jesusmolano.expenselog.core.commands.SeriesAmountScope
import dev.jesusmolano.expenselog.core.commands.SeriesCommands
import dev.jesusmolano.expenselog.core.domain.BudgetCycles
import dev.jesusmolano.expenselog.core.domain.CatalogSegment
import dev.jesusmolano.expenselog.core.domain.ExpenseCatalogBuilder
import dev.jesusmolano.expenselog.core.domain.Finance
import dev.jesusmolano.expenselog.core.domain.Overrides
import dev.jesusmolano.expenselog.core.domain.PlanInsights
import dev.jesusmolano.expenselog.core.domain.Recurrence
import dev.jesusmolano.expenselog.core.domain.ScheduleSpec
import dev.jesusmolano.expenselog.core.model.AppLanguage
import dev.jesusmolano.expenselog.core.model.CategoryTone
import dev.jesusmolano.expenselog.core.model.CustomRecurrenceUnit
import dev.jesusmolano.expenselog.core.model.ExpenseAmountChange
import dev.jesusmolano.expenselog.core.model.ExpenseCategory
import dev.jesusmolano.expenselog.core.model.ExpenseOccurrenceOverride
import dev.jesusmolano.expenselog.core.model.ExpenseOccurrenceRecord
import dev.jesusmolano.expenselog.core.model.ExpensePause
import dev.jesusmolano.expenselog.core.model.ExpenseStore
import dev.jesusmolano.expenselog.core.model.ExpenseTemplate
import dev.jesusmolano.expenselog.core.model.FinanceStore
import dev.jesusmolano.expenselog.core.model.MonthClosure
import dev.jesusmolano.expenselog.core.model.OccurrenceStatus
import dev.jesusmolano.expenselog.core.model.RecurrenceFrequency
import dev.jesusmolano.expenselog.core.model.RecurrenceRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class ExpenseCatalogTest {
    private val catSubs = ExpenseCategory("cat-subs", "user-1", "Suscripciones", "Subscriptions", CategoryTone.VIOLET)
    private val catHealth = ExpenseCategory("cat-health", "user-1", "Salud", "Health", CategoryTone.GREEN)
    private val catHome = ExpenseCategory("cat-home", "user-1", "Casa", "Home", CategoryTone.BLUE)

    private fun tpl(
        id: String,
        name: String,
        amount: Double,
        categoryId: String = "cat-subs",
        startDate: String = "2025-01-01",
        endDate: String? = null,
        dueDay: Int = 10,
        recurrence: RecurrenceRule = RecurrenceRule(RecurrenceFrequency.MONTHLY),
        amountChanges: List<ExpenseAmountChange>? = null,
        pauses: List<ExpensePause>? = null,
        active: Boolean = true,
        notes: String? = null,
        commitmentEndDate: String? = null,
    ) = ExpenseTemplate(
        id = id,
        userId = "user-1",
        name = name,
        description = "",
        amount = amount,
        currency = "EUR",
        categoryId = categoryId,
        startDate = startDate,
        endDate = endDate,
        dueDay = dueDay,
        recurrence = recurrence,
        amountChanges = amountChanges,
        pauses = pauses,
        active = active,
        createdAt = "2025-01-01T08:00:00.000Z",
        updatedAt = "2025-01-01T08:00:00.000Z",
        notes = notes,
        commitmentEndDate = commitmentEndDate,
    )

    @Test
    fun updateSeriesOverridesActiveAmountChangeAndKeepsFutureAndPaidAmounts() {
        val today = LocalDate.parse("2026-10-15")
        val template =
            tpl(
                id = "exp-net",
                name = "Netflix",
                amount = 10.0,
                dueDay = 10,
                amountChanges =
                listOf(
                    ExpenseAmountChange("2026-06-01", 12.99),
                    ExpenseAmountChange("2026-12-01", 17.99),
                ),
            )
        val paidOct =
            ExpenseOccurrenceOverride(
                id = Overrides.overrideIdFor("exp-net", "2026-10-10"),
                userId = "user-1",
                templateId = "exp-net",
                occurrenceDate = "2026-10-10",
                status = OccurrenceStatus.PAID,
                amountPaid = 12.99,
                paidAt = "2026-10-10T09:00:00.000Z",
                updatedAt = "2026-10-10T09:00:00.000Z",
                statusUpdatedAt = "2026-10-10T09:00:00.000Z",
            )
        val store = ExpenseStore(templates = listOf(template), overrides = listOf(paidOct))

        val updated =
            SeriesCommands.updateSeries(
                store = store,
                templateId = "exp-net",
                amountScope = SeriesAmountScope.CURRENT,
                nextAmount = 14.99,
                today = today,
            ) { prev -> prev.copy(notes = "Plan estándar") }

        val afterTpl = updated.templates.first { it.id == "exp-net" }
        assertEquals(14.99, afterTpl.amount, 0.001)
        assertEquals("Plan estándar", afterTpl.notes)
        assertEquals(listOf(ExpenseAmountChange("2026-12-01", 17.99)), afterTpl.amountChanges)
        assertEquals(12.99, Recurrence.templateAmountOn(afterTpl, "2026-10-10").let { updated.overrides.first().amount ?: it }, 0.001)
        assertEquals(14.99, Recurrence.templateAmountOn(afterTpl, "2026-11-10"), 0.001)
        assertEquals(17.99, Recurrence.templateAmountOn(afterTpl, "2026-12-10"), 0.001)
    }

    @Test
    fun dailyRecurrenceSpansOverThreeYearsWithoutStoppingAt1000Days() {
        val spec =
            ScheduleSpec(
                startDate = "2023-01-01",
                dueDay = 1,
                recurrence = RecurrenceRule(RecurrenceFrequency.CUSTOM, interval = 1, unit = CustomRecurrenceUnit.DAY),
            )
        val dates = Recurrence.generateTemplateDates(spec, "2026-04-15", "2026-05-05")
        assertEquals(21, dates.size)
        assertEquals("2026-04-15", dates.first())
        assertEquals("2026-05-05", dates.last())
        assertTrue(dates.all { it >= "2026-04-15" && it <= "2026-05-05" })
    }

    @Test
    fun findOccurrenceResolvesDynamicMovedClosedRecordAndOldOneOff() {
        val monthly = tpl(id = "exp-fibra", name = "Fibra", amount = 45.0, dueDay = 10)
        val oldOneOff =
            tpl(
                id = "exp-laptop",
                name = "Portátil",
                amount = 999.0,
                startDate = "2023-03-14",
                dueDay = 14,
                recurrence = RecurrenceRule(RecurrenceFrequency.ONCE),
            )
        val movedOvr =
            ExpenseOccurrenceOverride(
                id = Overrides.overrideIdFor("exp-fibra", "2026-10-10"),
                userId = "user-1",
                templateId = "exp-fibra",
                occurrenceDate = "2026-10-10",
                dueDate = "2026-11-02",
                status = OccurrenceStatus.DUE,
            )
        val closedMovedRecord =
            ExpenseOccurrenceRecord(
                id = "record:exp-fibra:2026-08-10",
                userId = "user-1",
                templateId = "exp-fibra",
                occurrenceDate = "2026-08-10",
                monthId = "2026-09",
                dueDate = "2026-09-02",
                name = "Fibra",
                description = "",
                plannedAmount = 42.0,
                categoryId = "cat-subs",
                categoryName = "Suscripciones",
                status = OccurrenceStatus.PAID,
                paidAt = "2026-09-02T10:00:00.000Z",
                amountPaid = 42.0,
                createdAt = "2026-08-10T08:00:00.000Z",
                updatedAt = "2026-09-02T10:00:00.000Z",
            )
        val store =
            ExpenseStore(
                templates = listOf(monthly, oldOneOff),
                overrides = listOf(movedOvr),
                occurrenceRecords = listOf(closedMovedRecord),
            )

        val dynamicMoved = Finance.findOccurrence(store, "exp-fibra", "2026-10-10")
        assertNotNull(dynamicMoved)
        assertEquals("2026-11-02", dynamicMoved!!.dueDate)

        val closedFound = Finance.findOccurrence(store, "exp-fibra", "2026-08-10")
        assertNotNull(closedFound)
        assertEquals("2026-09-02", closedFound!!.dueDate)
        assertEquals(42.0, closedFound.record!!.amountPaid!!, 0.001)

        val oneOffFound = Finance.findOccurrence(store, "exp-laptop", "2023-03-14")
        assertNotNull(oneOffFound)
        assertEquals("Portátil", oneOffFound!!.template.name)

        assertNull(Finance.findOccurrence(store, "missing", "2026-10-10"))
    }

    @Test
    fun monthSummaryExcludesOneOffsEvenWhenPreviousMonthUsesRecords() {
        val recurring = tpl(id = "exp-net", name = "Netflix", amount = 15.0, dueDay = 5)
        val oneOff =
            tpl(
                id = "exp-tv",
                name = "Televisor",
                amount = 600.0,
                startDate = "2026-10-12",
                dueDay = 12,
                recurrence = RecurrenceRule(RecurrenceFrequency.ONCE),
            )
        val prevRecurringRecord =
            ExpenseOccurrenceRecord(
                id = "record:exp-net:2026-09-05",
                userId = "user-1",
                templateId = "exp-net",
                occurrenceDate = "2026-09-05",
                monthId = "2026-09",
                dueDate = "2026-09-05",
                name = "Netflix",
                description = "",
                plannedAmount = 12.0,
                categoryId = "cat-subs",
                categoryName = "Suscripciones",
                status = OccurrenceStatus.PAID,
                amountPaid = 12.0,
                createdAt = "2026-09-05T08:00:00.000Z",
                updatedAt = "2026-09-05T08:00:00.000Z",
            )
        val store =
            ExpenseStore(
                templates = listOf(recurring, oneOff),
                occurrenceRecords = listOf(prevRecurringRecord),
                finance =
                FinanceStore(
                    monthClosures =
                    mapOf("2026-09" to MonthClosure("2026-10-01T00:00:00.000Z", "2026-10-01T00:00:00.000Z")),
                ),
            )

        val withOneOff = PlanInsights.buildMonthSummary(store, "2026-10", "2026-10-15", excludeOneOffChanges = false)
        assertTrue(withOneOff.changes.any { it.templateId == "exp-tv" })

        val withoutOneOff = PlanInsights.buildMonthSummary(store, "2026-10", "2026-10-15", excludeOneOffChanges = true)
        assertEquals(listOf("exp-net"), withoutOneOff.changes.map { it.templateId })
        assertEquals(3.0, withoutOneOff.changes.first().delta, 0.001)
    }

    @Test
    fun catalogSplitsSegmentsSumsMultiCategoryAnnualTotalAndSearchesAccentInsensitively() {
        val today = "2026-10-15"
        val activeMonthId = "2026-10"
        val rent =
            tpl(
                id = "exp-rent",
                name = "Alquiler",
                amount = 700.0,
                categoryId = "cat-home",
                dueDay = 1,
                amountChanges = listOf(ExpenseAmountChange("2026-08-01", 750.0)),
            )
        val pausedOpen =
            tpl(
                id = "exp-gym",
                name = "Gimnasio",
                amount = 35.0,
                categoryId = "cat-health",
                dueDay = 5,
                pauses = listOf(ExpensePause("2026-10-01", null)),
            )
        val pausedBounded =
            tpl(
                id = "exp-yoga",
                name = "Yoga",
                amount = 40.0,
                categoryId = "cat-health",
                dueDay = 5,
                pauses = listOf(ExpensePause("2026-10-01", "2026-12-31")),
            )
        val endingSoon =
            tpl(
                id = "exp-net",
                name = "Netflix",
                amount = 15.0,
                categoryId = "cat-subs",
                dueDay = 20,
                endDate = "2026-11-30",
                commitmentEndDate = "2026-10-25",
            )
        val endedPast =
            tpl(
                id = "exp-old",
                name = "Revista antigua",
                amount = 9.0,
                categoryId = "cat-subs",
                startDate = "2026-08-01",
                dueDay = 10,
                endDate = "2026-08-31",
            )
        val endedPastPaid =
            ExpenseOccurrenceOverride(
                id = Overrides.overrideIdFor("exp-old", "2026-08-10"),
                userId = "user-1",
                templateId = "exp-old",
                occurrenceDate = "2026-08-10",
                status = OccurrenceStatus.PAID,
                amountPaid = 9.0,
                paidAt = "2026-08-10T09:00:00.000Z",
            )
        val endedWithOverdue =
            tpl(
                id = "exp-overdue-end",
                name = "Academia",
                amount = 60.0,
                categoryId = "cat-health",
                startDate = "2026-10-01",
                dueDay = 5,
                endDate = "2026-10-06",
            )
        val paidOneOff =
            tpl(
                id = "exp-optica",
                name = "Óptica gafas",
                amount = 180.0,
                categoryId = "cat-health",
                startDate = "2026-02-14",
                dueDay = 14,
                recurrence = RecurrenceRule(RecurrenceFrequency.ONCE),
                notes = "Lentillas de reserva",
            )
        val unpaidOneOff2025 =
            tpl(
                id = "exp-dentist",
                name = "Dentista",
                amount = 90.0,
                categoryId = "cat-health",
                startDate = "2025-11-04",
                dueDay = 4,
                recurrence = RecurrenceRule(RecurrenceFrequency.ONCE),
            )
        val zeta = tpl(id = "exp-z", name = "Zoo anual", amount = 60.0, categoryId = "cat-subs", dueDay = 15, startDate = "2025-11-15", recurrence = RecurrenceRule(RecurrenceFrequency.YEARLY, annualMonth = 11))
        val opticsPaid =
            ExpenseOccurrenceOverride(
                id = Overrides.overrideIdFor("exp-optica", "2026-02-14"),
                userId = "user-1",
                templateId = "exp-optica",
                occurrenceDate = "2026-02-14",
                status = OccurrenceStatus.PAID,
                amountPaid = 195.0,
                paidAt = "2026-02-14T10:00:00.000Z",
            )
        // One rent occurrence moved to a different category to verify cross-category annual sum.
        val rentCatChange =
            ExpenseOccurrenceOverride(
                id = Overrides.overrideIdFor("exp-rent", "2026-11-01"),
                userId = "user-1",
                templateId = "exp-rent",
                occurrenceDate = "2026-11-01",
                categoryId = "cat-subs",
                status = OccurrenceStatus.DUE,
            )
        val store =
            ExpenseStore(
                categories = listOf(catSubs, catHealth, catHome),
                templates = listOf(rent, pausedOpen, pausedBounded, endingSoon, endedPast, endedWithOverdue, paidOneOff, unpaidOneOff2025, zeta),
                overrides = listOf(opticsPaid, rentCatChange, endedPastPaid),
            )
        val cycle = BudgetCycles.resolve(store.finance)
        val catalog = ExpenseCatalogBuilder.build(store, activeMonthId, today, cycle, AppLanguage.ES)
        val all = ExpenseCatalogBuilder.filter(catalog)

        // Exact KPI parity even when a single occurrence switched category.
        val costs = PlanInsights.buildRecurringCostInsights(store, activeMonthId, cycle, AppLanguage.ES)
        assertEquals(costs.annualTotal, catalog.summary.fixedAnnualTotal, 0.001)
        assertEquals(costs.monthlyAverage, catalog.summary.fixedMonthlyAverage, 0.001)

        // Rent reflects active amountChange.
        val rentItem = all.fixed.first { it.template.id == "exp-rent" }
        assertEquals(750.0, rentItem.effectiveAmount, 0.001)

        // Paused items sit after active fixed items; bounded pause sorts before open pause.
        assertEquals("exp-rent", all.fixed.first().template.id)
        assertTrue(all.fixed.takeLast(2).all { it.isPaused })
        assertEquals("exp-yoga", all.fixed[all.fixed.size - 2].template.id)
        assertEquals("exp-gym", all.fixed.last().template.id)
        assertEquals("2027-01-05", all.fixed[all.fixed.size - 2].pauseResumesOn)
        assertNull(all.fixed.last().pauseResumesOn)

        // Past endDate with no overdue -> FINISHED; future endDate or overdue endDate -> FIXED.
        assertEquals(listOf("exp-old"), all.finished.map { it.template.id })
        assertTrue(all.fixed.any { it.template.id == "exp-net" })
        assertTrue(all.fixed.any { it.template.id == "exp-overdue-end" && it.overdueDueDate == "2026-10-05" })
        assertEquals(1, all.summary.endingCommitmentsCount)

        // Unpaid one-off remains in ONE_OFF; groups by year descending with paid amount.
        assertEquals(listOf("exp-optica", "exp-dentist"), all.oneOffs.map { it.template.id })
        val groups = ExpenseCatalogBuilder.groupOneOffsByYear(all.oneOffs)
        assertEquals(listOf(2026, 2025), groups.map { it.year })
        assertEquals(195.0, groups[0].total, 0.001)
        assertEquals(90.0, groups[1].total, 0.001)
        assertEquals(CatalogSegment.ONE_OFF, all.oneOffs.first { it.template.id == "exp-dentist" }.segment)

        // Accent-insensitive search across notes and category names.
        val foundOptica = ExpenseCatalogBuilder.filter(catalog, query = "optica")
        assertTrue(foundOptica.isSearching)
        assertEquals(listOf("exp-optica"), foundOptica.oneOffs.map { it.template.id })

        val foundByNote = ExpenseCatalogBuilder.filter(catalog, query = "lentillas")
        assertEquals(listOf("exp-optica"), foundByNote.oneOffs.map { it.template.id })

        val foundByCategory = ExpenseCatalogBuilder.filter(catalog, query = "salud")
        assertTrue(foundByCategory.fixed.any { it.template.id == "exp-gym" })
        assertTrue(foundByCategory.oneOffs.any { it.template.id == "exp-dentist" })
        assertTrue(foundByCategory.finished.isEmpty())

        // Accent-insensitive alphabetical tie-breaking.
        val sortedAlpha = ExpenseCatalogBuilder.sortFixed(
            listOf(
                all.oneOffs.first { it.template.id == "exp-optica" }.copy(segment = CatalogSegment.FIXED, annualCost = 60.0, effectiveAmount = 60.0),
                all.fixed.first { it.template.id == "exp-z" }.copy(annualCost = 60.0, effectiveAmount = 60.0),
            ),
        )
        assertEquals(listOf("exp-optica", "exp-z"), sortedAlpha.map { it.template.id })
    }

    @Test
    fun reviewRegressionsCoveredPausedEndedConvertedOneOffsMidPeriodEndFastForwardAndNextScope() {
        val today = "2026-10-15"

        // I1: paused one-off stays ONE_OFF with isPaused=true; ended-before-start one-off moves to FINISHED.
        val pausedOneOff =
            tpl(
                id = "exp-once-paused",
                name = "Viaje futuro",
                amount = 200.0,
                startDate = "2026-11-20",
                dueDay = 20,
                recurrence = RecurrenceRule(RecurrenceFrequency.ONCE),
                pauses = listOf(ExpensePause("2026-10-15", null)),
            )
        val endedOneOff =
            tpl(
                id = "exp-once-ended",
                name = "Concierto cancelado",
                amount = 80.0,
                startDate = "2026-11-20",
                dueDay = 20,
                recurrence = RecurrenceRule(RecurrenceFrequency.ONCE),
                endDate = "2026-10-15",
            )
        // I2: converted ONCE with an unrelated override on another date must NOT inherit that override.
        val convertedOnce =
            tpl(
                id = "exp-converted",
                name = "Dominio",
                amount = 15.0,
                startDate = "2026-10-20",
                dueDay = 20,
                recurrence = RecurrenceRule(RecurrenceFrequency.ONCE),
            )
        val otherDatePaidOvr =
            ExpenseOccurrenceOverride(
                id = Overrides.overrideIdFor("exp-converted", "2026-11-20"),
                userId = "user-1",
                templateId = "exp-converted",
                occurrenceDate = "2026-11-20",
                status = OccurrenceStatus.PAID,
                amountPaid = 99.0,
            )
        // I3: series paid earlier in active month and ended mid-month still matches KPI annualTotal.
        val midMonthEnded =
            tpl(
                id = "exp-mid-end",
                name = "Streaming corto",
                amount = 20.0,
                categoryId = "cat-subs",
                startDate = "2026-10-01",
                dueDay = 10,
                endDate = "2026-10-14",
            )
        val midMonthPaid =
            ExpenseOccurrenceOverride(
                id = Overrides.overrideIdFor("exp-mid-end", "2026-10-10"),
                userId = "user-1",
                templateId = "exp-mid-end",
                occurrenceDate = "2026-10-10",
                status = OccurrenceStatus.PAID,
                amountPaid = 20.0,
            )
        // M2: recategorized one-off keeps categoryId, categoryName and searchText in sync.
        val recatOneOff =
            tpl(
                id = "exp-recat",
                name = "Revisión",
                amount = 50.0,
                categoryId = "cat-subs",
                startDate = "2026-09-12",
                dueDay = 12,
                recurrence = RecurrenceRule(RecurrenceFrequency.ONCE),
            )
        val recatOvr =
            ExpenseOccurrenceOverride(
                id = Overrides.overrideIdFor("exp-recat", "2026-09-12"),
                userId = "user-1",
                templateId = "exp-recat",
                occurrenceDate = "2026-09-12",
                categoryId = "cat-health",
                status = OccurrenceStatus.PAID,
                amountPaid = 50.0,
            )

        val store =
            ExpenseStore(
                categories = listOf(catSubs, catHealth, catHome),
                templates = listOf(pausedOneOff, endedOneOff, convertedOnce, midMonthEnded, recatOneOff),
                overrides = listOf(otherDatePaidOvr, midMonthPaid, recatOvr),
            )
        val cycle = BudgetCycles.resolve(store.finance)
        val catalog = ExpenseCatalogBuilder.build(store, "2026-10", today, cycle, AppLanguage.ES)
        val all = ExpenseCatalogBuilder.filter(catalog)

        val pausedItem = all.oneOffs.first { it.template.id == "exp-once-paused" }
        assertTrue(pausedItem.isPaused)
        assertNull(pausedItem.overdueDueDate)
        assertTrue(all.finished.any { it.template.id == "exp-once-ended" })

        val convertedItem = all.oneOffs.first { it.template.id == "exp-converted" }
        assertEquals(OccurrenceStatus.DUE, convertedItem.oneOffStatus)
        assertNull(convertedItem.oneOffPaidAmount)
        assertEquals(15.0, convertedItem.effectiveAmount, 0.001)

        val costs = PlanInsights.buildRecurringCostInsights(store, "2026-10", cycle, AppLanguage.ES)
        assertEquals(20.0, costs.annualTotal, 0.001)
        assertEquals(costs.annualTotal, catalog.summary.fixedAnnualTotal, 0.001)
        assertEquals(20.0, all.finished.first { it.template.id == "exp-mid-end" }.annualCost, 0.001)

        val recatItem = all.oneOffs.first { it.template.id == "exp-recat" }
        assertEquals("cat-health", recatItem.categoryId)
        assertEquals("Salud", recatItem.categoryName)
        assertTrue(ExpenseCatalogBuilder.filter(catalog, query = "salud").oneOffs.any { it.template.id == "exp-recat" })
        assertTrue(ExpenseCatalogBuilder.filter(catalog, query = "suscripciones").oneOffs.none { it.template.id == "exp-recat" })

        // M5: findOccurrence returns null on mismatched date for ONCE.
        assertNull(Finance.findOccurrence(store, "exp-converted", "2026-11-20"))

        // Recurrence fast-forward preserves phase and dueDay=31 clamping across interval > 1 units.
        val biweekly =
            Recurrence.generateTemplateDates(
                ScheduleSpec("2022-01-01", null, 1, RecurrenceRule(RecurrenceFrequency.CUSTOM, interval = 2, unit = CustomRecurrenceUnit.WEEK)),
                "2026-01-01",
                "2026-02-01",
            )
        // 2022-01-01 -> 2026-01-01 is 1461 days (2024 leap year); 1461 % 14 = 5 -> first hit is Jan 10.
        assertEquals(listOf("2026-01-10", "2026-01-24"), biweekly)

        val bimonthly31 =
            Recurrence.generateTemplateDates(
                ScheduleSpec("2022-01-31", null, 31, RecurrenceRule(RecurrenceFrequency.CUSTOM, interval = 2, unit = CustomRecurrenceUnit.MONTH)),
                "2026-01-01",
                "2026-05-31",
            )
        assertEquals(listOf("2026-01-31", "2026-03-31", "2026-05-31"), bimonthly31)

        val quarterly =
            Recurrence.generateTemplateDates(
                ScheduleSpec("2020-02-29", null, 31, RecurrenceRule(RecurrenceFrequency.QUARTERLY, interval = 1)),
                "2026-01-01",
                "2026-06-30",
            )
        assertEquals(listOf("2026-02-28", "2026-05-31"), quarterly)

        val biennal =
            Recurrence.generateTemplateDates(
                ScheduleSpec("2020-04-30", null, 31, RecurrenceRule(RecurrenceFrequency.CUSTOM, interval = 2, unit = CustomRecurrenceUnit.YEAR)),
                "2025-01-01",
                "2028-12-31",
            )
        assertEquals(listOf("2026-04-30", "2028-04-30"), biennal)

        // SeriesCommands.updateSeries with NEXT scope preserves active-month price and strips overlapping active change.
        val nextScopeTpl =
            tpl(
                id = "exp-next-scope",
                name = "Seguro",
                amount = 10.0,
                dueDay = 20,
                amountChanges = listOf(ExpenseAmountChange("2026-09-01", 12.0), ExpenseAmountChange("2027-01-01", 20.0)),
            )
        val nextScopeStore = ExpenseStore(templates = listOf(nextScopeTpl))
        val updatedNext =
            SeriesCommands.updateSeries(
                store = nextScopeStore,
                templateId = "exp-next-scope",
                amountScope = SeriesAmountScope.NEXT,
                nextAmount = 15.0,
                today = LocalDate.parse("2026-10-15"),
            ) { it }
        val octOcc = Finance.occurrencesDueBetween(updatedNext, "2026-10-01", "2026-10-31").first()
        val novOcc = Finance.occurrencesDueBetween(updatedNext, "2026-11-01", "2026-11-30").first()
        val janOcc = Finance.occurrencesDueBetween(updatedNext, "2027-01-01", "2027-01-31").first()
        assertEquals(12.0, octOcc.template.amount, 0.001)
        assertEquals(15.0, novOcc.template.amount, 0.001)
        assertEquals(20.0, janOcc.template.amount, 0.001)

        // I1 residue: resuming or reactivating a past ONCE leaves it unpaused.
        val pastPausedOnce =
            tpl(
                id = "exp-once-past-paused",
                name = "Tasa",
                amount = 40.0,
                startDate = "2026-09-10",
                dueDay = 10,
                recurrence = RecurrenceRule(RecurrenceFrequency.ONCE),
                pauses = listOf(ExpensePause("2026-09-01", "2026-10-14")),
            )
        val pastEndedOnce =
            tpl(
                id = "exp-once-past-ended",
                name = "Entrada",
                amount = 25.0,
                startDate = "2026-09-20",
                dueDay = 20,
                recurrence = RecurrenceRule(RecurrenceFrequency.ONCE),
                endDate = "2026-09-15",
            )
        val recoverStore = ExpenseStore(templates = listOf(pastPausedOnce, pastEndedOnce))
        val resumedOnce = SeriesCommands.resumeSeries(recoverStore, "exp-once-past-paused", LocalDate.parse(today))
        val reactivatedOnce = SeriesCommands.reactivateSeries(resumedOnce, "exp-once-past-ended", LocalDate.parse(today))
        assertTrue(!Recurrence.isPausedOn(reactivatedOnce.templates.first { it.id == "exp-once-past-paused" }.pauses, "2026-09-10"))
        val reactivatedTpl = reactivatedOnce.templates.first { it.id == "exp-once-past-ended" }
        assertNull(reactivatedTpl.endDate)
        assertTrue(!Recurrence.isPausedOn(reactivatedTpl.pauses, "2026-09-20"))
    }
}
