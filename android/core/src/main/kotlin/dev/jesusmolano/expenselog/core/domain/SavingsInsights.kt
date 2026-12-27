package dev.jesusmolano.expenselog.core.domain

import dev.jesusmolano.expenselog.core.model.AppLanguage
import dev.jesusmolano.expenselog.core.model.BalanceAccountRole
import dev.jesusmolano.expenselog.core.model.ExpenseStore
import dev.jesusmolano.expenselog.core.model.PlanPhase
import dev.jesusmolano.expenselog.core.util.MoneyMath
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.round

data class SavingsMonthInsight(
    val monthId: String,
    val phase: PlanPhase,
    val isActiveMonth: Boolean,
    val netSaved: Double,
    val depositsTotal: Double,
    val withdrawalsTotal: Double,
    val target: Double,
    val remainingToTarget: Double,
    val overTargetAmount: Double,
    val progressRatio: Double,
    val incomeTotal: Double,
    val savingsRate: Double?,
    val carryOverPending: Double,
    val provisionMonthly: Double,
    val availableBeforeProvision: Double,
    val availableToSetAside: Double,
    val awaitingSalary: Boolean,
    val suggestedQuickAmount: Double,
)

data class AnnualSavingsMonthItem(
    val monthId: String,
    val label: String,
    val shortLetter: String,
    val netSaved: Double,
    val target: Double,
    val phase: PlanPhase,
    val delta: Double,
)

data class AnnualSavingsSummary(
    val year: Int,
    val months: List<AnnualSavingsMonthItem>,
    val ytdSaved: Double,
    val yearSaved: Double,
    val ytdTarget: Double,
    val fullYearTarget: Double,
    val ytdRatio: Double,
    val ytdIncome: Double,
    val ytdSavingsRate: Double?,
    val lastElapsedMonthLabel: String?,
)

sealed interface SavingsClosePrompt {
    data object None : SavingsClosePrompt

    data class NoEntries(
        val target: Double,
        val suggestedAmount: Double,
    ) : SavingsClosePrompt

    data class BelowTarget(
        val currentSaved: Double,
        val target: Double,
        val remaining: Double,
        val suggestedAmount: Double,
    ) : SavingsClosePrompt
}

data class SavingsAccountRow(
    val account: BalanceAccountView,
    val displayName: String,
    val entries: List<BalanceEntry>,
    val trend: BalanceTrend?,
)

data class SavingsReconciliationHint(
    val accountDelta: Double,
    val loggedNet: Double,
    val diff: Double,
    val windowEnd: String,
)

data class SavingsVaultSummary(
    val accounts: List<SavingsAccountRow>,
    val otherAccounts: List<SavingsAccountRow>,
    val totalBalance: Double?,
    val latestDate: String?,
    val totalDelta: Double?,
    val previousReferenceDate: String?,
    val monthsOfFixedExpensesCovered: Double?,
    val reconciliationHint: SavingsReconciliationHint?,
)

/**
 * Cálculos puros para la pestaña Ahorro: margen apartable real (descontando atrasos y provisión
 * anual), ritmo YTD frente a objetivos transcurridos, aviso de cierre y resumen patrimonial.
 */
