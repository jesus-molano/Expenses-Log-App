package dev.jesusmolano.expenselog.core.domain

import dev.jesusmolano.expenselog.core.model.AppLanguage
import dev.jesusmolano.expenselog.core.model.ExpenseOccurrence
import dev.jesusmolano.expenselog.core.model.ExpenseOccurrenceOverride
import dev.jesusmolano.expenselog.core.model.ExpenseOccurrenceRecord
import dev.jesusmolano.expenselog.core.model.ExpenseStore
import dev.jesusmolano.expenselog.core.model.ExpenseTemplate
import dev.jesusmolano.expenselog.core.model.FinanceStore
import dev.jesusmolano.expenselog.core.model.IncomeEvent
import dev.jesusmolano.expenselog.core.model.MonthlyMoneyPlan
import dev.jesusmolano.expenselog.core.model.MonthlySalarySettings
import dev.jesusmolano.expenselog.core.model.MonthlySavingsContribution
import dev.jesusmolano.expenselog.core.model.NextPendingOccurrence
import dev.jesusmolano.expenselog.core.model.OccurrenceStatus
import dev.jesusmolano.expenselog.core.model.PlanPhase
import dev.jesusmolano.expenselog.core.model.RecurrenceFrequency
import dev.jesusmolano.expenselog.core.model.RecurrenceRule
import dev.jesusmolano.expenselog.core.model.SalaryExtraPaySettings
import dev.jesusmolano.expenselog.core.model.SalaryReceipt
import dev.jesusmolano.expenselog.core.util.IsoTimestamps
import dev.jesusmolano.expenselog.core.util.MoneyMath
import java.time.LocalDate
import java.time.YearMonth
import java.util.UUID

object Finance {
    const val DEFAULT_PAYDAY = 28
    private val monthIdPattern = Regex("^\\d{4}-\\d{2}")

    fun toMonthId(value: String?): String {
        if (!value.isNullOrBlank()) {
            val trimmed = value.trim()
            if (monthIdPattern.containsMatchIn(trimmed)) return trimmed.take(7)
            IsoTimestamps.parseOrNull(trimmed)?.let {
                return it.toString().take(7)
            }
        }
        return YearMonth.now().toString()
    }

    fun getMonthlySalarySettings(
        monthlySalary: Map<String, MonthlySalarySettings>,
        monthId: String,
    ): MonthlySalarySettings {
        val target = toMonthId(monthId)
        val candidate =
            monthlySalary.entries
                .filter { (key, salary) ->
                    key.matches(Regex("^\\d{4}-\\d{2}$")) &&
                        (key == target || (key < target && salary.onlyThisMonth != true))
                }.maxByOrNull { it.key }
        return candidate?.value ?: MonthlySalarySettings(amount = 0.0, dayOfMonth = DEFAULT_PAYDAY)
    }

    fun getMonthlySalarySettings(
        finance: FinanceStore,
        monthId: String,
    ): MonthlySalarySettings = getMonthlySalarySettings(finance.monthlySalary, monthId)

    private fun <T> latestRecordValue(
        record: Map<String, T>,
        monthId: String,
    ): T? {
        val target = toMonthId(monthId)
        return record.entries
            .filter { (key, _) -> key.matches(Regex("^\\d{4}-\\d{2}$")) && key <= target }
            .maxByOrNull { it.key }
            ?.value
    }

    fun getSalaryExtraPaySettings(
        finance: FinanceStore,
        monthId: String,
    ): SalaryExtraPaySettings? = latestRecordValue(finance.salaryExtraPays, monthId)

    fun getSalaryExtraPay(
        finance: FinanceStore,
        monthId: String,
    ): Double {
        val target = toMonthId(monthId)
        val settings = getSalaryExtraPaySettings(finance, target) ?: return 0.0
        val monthNumber = target.substring(5, 7).toInt()
        if (monthNumber !in settings.months) return 0.0
        val base = settings.amount ?: getMonthlySalarySettings(finance, target).amount
        return maxOf(base, 0.0)
    }

    fun getExpectedSalary(
        finance: FinanceStore,
        monthId: String,
    ): Double = maxOf(getMonthlySalarySettings(finance, monthId).amount, 0.0) + getSalaryExtraPay(finance, monthId)

