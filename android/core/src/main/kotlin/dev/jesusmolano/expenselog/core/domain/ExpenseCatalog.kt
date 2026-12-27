package dev.jesusmolano.expenselog.core.domain

import dev.jesusmolano.expenselog.core.model.AppLanguage
import dev.jesusmolano.expenselog.core.model.ExpenseOccurrenceOverride
import dev.jesusmolano.expenselog.core.model.ExpenseOccurrenceRecord
import dev.jesusmolano.expenselog.core.model.ExpenseStore
import dev.jesusmolano.expenselog.core.model.ExpenseTemplate
import dev.jesusmolano.expenselog.core.model.OccurrenceStatus
import dev.jesusmolano.expenselog.core.model.RecurrenceFrequency
import dev.jesusmolano.expenselog.core.util.MoneyMath
import dev.jesusmolano.expenselog.core.util.TextFold

enum class CatalogSegment { FIXED, ONE_OFF, FINISHED }

data class CatalogItem(
    val template: ExpenseTemplate,
    val segment: CatalogSegment,
    val categoryId: String,
    val categoryName: String,
    val effectiveAmount: Double,
    val annualCost: Double,
    val monthlyAverage: Double,
    val isPaused: Boolean,
    val pauseResumesOn: String?,
    val nextDueDate: String?,
    val overdueDueDate: String?,
    val oneOffOccurrenceDate: String?,
    val oneOffDueDate: String?,
    val oneOffStatus: OccurrenceStatus?,
    val oneOffPaidAmount: Double?,
    val finishedOn: String?,
    val commitment: CommitmentStatus?,
    val sortNameFolded: String,
    val searchText: String,
)

data class CatalogSummary(
    val fixedActiveCount: Int,
    val fixedPausedCount: Int,
    val oneOffCount: Int,
    val finishedCount: Int,
    val fixedAnnualTotal: Double,
    val fixedMonthlyAverage: Double,
    val endingCommitmentsCount: Int,
) {
    val fixedTotalCount: Int
        get() = fixedActiveCount + fixedPausedCount
}

data class OneOffYearGroup(
    val year: Int,
    val total: Double,
    val items: List<CatalogItem>,
)

data class CatalogFilterResult(
    val isSearching: Boolean,
    val fixed: List<CatalogItem>,
    val oneOffs: List<CatalogItem>,
    val finished: List<CatalogItem>,
    val summary: CatalogSummary,
)

data class ExpenseCatalog(
    val items: List<CatalogItem>,
    val summary: CatalogSummary,
)

/**
 * Pure single-pass builder for the Previsión expense catalog.
 * Splits templates into active/paused recurring series, one-off charges, and finished series,
 * summing annual recurring costs across all categories so totals match `PlanInsights`.
 */