object SavingsInsights {
    fun buildMonthInsight(
        store: ExpenseStore,
        monthId: String,
        today: String,
        cycle: BudgetCycle = BudgetCycles.resolve(store.finance),
        activeMonthId: String = BudgetMonth.resolveActiveMonth(today, store.finance.monthClosures, cycle),
        language: AppLanguage = AppLanguage.ES,
    ): SavingsMonthInsight {
        val plan = BudgetMonth.buildMonthPlan(store, monthId, today, cycle, activeMonthId, language)
        val isActiveMonth = monthId == activeMonthId
        val activeEntries =
            store.finance.savingsEntries.values.filter { it.deletedAt == null && it.monthId == monthId }
        val netSaved = Finance.getMonthlySavingsAmount(store.finance, monthId)
        val depositsTotal =
            if (activeEntries.isNotEmpty()) {
                MoneyMath.roundCents(activeEntries.filter { it.amount > 0.0 }.sumOf { it.amount })
            } else {
                maxOf(netSaved, 0.0)
            }
        val withdrawalsTotal =
            if (activeEntries.isNotEmpty()) {
                MoneyMath.roundCents(activeEntries.filter { it.amount < 0.0 }.sumOf { abs(it.amount) })
            } else {
                0.0
            }

        val target = plan.savingsTarget
        val remainingToTarget = maxOf(MoneyMath.roundCents(target - netSaved), 0.0)
        val overTargetAmount = maxOf(MoneyMath.roundCents(netSaved - target), 0.0)
        val progressRatio = if (target > 0.0) (netSaved / target).coerceAtLeast(0.0) else 0.0
        val savingsRate = if (plan.incomeTotal > 0.0) netSaved / plan.incomeTotal else null

        val carryOverPending =
            if (isActiveMonth) {
                val range = BudgetCycles.periodRange(monthId, cycle)
                val carry =
                    BudgetMonth.selectCarryOverOccurrences(
                        store = store,
                        today = today,
                        language = language,
                        monthId = monthId,
                        cycle = cycle,
                        allOpenMonths = true,
                    )
                Pending
                    .monthPendingSummary(carry, monthId, range, includeCarryOver = true)
                    .overdueCarryOverTotal
            } else {
                0.0
            }
        val provisionMonthly =
            if (isActiveMonth) {
                PlanInsights.buildProvisionPlan(store, monthId, cycle, language).monthlyToSetAside
            } else {
                0.0
            }
        val availableBeforeProvision =
            if (isActiveMonth) {
                maxOf(MoneyMath.roundCents(plan.maxSavingsCapacity - maxOf(netSaved, 0.0) - carryOverPending), 0.0)
            } else {
                0.0
            }
        val availableToSetAside =
            if (isActiveMonth) {
                maxOf(MoneyMath.roundCents(availableBeforeProvision - provisionMonthly), 0.0)
            } else {
                0.0
            }
        val awaitingSalary =
            isActiveMonth &&
                BudgetCycles.configuredPayday(store.finance, monthId) != null &&
                Finance.getExpectedSalary(store.finance, monthId) > 0.0 &&
                Finance.getSalaryReceipt(store.finance, monthId) == null
        val suggestedQuickAmount =
            when {
                isActiveMonth && availableToSetAside > 0.0 && remainingToTarget > 0.0 -> {
                    minOf(remainingToTarget, availableToSetAside)
                }

                isActiveMonth && availableToSetAside > 0.0 -> {
                    availableToSetAside
                }

                else -> {
                    0.0
                }
            }

        return SavingsMonthInsight(
            monthId = monthId,
            phase = plan.phase,
            isActiveMonth = isActiveMonth,
            netSaved = netSaved,
            depositsTotal = depositsTotal,
            withdrawalsTotal = withdrawalsTotal,
            target = target,
            remainingToTarget = remainingToTarget,
            overTargetAmount = overTargetAmount,
            progressRatio = progressRatio,
            incomeTotal = plan.incomeTotal,
            savingsRate = savingsRate,
            carryOverPending = carryOverPending,
            provisionMonthly = provisionMonthly,
            availableBeforeProvision = availableBeforeProvision,
            availableToSetAside = availableToSetAside,
            awaitingSalary = awaitingSalary,
            suggestedQuickAmount = suggestedQuickAmount,
        )
    }