    fun getSalaryReceipt(
        finance: FinanceStore,
        monthId: String,
    ): SalaryReceipt? {
        val receipt = finance.salaryReceipts[toMonthId(monthId)] ?: return null
        return if (receipt.undone == true) null else receipt
    }

    fun getMonthSalary(
        finance: FinanceStore,
        monthId: String,
    ): Double {
        val receipt = getSalaryReceipt(finance, monthId)
        return if (receipt != null) maxOf(receipt.amount, 0.0) else getExpectedSalary(finance, monthId)
    }

    fun salaryClearedTombstone(
        clearedAt: String,
        monthId: String = "*",
    ): String = "$monthId@$clearedAt"

    fun isSalaryCleared(
        tombstones: List<String>,
        monthId: String,
        updatedAt: String,
    ): Boolean = tombstones.any { tombstone ->
        val at = tombstone.indexOf('@')
        if (at < 0) {
            false
        } else {
            val scope = tombstone.substring(0, at)
            (scope == "*" || scope == monthId) && updatedAt <= tombstone.substring(at + 1)
        }
    }

    fun getMonthlySavingsTarget(
        finance: FinanceStore,
        monthId: String,
    ): Double = maxOf(latestRecordValue(finance.monthlySavingsTargets, monthId)?.amount ?: 0.0, 0.0)

    /** Suma los apuntes activos de ahorro del mes si existen; si no, usa la contribución derivada. */
    fun getMonthlySavingsAmount(
        finance: FinanceStore,
        monthId: String,
    ): Double {
        val target = toMonthId(monthId)
        val entries = finance.savingsEntries.values.filter { it.deletedAt == null && it.monthId == target }
        if (entries.isNotEmpty()) {
            return MoneyMath.roundCents(entries.sumOf { it.amount })
        }
        return maxOf(finance.monthlySavingsContributions[target]?.amount ?: 0.0, 0.0)
    }

    fun getMonthlySavingsContribution(
        finance: FinanceStore,
        monthId: String,
    ): MonthlySavingsContribution? {
        val target = toMonthId(monthId)
        val activeEntries =
            finance.savingsEntries.values
                .filter { it.deletedAt == null && it.monthId == target }
        if (activeEntries.isNotEmpty()) {
            val total = MoneyMath.roundCents(activeEntries.sumOf { it.amount }).coerceAtLeast(0.0)
            val latest = activeEntries.maxByOrNull { it.updatedAt }!!
            val earliest = activeEntries.minByOrNull { it.createdAt }!!
            return MonthlySavingsContribution(
                id = finance.monthlySavingsContributions[target]?.id ?: "saving:$target",
                userId = finance.monthlySavingsContributions[target]?.userId ?: "demo",
                monthId = target,
                amount = total,
                transferredAt = latest.date,
                source = "manual",
                createdAt = earliest.createdAt,
                updatedAt = latest.updatedAt,
            )
        }
        return finance.monthlySavingsContributions[target]
    }

    fun planPhaseFor(
        monthId: String,
        activeMonthId: String,
    ): PlanPhase = when {
        monthId == activeMonthId -> PlanPhase.CURRENT
        monthId < activeMonthId -> PlanPhase.REGISTERED
        else -> PlanPhase.PROJECTED
    }