object ExpenseCatalogBuilder {
    fun build(
        store: ExpenseStore,
        activeMonthId: String,
        today: String,
        cycle: BudgetCycle = BudgetCycles.resolve(store.finance),
        language: AppLanguage = AppLanguage.ES,
    ): ExpenseCatalog {
        val costRange = PlanInsights.costWindow(activeMonthId, cycle)
        val activePeriodRange = BudgetCycles.periodRange(activeMonthId, cycle)
        val horizonRange =
            DateRange(
                start = minOf(today, costRange.start),
                end = PlanInsights.costWindow(activeMonthId, cycle, PlanInsights.COST_WINDOW_MONTHS * 2).end,
            )

        val annualByTemplateId = HashMap<String, Double>()
        for ((_, tpl, amount) in PlanInsights.upcomingRecurringCharges(store, costRange, language, includeOnce = false)) {
            annualByTemplateId[tpl.id] = (annualByTemplateId[tpl.id] ?: 0.0) + amount
        }

        val nextDueByTemplateId = HashMap<String, String>()
        val nextAnyByTemplateId = HashMap<String, String>()
        for ((occ, tpl, _) in PlanInsights.upcomingRecurringCharges(store, horizonRange, language, includeOnce = false)) {
            if (occ.dueDate < today) continue
            val currentAny = nextAnyByTemplateId[tpl.id]
            if (currentAny == null || occ.dueDate < currentAny) {
                nextAnyByTemplateId[tpl.id] = occ.dueDate
            }
            if (occ.status == OccurrenceStatus.DUE) {
                val currentDue = nextDueByTemplateId[tpl.id]
                if (currentDue == null || occ.dueDate < currentDue) {
                    nextDueByTemplateId[tpl.id] = occ.dueDate
                }
            }
        }

        val overdueCandidates =
            BudgetMonth.selectCarryOverOccurrences(store, today, language, activeMonthId, cycle, allOpenMonths = true) +
                Finance.occurrencesDueBetween(store, costRange.start, activePeriodRange.end, language)
        val overdueByTemplateId = HashMap<String, String>()
        for (occ in overdueCandidates) {
            if (!Pending.isOccurrenceOverdue(occ, today)) continue
            val existing = overdueByTemplateId[occ.template.id]
            if (existing == null || occ.dueDate < existing) {
                overdueByTemplateId[occ.template.id] = occ.dueDate
            }
        }

        val recordsByTemplate = store.occurrenceRecords.groupBy { it.templateId }
        val overridesByKey = store.overrides.associateBy { Overrides.occurrenceKeyOf(it) }
        val categoriesById = store.categories.associateBy { it.id }

        val items =
            store.templates.map { template ->
                val sortName = TextFold.fold(template.name)

                if (template.recurrence.frequency == RecurrenceFrequency.ONCE) {
                    buildOneOffItem(
                        store = store,
                        template = template,
                        categoriesById = categoriesById,
                        sortName = sortName,
                        today = today,
                        cycle = cycle,
                        language = language,
                        overdueByTemplateId = overdueByTemplateId,
                        recordsByTemplate = recordsByTemplate,
                        overridesByKey = overridesByKey,
                    )
                } else {
                    val rawCategoryName = categoriesById[template.categoryId]?.name ?: "General"
                    val categoryName = Categories.label(rawCategoryName, language)
                    val searchText = buildSearchText(template, rawCategoryName, categoryName)
                    buildRecurringItem(
                        store = store,
                        template = template,
                        categoryName = categoryName,
                        sortName = sortName,
                        searchText = searchText,
                        today = today,
                        annualByTemplateId = annualByTemplateId,
                        nextDueByTemplateId = nextDueByTemplateId,
                        nextAnyByTemplateId = nextAnyByTemplateId,
                        overdueByTemplateId = overdueByTemplateId,
                    )
                }
            }

        return ExpenseCatalog(
            items = items,
            summary = summarize(items),
        )
    }

    fun filter(
        catalog: ExpenseCatalog,
        categoryId: String? = null,
        query: String = "",
    ): CatalogFilterResult {
        val scoped =
            if (categoryId.isNullOrBlank()) {
                catalog.items
            } else {
                catalog.items.filter { it.categoryId == categoryId }
            }
        val terms = TextFold.wordsOf(TextFold.fold(query))
        val isSearching = terms.isNotEmpty()
        val matched =
            if (isSearching) {
                scoped.filter { item -> terms.all { term -> item.searchText.contains(term) } }
            } else {
                scoped
            }
        return CatalogFilterResult(
            isSearching = isSearching,
            fixed = sortFixed(matched.filter { it.segment == CatalogSegment.FIXED }),
            oneOffs = sortOneOffs(matched.filter { it.segment == CatalogSegment.ONE_OFF }),
            finished = sortFinished(matched.filter { it.segment == CatalogSegment.FINISHED }),
            summary = summarize(scoped),
        )
    }

    fun summarize(items: List<CatalogItem>): CatalogSummary {
        var fixedActive = 0
        var fixedPaused = 0
        var oneOffCount = 0
        var finishedCount = 0
        var annualSum = 0.0
        var endingCommitments = 0
        for (item in items) {
            when (item.segment) {
                CatalogSegment.FIXED -> {
                    if (item.isPaused) fixedPaused += 1 else fixedActive += 1
                    annualSum += item.annualCost
                    if (item.commitment?.kind == CommitmentKind.ENDING) endingCommitments += 1
                }

                CatalogSegment.ONE_OFF -> {
                    oneOffCount += 1
                }

                CatalogSegment.FINISHED -> {
                    finishedCount += 1
                    annualSum += item.annualCost
                }
            }
        }
        val fixedAnnualTotal = MoneyMath.roundCents(annualSum)
        return CatalogSummary(
            fixedActiveCount = fixedActive,
            fixedPausedCount = fixedPaused,
            oneOffCount = oneOffCount,
            finishedCount = finishedCount,
            fixedAnnualTotal = fixedAnnualTotal,
            fixedMonthlyAverage = MoneyMath.roundCents(fixedAnnualTotal / PlanInsights.COST_WINDOW_MONTHS),
            endingCommitmentsCount = endingCommitments,
        )
    }