    fun buildAnnualSummary(
        store: ExpenseStore,
        year: Int,
        activeMonthId: String,
        language: AppLanguage = AppLanguage.ES,
        cycle: BudgetCycle = BudgetCycles.resolve(store.finance),
    ): AnnualSavingsSummary {
        val locale = if (language == AppLanguage.EN) Locale.US else Locale.forLanguageTag("es-ES")
        val shortFmt = DateTimeFormatter.ofPattern("MMM", locale)
        val months =
            (1..12).map { month ->
                val ym = YearMonth.of(year, month)
                val monthId = ym.toString()
                val label =
                    ym
                        .atDay(1)
                        .format(shortFmt)
                        .replace(".", "")
                        .lowercase(locale)
                val netSaved = Finance.getMonthlySavingsAmount(store.finance, monthId)
                val target = Finance.getMonthlySavingsTarget(store.finance, monthId)
                val phase = Finance.planPhaseFor(monthId, activeMonthId)
                AnnualSavingsMonthItem(
                    monthId = monthId,
                    label = label,
                    shortLetter = label.take(1).uppercase(locale),
                    netSaved = netSaved,
                    target = target,
                    phase = phase,
                    delta = MoneyMath.roundCents(netSaved - target),
                )
            }
        val elapsedMonths = months.filter { it.phase != PlanPhase.PROJECTED }
        val ytdSaved = MoneyMath.roundCents(elapsedMonths.sumOf { it.netSaved })
        val yearSaved = MoneyMath.roundCents(months.sumOf { it.netSaved })
        val ytdTarget = MoneyMath.roundCents(elapsedMonths.sumOf { it.target })
        val fullYearTarget = MoneyMath.roundCents(months.sumOf { it.target })
        val ytdRatio = if (ytdTarget > 0.0) (ytdSaved / ytdTarget).coerceAtLeast(0.0) else 0.0
        val ytdIncome =
            MoneyMath.roundCents(
                elapsedMonths.sumOf { m ->
                    val range = BudgetCycles.periodRange(m.monthId, cycle)
                    val extras =
                        store.finance.incomeEvents
                            .filter { it.receivedAt in range.start..range.end }
                            .sumOf { it.amount }
                    Finance.getMonthSalary(store.finance, m.monthId) + extras
                },
            )
        val ytdSavingsRate = if (ytdIncome > 0.0) ytdSaved / ytdIncome else null
        return AnnualSavingsSummary(
            year = year,
            months = months,
            ytdSaved = ytdSaved,
            yearSaved = yearSaved,
            ytdTarget = ytdTarget,
            fullYearTarget = fullYearTarget,
            ytdRatio = ytdRatio,
            ytdIncome = ytdIncome,
            ytdSavingsRate = ytdSavingsRate,
            lastElapsedMonthLabel = elapsedMonths.lastOrNull()?.label,
        )
    }

    fun closePromptFor(
        store: ExpenseStore,
        monthId: String,
        today: String,
        cycle: BudgetCycle = BudgetCycles.resolve(store.finance),
    ): SavingsClosePrompt {
        val insight = buildMonthInsight(store, monthId, today, cycle)
        val hasActiveEntries =
            store.finance.savingsEntries.values.any { it.deletedAt == null && it.monthId == monthId } ||
                (store.finance.monthlySavingsContributions[monthId]?.amount ?: 0.0) > 0.0
        return when {
            !hasActiveEntries -> {
                val suggested = if (insight.target > 0.0) insight.target else insight.availableToSetAside
                SavingsClosePrompt.NoEntries(target = insight.target, suggestedAmount = suggested)
            }

            insight.target > 0.0 && insight.netSaved < insight.target -> {
                SavingsClosePrompt.BelowTarget(
                    currentSaved = insight.netSaved,
                    target = insight.target,
                    remaining = insight.remainingToTarget,
                    suggestedAmount = insight.remainingToTarget,
                )
            }

            else -> {
                SavingsClosePrompt.None
            }
        }
    }