    fun buildMonthlyMoneyPlan(
        monthId: String,
        finance: FinanceStore,
        occurrences: List<ExpenseOccurrence>,
        today: String,
        activeMonthId: String = today.take(7),
        includeExtraIncome: Boolean = true,
        range: DateRange? = null,
    ): MonthlyMoneyPlan {
        val month = toMonthId(monthId)
        val effectiveRange = range ?: DateRange("$month-01", Recurrence.monthEnd(month))
        val phase = planPhaseFor(month, activeMonthId)
        val salaryExtraPayTotal = getSalaryExtraPay(finance, month)
        val salaryReceipt = getSalaryReceipt(finance, month)
        val salaryIncomeTotal = getMonthSalary(finance, month)
        val savingsTarget = getMonthlySavingsTarget(finance, month)
        val extraIncomeTotal =
            if (includeExtraIncome) {
                MoneyMath.roundCents(
                    finance.incomeEvents
                        .filter { it.receivedAt >= effectiveRange.start && it.receivedAt <= effectiveRange.end }
                        .sumOf { it.amount },
                )
            } else {
                0.0
            }
        val incomeTotal = MoneyMath.roundCents(salaryIncomeTotal + extraIncomeTotal)
        val relevant =
            occurrences.filter {
                it.status != OccurrenceStatus.SKIPPED &&
                    it.dueDate >= effectiveRange.start &&
                    it.dueDate <= effectiveRange.end
            }
        val paidOccurrences = relevant.filter { it.status == OccurrenceStatus.PAID }
        val pendingSummary = Pending.monthPendingSummary(relevant, month, effectiveRange, includeCarryOver = false)
        val pendingOccurrences = pendingSummary.items

        val plannedExpensesTotal = MoneyMath.roundCents(relevant.sumOf { it.template.amount })
        val paidExpensesTotal = MoneyMath.roundCents(paidOccurrences.sumOf { paidAmount(it) })
        val pendingExpensesTotal = pendingSummary.total
        val expectedExpensesTotal = MoneyMath.roundCents(paidExpensesTotal + pendingExpensesTotal)

        val savingsActualRaw = getMonthlySavingsAmount(finance, month)
        val savingsActual = maxOf(savingsActualRaw, 0.0)
        val savingsReserved =
            if (phase == PlanPhase.REGISTERED) savingsActual else maxOf(savingsTarget, savingsActual)
        val maxSavingsCapacity = maxOf(MoneyMath.roundCents(incomeTotal - expectedExpensesTotal), 0.0)
        val rawFree = MoneyMath.roundCents(incomeTotal - expectedExpensesTotal - savingsReserved)
        val freeAccordingToPlan = maxOf(rawFree, 0.0)
        val billsShortfall = maxOf(MoneyMath.roundCents(expectedExpensesTotal - incomeTotal), 0.0)
        val savingsGoalShortfall = maxOf(MoneyMath.roundCents(savingsTarget - maxSavingsCapacity), 0.0)

        val next = pendingOccurrences.minByOrNull { it.dueDate }
        val nextPending =
            next?.let {
                NextPendingOccurrence(
                    id = it.id,
                    name = it.template.name,
                    dueDate = it.dueDate,
                    amount = it.template.amount,
                    overdue = Pending.isOccurrenceOverdue(it, today),
                )
            }

        return MonthlyMoneyPlan(
            month = month,
            phase = phase,
            plannedIncomeTotal = incomeTotal,
            incomeTotal = incomeTotal,
            fixedIncomeTotal = salaryIncomeTotal,
            salaryIncomeTotal = salaryIncomeTotal,
            salaryExtraPayTotal = salaryExtraPayTotal,
            salaryReceipt = salaryReceipt,
            extraIncomeTotal = extraIncomeTotal,
            plannedExpensesTotal = plannedExpensesTotal,
            paidExpensesTotal = paidExpensesTotal,
            pendingExpensesTotal = pendingExpensesTotal,
            expectedExpensesTotal = expectedExpensesTotal,
            plannedExpenseCount = relevant.size,
            paidExpenseCount = paidOccurrences.size,
            pendingExpenseCount = pendingOccurrences.size,
            savingsTarget = savingsTarget,
            savingsActual = savingsActual,
            savingsReserved = savingsReserved,
            savingsGoalRemaining = maxOf(MoneyMath.roundCents(savingsTarget - savingsActual), 0.0),
            maxSavingsCapacity = maxSavingsCapacity,
            freeAccordingToPlan = freeAccordingToPlan,
            rawFreeAccordingToPlan = rawFree,
            billsShortfall = billsShortfall,
            savingsGoalShortfall = savingsGoalShortfall,
            nextPending = nextPending,
        )
    }

    fun paidAmount(occurrence: ExpenseOccurrence): Double = occurrence.override?.amountPaid ?: occurrence.record?.amountPaid ?: occurrence.template.amount

    fun occurrenceAmount(occurrence: ExpenseOccurrence): Double = if (occurrence.status == OccurrenceStatus.PAID) paidAmount(occurrence) else occurrence.template.amount

    fun occurrenceRecordId(
        templateId: String,
        occurrenceDate: String,
    ): String = "record:$templateId:$occurrenceDate"