    fun groupOneOffsByYear(oneOffs: List<CatalogItem>): List<OneOffYearGroup> = oneOffs
        .groupBy { item ->
            (item.oneOffDueDate ?: item.template.startDate)
                .take(4)
                .toIntOrNull()
                ?: 0
        }.entries
        .sortedByDescending { it.key }
        .map { (year, items) ->
            val total =
                MoneyMath.roundCents(
                    items
                        .filter { it.oneOffStatus != OccurrenceStatus.SKIPPED }
                        .sumOf { it.oneOffPaidAmount ?: it.effectiveAmount },
                )
            OneOffYearGroup(year = year, total = total, items = items)
        }

    fun sortFixed(items: List<CatalogItem>): List<CatalogItem> = items.sortedWith { a, b ->
        when {
            a.isPaused != b.isPaused -> {
                if (a.isPaused) 1 else -1
            }

            !a.isPaused -> {
                compareValuesBy(
                    b,
                    a,
                    { it.annualCost },
                    { it.effectiveAmount },
                ).let { if (it != 0) it else a.sortNameFolded.compareTo(b.sortNameFolded) }
            }

            else -> {
                val resumeCmp = (a.pauseResumesOn ?: "9999").compareTo(b.pauseResumesOn ?: "9999")
                if (resumeCmp != 0) {
                    resumeCmp
                } else {
                    val amtCmp = b.effectiveAmount.compareTo(a.effectiveAmount)
                    if (amtCmp != 0) amtCmp else a.sortNameFolded.compareTo(b.sortNameFolded)
                }
            }
        }
    }

    fun sortOneOffs(items: List<CatalogItem>): List<CatalogItem> = items.sortedWith(
        compareByDescending<CatalogItem> { it.oneOffDueDate ?: it.template.startDate }
            .thenBy { it.sortNameFolded },
    )

    fun sortFinished(items: List<CatalogItem>): List<CatalogItem> = items.sortedWith(
        compareByDescending<CatalogItem> { it.finishedOn ?: it.template.updatedAt.take(10) }
            .thenBy { it.sortNameFolded },
    )

    private fun buildSearchText(
        template: ExpenseTemplate,
        rawCategoryName: String,
        categoryName: String,
    ): String = TextFold.fold(
        listOfNotNull(
            template.name,
            template.description.takeIf { it.isNotBlank() },
            template.notes,
            template.paymentMethodDetail,
            rawCategoryName,
            categoryName.takeIf { it != rawCategoryName },
        ).joinToString(" "),
    )