    fun buildVaultSummary(
        store: ExpenseStore,
        monthId: String,
        cycle: BudgetCycle = BudgetCycles.resolve(store.finance),
        language: AppLanguage = AppLanguage.ES,
    ): SavingsVaultSummary {
        val listedAccounts = BalanceAccounts.listAccounts(store.finance)
        val accounts =
            listedAccounts
                .filter { it.role == BalanceAccountRole.SAVINGS }
                .map { account ->
                    val entries = BalanceAccounts.activeEntries(store.finance, account.id)
                    SavingsAccountRow(
                        account = account,
                        displayName = BalanceAccounts.displayName(account),
                        entries = entries,
                        trend = BalanceAccounts.trend(entries),
                    )
                }
        val otherListed = listedAccounts.filter { it.role != BalanceAccountRole.SAVINGS }
        val otherWithPrimary =
            if (
                listedAccounts.none { it.id == BalanceAccounts.PRIMARY_ACCOUNT_ID } &&
                BalanceAccounts.isOpen(store.finance, BalanceAccounts.PRIMARY_ACCOUNT_ID)
            ) {
                val primaryView =
                    BalanceAccountView(
                        id = BalanceAccounts.PRIMARY_ACCOUNT_ID,
                        name = "",
                        role = BalanceAccountRole.BILLS,
                        order = 0,
                    )
                listOf(primaryView) + otherListed
            } else {
                otherListed
            }
        val otherAccounts =
            otherWithPrimary.map { account ->
                val entries = BalanceAccounts.activeEntries(store.finance, account.id)
                SavingsAccountRow(
                    account = account,
                    displayName = BalanceAccounts.displayName(account),
                    entries = entries,
                    trend = BalanceAccounts.trend(entries),
                )
            }
        val withBalance = accounts.mapNotNull { it.trend }
        val totalBalance =
            if (withBalance.isNotEmpty()) {
                MoneyMath.roundCents(withBalance.sumOf { it.latest.amount })
            } else {
                null
            }
        val latestDate = withBalance.maxOfOrNull { it.latest.date }
        val withPrevious = withBalance.filter { it.previous != null }
        val totalDelta =
            if (withPrevious.isNotEmpty()) {
                MoneyMath.roundCents(withPrevious.sumOf { it.delta })
            } else {
                null
            }
        val previousReferenceDate = withPrevious.mapNotNull { it.previous?.date }.maxOrNull()
        val monthlyAverage =
            PlanInsights.buildRecurringCostInsights(store, monthId, cycle, language).monthlyAverage
        val monthsCovered =
            when {
                totalBalance != null && monthlyAverage > 0.0 && totalBalance > 0.0 -> {
                    round((totalBalance / monthlyAverage) * 10.0) / 10.0
                }

                totalBalance == 0.0 && monthlyAverage > 0.0 -> {
                    0.0
                }

                else -> {
                    null
                }
            }

        // Conciliación estricta por ventana exacta `(baseline.date, latest.date]`: solo se propone
        // si todas las cuentas de ahorro con saldo tienen base y comparten ventana dentro del mes.
        val range = BudgetCycles.periodRange(monthId, cycle)
        val accountsWithBalance = accounts.filter { it.entries.isNotEmpty() }
        val windows =
            accountsWithBalance.mapNotNull { row ->
                val inMonth = row.entries.filter { it.date in range.start..range.end }
                val latestInMonth = inMonth.lastOrNull() ?: return@mapNotNull null
                val beforeMonth = row.entries.filter { it.date < range.start }
                val baseline =
                    beforeMonth.lastOrNull()
                        ?: inMonth.firstOrNull()?.takeIf { inMonth.size > 1 && it.date < latestInMonth.date }
                        ?: return@mapNotNull null
                Triple(baseline.date, latestInMonth.date, latestInMonth.amount - baseline.amount)
            }
        val allHaveWindow = accountsWithBalance.isNotEmpty() && windows.size == accountsWithBalance.size
        val sharedWindow =
            if (allHaveWindow) {
                val firstStart = windows.first().first
                val firstEnd = windows.first().second
                if (windows.all { it.first == firstStart && it.second == firstEnd }) {
                    firstStart to firstEnd
                } else {
                    null
                }
            } else {
                null
            }
        val reconciliationHint =
            if (sharedWindow != null) {
                val (winStart, winEnd) = sharedWindow
                val entriesInWindow =
                    store.finance.savingsEntries.values.filter {
                        it.deletedAt == null && it.date > winStart && it.date <= winEnd
                    }
                val loggedInWindow = MoneyMath.roundCents(entriesInWindow.sumOf { it.amount })
                val roundedAccountDelta = MoneyMath.roundCents(windows.sumOf { it.third })
                val diff = MoneyMath.roundCents(roundedAccountDelta - loggedInWindow)
                if (entriesInWindow.isNotEmpty() && abs(diff) >= 1.0) {
                    SavingsReconciliationHint(
                        accountDelta = roundedAccountDelta,
                        loggedNet = loggedInWindow,
                        diff = diff,
                        windowEnd = winEnd,
                    )
                } else {
                    null
                }
            } else {
                null
            }

        return SavingsVaultSummary(
            accounts = accounts,
            otherAccounts = otherAccounts,
            totalBalance = totalBalance,
            latestDate = latestDate,
            totalDelta = totalDelta,
            previousReferenceDate = previousReferenceDate,
            monthsOfFixedExpensesCovered = monthsCovered,
            reconciliationHint = reconciliationHint,
        )
    }
}