    fun generateStoreOccurrences(
        store: ExpenseStore,
        fromDate: String,
        toDate: String,
        language: AppLanguage = AppLanguage.ES,
    ): List<ExpenseOccurrence> {
        val dynamic = Recurrence.generateOccurrences(store.templates, store.overrides, fromDate, toDate, language)
        val overridesByKey = store.overrides.associateBy { Overrides.occurrenceKeyOf(it) }
        val records =
            store.occurrenceRecords.mapNotNull { record ->
                val override = overridesByKey[Overrides.occurrenceKeyOf(record.templateId, record.occurrenceDate)]
                val dueDate = override?.dueDate ?: record.dueDate
                if (dueDate in fromDate..toDate) occurrenceFromRecord(record, override, language) else null
            }
        val recordedTemplateMonths =
            store.occurrenceRecords
                .map { "${it.templateId}:${it.occurrenceDate.take(7)}" }
                .toSet()

        return (
            dynamic.filter { "${it.template.id}:${it.occurrenceDate.take(7)}" !in recordedTemplateMonths } +
                records
            ).sortedWith(compareBy({ it.dueDate }, { it.sortOrder }))
    }

    fun occurrencesDueBetween(
        store: ExpenseStore,
        fromDate: String,
        toDate: String,
        language: AppLanguage = AppLanguage.ES,
    ): List<ExpenseOccurrence> {
        val inRange =
            generateStoreOccurrences(store, fromDate, toDate, language)
                .filter { it.dueDate in fromDate..toDate }
        val seenIds = inRange.map { it.id }.toMutableSet()
        val movedIn =
            store.overrides.flatMap { override ->
                val targetDate = override.dueDate ?: return@flatMap emptyList()
                if (targetDate !in fromDate..toDate || override.occurrenceDate in fromDate..toDate) {
                    return@flatMap emptyList()
                }
                generateStoreOccurrences(store, override.occurrenceDate, override.occurrenceDate, language)
                    .filter { occurrence ->
                        occurrence.template.id == override.templateId &&
                            occurrence.dueDate in fromDate..toDate &&
                            seenIds.add(occurrence.id)
                    }
            }
        return (inRange + movedIn).sortedWith(compareBy({ it.dueDate }, { it.sortOrder }))
    }

    /**
     * Looks up a single occurrence by template id and occurrence date, including closed-month records
     * moved to another month and historical one-off templates outside the current window.
     */
    fun findOccurrence(
        store: ExpenseStore,
        templateId: String,
        occurrenceDate: String,
        language: AppLanguage = AppLanguage.ES,
    ): ExpenseOccurrence? {
        val key = Overrides.occurrenceKeyOf(templateId, occurrenceDate)
        val override = store.overrides.firstOrNull { Overrides.occurrenceKeyOf(it) == key }
        val record =
            store.occurrenceRecords.firstOrNull {
                it.templateId == templateId && it.occurrenceDate == occurrenceDate
            }
        if (record != null) {
            return occurrenceFromRecord(record, override, language)
        }
        val template = store.templates.firstOrNull { it.id == templateId } ?: return null
        return Recurrence
            .generateOccurrences(listOf(template), store.overrides, occurrenceDate, occurrenceDate, language)
            .firstOrNull { it.occurrenceDate == occurrenceDate }
    }

    fun materializeClosedOccurrenceRecords(
        store: ExpenseStore,
        today: LocalDate,
        source: String = "native",
    ): ExpenseStore {
        val closedThrough = today.withDayOfMonth(1).minusDays(1).toString()
        val firstDate = earliestOccurrenceDate(store)
        if (firstDate == null || firstDate > closedThrough) {
            return store.copy(schemaVersion = 3)
        }
        val existingById = store.occurrenceRecords.associateBy { it.id }
        val categoriesById = store.categories.associate { it.id to it.name }
        val occurrences = generateStoreOccurrences(store, firstDate, closedThrough, store.preferences.language)
        val materialized =
            occurrences.map { occurrence ->
                val id = occurrenceRecordId(occurrence.template.id, occurrence.occurrenceDate)
                val existing = existingById[id]
                val evidenceTime =
                    occurrence.override?.updatedAt
                        ?: occurrence.override?.paidAt
                        ?: existing?.updatedAt
                        ?: occurrence.template.updatedAt
                ExpenseOccurrenceRecord(
                    id = id,
                    userId = occurrence.template.userId,
                    templateId = occurrence.template.id,
                    occurrenceDate = occurrence.occurrenceDate,
                    monthId = occurrence.dueDate.take(7),
                    dueDate = occurrence.dueDate,
                    name = occurrence.template.name,
                    description = occurrence.template.description,
                    plannedAmount = occurrence.template.amount,
                    currency = occurrence.template.currency,
                    categoryId = occurrence.template.categoryId,
                    categoryName = existing?.categoryName ?: categoriesById[occurrence.template.categoryId] ?: "General",
                    status = occurrence.status,
                    sortOrder = occurrence.sortOrder,
                    paidAt = occurrence.override?.paidAt ?: existing?.paidAt,
                    amountPaid = occurrence.override?.amountPaid ?: existing?.amountPaid,
                    source = existing?.source ?: source,
                    createdAt = existing?.createdAt ?: evidenceTime,
                    updatedAt = evidenceTime,
                )
            }
        val materializedIds = materialized.map { it.id }.toSet()
        return store.copy(
            schemaVersion = 3,
            occurrenceRecords = store.occurrenceRecords.filter { it.id !in materializedIds } + materialized,
        )
    }