    private fun buildOneOffItem(
        store: ExpenseStore,
        template: ExpenseTemplate,
        categoriesById: Map<String, dev.jesusmolano.expenselog.core.model.ExpenseCategory>,
        sortName: String,
        today: String,
        cycle: BudgetCycle,
        language: AppLanguage,
        overdueByTemplateId: Map<String, String>,
        recordsByTemplate: Map<String, List<ExpenseOccurrenceRecord>>,
        overridesByKey: Map<String, ExpenseOccurrenceOverride>,
    ): CatalogItem {
        val record = recordsByTemplate[template.id]?.maxByOrNull { it.occurrenceDate }
        val occurrenceDate = record?.occurrenceDate ?: template.startDate
        // Match strictly by exact occurrence key so converting a recurring series to ONCE never inherits another charge's override.
        val override = overridesByKey[Overrides.occurrenceKeyOf(template.id, occurrenceDate)]
        val dueDate = override?.dueDate ?: record?.dueDate ?: occurrenceDate
        val status = override?.status ?: record?.status ?: OccurrenceStatus.DUE
        val plannedAmount = override?.amount ?: record?.plannedAmount ?: template.amount
        val paidAmount =
            if (status == OccurrenceStatus.PAID) {
                override?.amountPaid ?: record?.amountPaid ?: plannedAmount
            } else {
                null
            }
        val effectiveCategoryId = override?.categoryId ?: record?.categoryId ?: template.categoryId
        val rawCategoryName = categoriesById[effectiveCategoryId]?.name ?: "General"
        val categoryName = Categories.label(rawCategoryName, language)
        val searchText = buildSearchText(template, rawCategoryName, categoryName)

        val isPaused = record == null && status != OccurrenceStatus.PAID && Recurrence.isPausedOn(template.pauses, occurrenceDate)
        val endedBeforeCharge =
            record == null &&
                status != OccurrenceStatus.PAID &&
                !template.endDate.isNullOrBlank() &&
                template.endDate < occurrenceDate
        val inactiveWithoutRecord = !template.active && record == null
        val finished = endedBeforeCharge || inactiveWithoutRecord

        val overdueDate =
            if (finished || isPaused) {
                null
            } else {
                overdueByTemplateId[template.id]
                    ?: if (
                        status == OccurrenceStatus.DUE &&
                        Pending.isOccurrenceOverdue(status, Calendar.estimateChargeDate(dueDate, language).date, today) &&
                        !BudgetMonth.isMonthClosed(store.finance.monthClosures, BudgetCycles.periodIdOf(dueDate, cycle))
                    ) {
                        dueDate
                    } else {
                        null
                    }
            }
        return CatalogItem(
            template = template,
            segment = if (finished) CatalogSegment.FINISHED else CatalogSegment.ONE_OFF,
            categoryId = effectiveCategoryId,
            categoryName = categoryName,
            effectiveAmount = MoneyMath.roundCents(plannedAmount),
            annualCost = 0.0,
            monthlyAverage = 0.0,
            isPaused = !finished && isPaused,
            pauseResumesOn = null,
            nextDueDate = null,
            overdueDueDate = overdueDate,
            oneOffOccurrenceDate = occurrenceDate,
            oneOffDueDate = dueDate,
            oneOffStatus = status,
            oneOffPaidAmount = paidAmount?.let { MoneyMath.roundCents(it) },
            finishedOn = if (finished) (template.endDate ?: dueDate) else null,
            commitment = null,
            sortNameFolded = sortName,
            searchText = searchText,
        )
    }

    private fun buildRecurringItem(
        store: ExpenseStore,
        template: ExpenseTemplate,
        categoryName: String,
        sortName: String,
        searchText: String,
        today: String,
        annualByTemplateId: Map<String, Double>,
        nextDueByTemplateId: Map<String, String>,
        nextAnyByTemplateId: Map<String, String>,
        overdueByTemplateId: Map<String, String>,
    ): CatalogItem {
        val endedByDate = !template.endDate.isNullOrBlank() && template.endDate < today
        val overdueDate = overdueByTemplateId[template.id]
        val isFinished = !template.active || (endedByDate && overdueDate == null)
        val segment = if (isFinished) CatalogSegment.FINISHED else CatalogSegment.FIXED
        val finishedOn = if (isFinished) template.endDate else null
        val effectiveAmount =
            if (isFinished) {
                Recurrence.templateAmountOn(template, finishedOn ?: today)
            } else {
                SeriesLifecycle.currentSeriesAmount(template, today, store.finance)
            }
        val isPaused = !isFinished && Recurrence.isPausedOn(template.pauses, today)
        val pauseResumesOn =
            if (isPaused) {
                SeriesLifecycle.describe(template, today).pause?.resumesOn
            } else {
                null
            }
        // Keep active-window charges (e.g. a bill paid earlier this month before ending the series) so totals match PlanInsights.
        val annualCost = MoneyMath.roundCents(annualByTemplateId[template.id] ?: 0.0)
        return CatalogItem(
            template = template,
            segment = segment,
            categoryId = template.categoryId,
            categoryName = categoryName,
            effectiveAmount = MoneyMath.roundCents(effectiveAmount),
            annualCost = annualCost,
            monthlyAverage = MoneyMath.roundCents(annualCost / PlanInsights.COST_WINDOW_MONTHS),
            isPaused = isPaused,
            pauseResumesOn = pauseResumesOn,
            nextDueDate = if (isFinished) null else (nextDueByTemplateId[template.id] ?: nextAnyByTemplateId[template.id]),
            overdueDueDate = if (isFinished) null else overdueDate,
            oneOffOccurrenceDate = null,
            oneOffDueDate = null,
            oneOffStatus = null,
            oneOffPaidAmount = null,
            finishedOn = finishedOn,
            commitment = if (isFinished) null else ExpenseDetailsHelper.commitmentStatus(template.commitmentEndDate, today),
            sortNameFolded = sortName,
            searchText = searchText,
        )
    }
}