    private fun occurrenceFromRecord(
        record: ExpenseOccurrenceRecord,
        override: ExpenseOccurrenceOverride?,
        language: AppLanguage,
    ): ExpenseOccurrence {
        val dueDate = override?.dueDate ?: record.dueDate
        val estimate = Calendar.estimateChargeDate(dueDate, language)
        val effectiveRecord =
            record.copy(
                dueDate = dueDate,
                name = override?.name ?: record.name,
                plannedAmount = override?.amount ?: record.plannedAmount,
                categoryId = override?.categoryId ?: record.categoryId,
                status = override?.status ?: record.status,
                paidAt = override?.paidAt ?: record.paidAt,
                amountPaid = override?.amountPaid ?: record.amountPaid,
                sortOrder = override?.sortOrder ?: record.sortOrder,
            )
        return ExpenseOccurrence(
            id = "${record.templateId}:${record.occurrenceDate}",
            template =
            ExpenseTemplate(
                id = record.templateId,
                userId = record.userId,
                name = effectiveRecord.name,
                description = record.description,
                amount = effectiveRecord.plannedAmount,
                currency = record.currency,
                categoryId = effectiveRecord.categoryId,
                startDate = record.occurrenceDate,
                dueDay = record.occurrenceDate.takeLast(2).toIntOrNull() ?: 1,
                recurrence = RecurrenceRule(RecurrenceFrequency.ONCE),
                active = false,
                createdAt = record.createdAt,
                updatedAt = effectiveRecord.updatedAt,
            ),
            occurrenceDate = record.occurrenceDate,
            dueDate = dueDate,
            estimatedChargeDate = estimate.date,
            estimatedChargeLabel = estimate.label,
            status = effectiveRecord.status,
            sortOrder = effectiveRecord.sortOrder,
            override = override,
            record = effectiveRecord,
        )
    }

    fun earliestOccurrenceDate(store: ExpenseStore): String? = (
        store.templates.map { it.startDate } +
            store.overrides.map { it.occurrenceDate } +
            store.occurrenceRecords.map { it.occurrenceDate }
        ).filter { it.isNotEmpty() }.minOrNull()

    fun hasUserData(store: ExpenseStore): Boolean = store.templates.isNotEmpty() ||
        store.overrides.isNotEmpty() ||
        store.occurrenceRecords.isNotEmpty() ||
        store.finance.incomeEvents.isNotEmpty() ||
        store.finance.monthlySalary.isNotEmpty() ||
        store.finance.monthlySavingsTargets.isNotEmpty() ||
        store.finance.savingsEntries.values
            .any { it.deletedAt == null } ||
        store.finance.salaryExtraPays.isNotEmpty() ||
        store.finance.salaryReceipts.isNotEmpty() ||
        store.finance.balanceCheckins.isNotEmpty() ||
        store.finance.balanceAccounts.isNotEmpty() ||
        store.finance.accountCheckins.isNotEmpty()

    fun createIncomeEvent(
        name: String,
        amount: Double,
        receivedAt: String,
        note: String? = null,
        now: String = IsoTimestamps.now(),
    ): IncomeEvent = IncomeEvent(
        id = "evt-${UUID.randomUUID()}",
        userId = "demo",
        name = name.trim().ifEmpty { "Ingreso extra" },
        amount = amount,
        currency = "EUR",
        receivedAt = receivedAt,
        note = note?.trim()?.takeIf { it.isNotEmpty() },
        createdAt = now,
        updatedAt = now,
    )
}
