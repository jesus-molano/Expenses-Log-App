package dev.jesusmolano.expenselog.core.commands

import dev.jesusmolano.expenselog.core.domain.BudgetCycles
import dev.jesusmolano.expenselog.core.domain.Calendar
import dev.jesusmolano.expenselog.core.domain.Finance
import dev.jesusmolano.expenselog.core.model.BalanceCheckin
import dev.jesusmolano.expenselog.core.model.BudgetCycleAnchor
import dev.jesusmolano.expenselog.core.model.BudgetCycleSetting
import dev.jesusmolano.expenselog.core.model.ExpenseStore
import dev.jesusmolano.expenselog.core.model.MonthClosure
import dev.jesusmolano.expenselog.core.model.MonthlySalarySettings
import dev.jesusmolano.expenselog.core.model.MonthlySavingsContribution
import dev.jesusmolano.expenselog.core.model.MonthlySavingsTarget
import dev.jesusmolano.expenselog.core.model.SalaryExtraPaySettings
import dev.jesusmolano.expenselog.core.model.SalaryReceipt
import dev.jesusmolano.expenselog.core.model.SavingsEntry
import dev.jesusmolano.expenselog.core.util.IsoTimestamps
import dev.jesusmolano.expenselog.core.util.MoneyMath
import java.time.Instant
import java.util.UUID

enum class SalaryScope { MONTH, FROM_MONTH }

object FinanceCommands {
    fun updateMoneySettings(
        store: ExpenseStore,
        monthId: String,
        salaryAmount: Double,
        salaryDay: Int,
        savingsTarget: Double,
        now: Instant = Instant.now(),
    ): ExpenseStore {
        val id = Finance.toMonthId(monthId)
        val stamp = IsoTimestamps.format(now)
        return store.copy(
            finance =
            store.finance.copy(
                monthlySalary =
                store.finance.monthlySalary + (
                    id to
                        MonthlySalarySettings(
                            amount = maxOf(MoneyMath.roundCents(salaryAmount), 0.0),
                            dayOfMonth = salaryDay.coerceIn(1, 31),
                            updatedAt = stamp,
                        )
                    ),
                monthlySavingsTargets =
                store.finance.monthlySavingsTargets + (
                    id to
                        MonthlySavingsTarget(
                            amount = maxOf(MoneyMath.roundCents(savingsTarget), 0.0),
                            updatedAt = stamp,
                        )
                    ),
            ),
        )
    }

    fun updateMonthlySalary(
        store: ExpenseStore,
        monthId: String,
        salaryAmount: Double,
        salaryDay: Int,
        scope: SalaryScope = SalaryScope.FROM_MONTH,
        now: Instant = Instant.now(),
    ): ExpenseStore {
        val id = Finance.toMonthId(monthId)
        val stamp = IsoTimestamps.format(now)
        val nextMap = store.finance.monthlySalary.toMutableMap()
        val salary =
            MonthlySalarySettings(
                amount = maxOf(MoneyMath.roundCents(salaryAmount), 0.0),
                dayOfMonth = salaryDay.coerceIn(1, 31),
                updatedAt = stamp,
            )
        if (scope == SalaryScope.MONTH) {
            var following = BudgetCycles.addMonthId(id, 1)
            while (store.finance.monthlySalary[following]?.onlyThisMonth == true) {
                following = BudgetCycles.addMonthId(following, 1)
            }
            val before = Finance.getMonthlySalarySettings(store.finance, following)
            nextMap[id] = salary.copy(onlyThisMonth = true)
            val after = Finance.getMonthlySalarySettings(nextMap, following)
            if (following !in store.finance.monthlySalary &&
                (after.amount != before.amount || after.dayOfMonth != before.dayOfMonth)
            ) {
                nextMap[following] = MonthlySalarySettings(before.amount, before.dayOfMonth, stamp)
            }
        } else {
            nextMap[id] = salary
        }
        return store.copy(finance = store.finance.copy(monthlySalary = nextMap))
    }

    fun updateSavingsTarget(
        store: ExpenseStore,
        monthId: String,
        target: Double,
        now: Instant = Instant.now(),
    ): ExpenseStore {
        val id = Finance.toMonthId(monthId)
        val stamp = IsoTimestamps.format(now)
        return store.copy(
            finance =
            store.finance.copy(
                monthlySavingsTargets =
                store.finance.monthlySavingsTargets + (
                    id to MonthlySavingsTarget(maxOf(MoneyMath.roundCents(target), 0.0), stamp)
                    ),
            ),
        )
    }

    /**
     * Añade un apunte incremental de ahorro (negativo = retirada) y sincroniza la suma derivada en
     * `monthlySavingsContributions`. El mes se deriva siempre de `date` según el ciclo activo.
     */
    fun addSavingsEntry(
        store: ExpenseStore,
        @Suppress("UNUSED_PARAMETER") monthId: String,
        date: String,
        amount: Double,
        note: String? = null,
        id: String = "sav-${UUID.randomUUID()}",
        now: Instant = Instant.now(),
    ): ExpenseStore {
        val rounded = MoneyMath.roundCents(amount)
        if (!rounded.isFinite() || rounded == 0.0 || !Calendar.isValidDateOnly(date)) return store
        val resolvedMonth = BudgetCycles.periodIdOf(date, BudgetCycles.resolve(store.finance))
        val stamp = IsoTimestamps.format(now)
        val entry =
            SavingsEntry(
                id = id,
                monthId = resolvedMonth,
                date = date,
                amount = rounded,
                note = note?.trim()?.takeIf { it.isNotEmpty() },
                createdAt = stamp,
                updatedAt = stamp,
            )
        return syncDerivedContribution(
            store.copy(finance = store.finance.copy(savingsEntries = store.finance.savingsEntries + (id to entry))),
            resolvedMonth,
            stamp,
        )
    }

    /**
     * Actualiza un apunte de ahorro. Si la fecha no cambia, conserva su `monthId` original (evita
     * mover apuntes heredados al editar solo nota o importe). Si cambia a otro mes del ciclo, deja
     * una lápida en el mes de origen y crea un nuevo apunte en el destino para que el merge entre
     * dispositivos no confunda la bajada del mes origen con una edición de la web.
     */
    fun updateSavingsEntry(
        store: ExpenseStore,
        entryId: String,
        date: String,
        amount: Double,
        note: String?,
        now: Instant = Instant.now(),
        movedEntryId: String = "sav-${UUID.randomUUID()}",
    ): ExpenseStore {
        val existing = store.finance.savingsEntries[entryId] ?: return store
        val rounded = MoneyMath.roundCents(amount)
        if (!rounded.isFinite() || rounded == 0.0 || !Calendar.isValidDateOnly(date)) return store
        val targetMonth =
            if (date == existing.date) {
                existing.monthId
            } else {
                BudgetCycles.periodIdOf(date, BudgetCycles.resolve(store.finance))
            }
        val stamp = IsoTimestamps.after(existing.updatedAt, now)
        val cleanNote = note?.trim()?.takeIf { it.isNotEmpty() }

        if (targetMonth == existing.monthId) {
            val updated =
                existing.copy(
                    date = date,
                    amount = rounded,
                    note = cleanNote,
                    updatedAt = stamp,
                    deletedAt = null,
                )
            return syncDerivedContribution(
                store.copy(finance = store.finance.copy(savingsEntries = store.finance.savingsEntries + (entryId to updated))),
                existing.monthId,
                stamp,
            )
        }

        val tombstonedOld = existing.copy(deletedAt = stamp, updatedAt = stamp)
        val createdNew =
            SavingsEntry(
                id = movedEntryId,
                monthId = targetMonth,
                date = date,
                amount = rounded,
                note = cleanNote,
                createdAt = stamp,
                updatedAt = stamp,
            )
        val withBoth =
            store.copy(
                finance =
                store.finance.copy(
                    savingsEntries =
                    store.finance.savingsEntries + (entryId to tombstonedOld) + (movedEntryId to createdNew),
                ),
            )
        val afterOrigin = syncDerivedContribution(withBoth, existing.monthId, stamp)
        return syncDerivedContribution(afterOrigin, targetMonth, stamp)
    }

    fun deleteSavingsEntry(
        store: ExpenseStore,
        entryId: String,
        now: Instant = Instant.now(),
    ): ExpenseStore {
        val existing = store.finance.savingsEntries[entryId] ?: return store
        if (existing.deletedAt != null) return store
        val stamp = IsoTimestamps.after(existing.updatedAt, now)
        val tombstoned = existing.copy(deletedAt = stamp, updatedAt = stamp)
        return syncDerivedContribution(
            store.copy(finance = store.finance.copy(savingsEntries = store.finance.savingsEntries + (entryId to tombstoned))),
            existing.monthId,
            stamp,
        )
    }

    fun restoreSavingsEntry(
        store: ExpenseStore,
        previous: SavingsEntry,
        now: Instant = Instant.now(),
    ): ExpenseStore {
        val current = store.finance.savingsEntries[previous.id]
        val stamp = IsoTimestamps.after(current?.updatedAt ?: previous.updatedAt, now)
        val restored = previous.copy(updatedAt = stamp)
        val afterPrevious =
            syncDerivedContribution(
                store.copy(finance = store.finance.copy(savingsEntries = store.finance.savingsEntries + (previous.id to restored))),
                previous.monthId,
                stamp,
            )
        return if (current != null && current.monthId != previous.monthId) {
            syncDerivedContribution(afterPrevious, current.monthId, stamp)
        } else {
            afterPrevious
        }
    }

    private fun syncDerivedContribution(
        store: ExpenseStore,
        monthId: String,
        stamp: String,
    ): ExpenseStore {
        val active =
            store.finance.savingsEntries.values
                .filter { it.monthId == monthId && it.deletedAt == null }
        val total = MoneyMath.roundCents(active.sumOf { it.amount }).coerceAtLeast(0.0)
        val existing = store.finance.monthlySavingsContributions[monthId]
        val nextContributions = store.finance.monthlySavingsContributions.toMutableMap()
        val nextDeletedIds = store.deleted.savingsContributions.toMutableList()
        if (total <= 0.0) {
            nextContributions.remove(monthId)
            existing?.id?.let { if (it !in nextDeletedIds) nextDeletedIds += it }
        } else {
            val id = existing?.id ?: "saving:$monthId"
            val latestDate = active.maxByOrNull { it.date }?.date ?: stamp.take(10)
            val createdAt = existing?.createdAt ?: active.minOfOrNull { it.createdAt } ?: stamp
            nextContributions[monthId] =
                MonthlySavingsContribution(
                    id = id,
                    userId = existing?.userId ?: "demo",
                    monthId = monthId,
                    amount = total,
                    transferredAt = latestDate,
                    source = "manual",
                    createdAt = createdAt,
                    updatedAt = stamp,
                )
            nextDeletedIds.remove(id)
        }
        return store.copy(
            finance = store.finance.copy(monthlySavingsContributions = nextContributions),
            deleted = store.deleted.copy(savingsContributions = nextDeletedIds),
        )
    }

    fun updateSalaryExtraPay(
        store: ExpenseStore,
        monthId: String,
        months: List<Int>,
        amount: Double?,
        now: Instant = Instant.now(),
    ): ExpenseStore {
        val id = Finance.toMonthId(monthId)
        val cleanMonths = months.filter { it in 1..12 }.distinct().sorted()
        val cleanAmount = amount?.takeIf { it.isFinite() && it > 0.0 }?.let { MoneyMath.roundCents(it) }
        val stamp = IsoTimestamps.format(now)
        return store.copy(
            finance =
            store.finance.copy(
                salaryExtraPays =
                store.finance.salaryExtraPays + (
                    id to SalaryExtraPaySettings(cleanMonths, cleanAmount, stamp)
                    ),
            ),
        )
    }

    fun recordSalaryReceipt(
        store: ExpenseStore,
        monthId: String,
        amount: Double,
        receivedOn: String,
        now: Instant = Instant.now(),
    ): ExpenseStore {
        val id = Finance.toMonthId(monthId)
        if (!amount.isFinite() || amount < 0.0 || !Calendar.isValidDateOnly(receivedOn)) return store
        val prev = store.finance.salaryReceipts[id]
        return store.copy(
            finance =
            store.finance.copy(
                salaryReceipts =
                store.finance.salaryReceipts + (
                    id to SalaryReceipt(MoneyMath.roundCents(amount), receivedOn, IsoTimestamps.after(prev?.updatedAt, now))
                    ),
            ),
        )
    }

    fun undoSalaryReceipt(
        store: ExpenseStore,
        monthId: String,
        now: Instant = Instant.now(),
    ): ExpenseStore {
        val id = Finance.toMonthId(monthId)
        val prev = store.finance.salaryReceipts[id] ?: return store
        if (prev.undone == true) return store
        return store.copy(
            finance =
            store.finance.copy(
                salaryReceipts =
                store.finance.salaryReceipts + (
                    id to prev.copy(undone = true, updatedAt = IsoTimestamps.after(prev.updatedAt, now))
                    ),
            ),
        )
    }

    fun addIncomeEvent(
        store: ExpenseStore,
        name: String,
        amount: Double,
        receivedAt: String,
        note: String? = null,
    ): ExpenseStore {
        val event = Finance.createIncomeEvent(name, MoneyMath.roundCents(amount), receivedAt, note)
        return store.copy(finance = store.finance.copy(incomeEvents = listOf(event) + store.finance.incomeEvents))
    }

    fun updateIncomeEvent(
        store: ExpenseStore,
        eventId: String,
        name: String,
        amount: Double,
        receivedAt: String,
        note: String? = null,
        now: Instant = Instant.now(),
    ): ExpenseStore {
        val existing = store.finance.incomeEvents.firstOrNull { it.id == eventId } ?: return store
        val cleanName = name.trim()
        val rounded = MoneyMath.roundCents(amount)
        if (cleanName.isEmpty() || !rounded.isFinite() || rounded <= 0.0 || !Calendar.isValidDateOnly(receivedAt)) return store
        val stamp = IsoTimestamps.after(existing.updatedAt, now)
        val updated =
            existing.copy(
                name = cleanName,
                amount = rounded,
                receivedAt = receivedAt,
                note = note?.trim()?.takeIf { it.isNotEmpty() },
                updatedAt = stamp,
            )
        return store.copy(
            finance =
            store.finance.copy(
                incomeEvents = store.finance.incomeEvents.map { if (it.id == eventId) updated else it },
            ),
        )
    }

    fun deleteIncomeEvent(
        store: ExpenseStore,
        eventId: String,
    ): ExpenseStore = store.copy(
        finance = store.finance.copy(incomeEvents = store.finance.incomeEvents.filter { it.id != eventId }),
        deleted = store.deleted.copy(incomeEvents = (store.deleted.incomeEvents + eventId).distinct()),
    )

    fun restoreIncomeEvent(
        store: ExpenseStore,
        previous: dev.jesusmolano.expenselog.core.model.IncomeEvent,
        now: Instant = Instant.now(),
    ): ExpenseStore {
        val current = store.finance.incomeEvents.firstOrNull { it.id == previous.id }
        val stamp = IsoTimestamps.after(current?.updatedAt ?: previous.updatedAt, now)
        val restored = previous.copy(updatedAt = stamp)
        val nextList =
            if (current != null) {
                store.finance.incomeEvents.map { if (it.id == previous.id) restored else it }
            } else {
                listOf(restored) + store.finance.incomeEvents
            }
        return store.copy(
            finance = store.finance.copy(incomeEvents = nextList),
            deleted = store.deleted.copy(incomeEvents = store.deleted.incomeEvents.filter { it != previous.id }),
        )
    }

    fun closeMonth(
        store: ExpenseStore,
        monthId: String,
        now: Instant = Instant.now(),
    ): ExpenseStore {
        val prev = store.finance.monthClosures[monthId]
        val stamp = IsoTimestamps.after(lastClosureChange(prev), now)
        return store.copy(
            finance = store.finance.copy(monthClosures = store.finance.monthClosures + (monthId to MonthClosure(stamp, stamp))),
        )
    }

    fun reopenMonth(
        store: ExpenseStore,
        monthId: String,
        now: Instant = Instant.now(),
    ): ExpenseStore {
        val prev = store.finance.monthClosures[monthId] ?: return store
        val stamp = IsoTimestamps.after(lastClosureChange(prev), now)
        return store.copy(
            finance =
            store.finance.copy(
                monthClosures = store.finance.monthClosures + (monthId to prev.copy(reopenedAt = stamp, updatedAt = stamp)),
            ),
        )
    }

    private fun lastClosureChange(closure: MonthClosure?): String? {
        if (closure == null) return null
        return listOfNotNull(closure.updatedAt, closure.closedAt, closure.reopenedAt).maxOrNull()
    }

    fun updateBudgetCycle(
        store: ExpenseStore,
        anchor: BudgetCycleAnchor,
        now: Instant = Instant.now(),
    ): ExpenseStore {
        val current = store.finance.budgetCycle
        if ((current?.anchor ?: BudgetCycleAnchor.CALENDAR) == anchor) return store
        return store.copy(
            finance =
            store.finance.copy(
                budgetCycle = BudgetCycleSetting(anchor, IsoTimestamps.after(current?.updatedAt, now)),
            ),
        )
    }

    fun recordBalance(
        store: ExpenseStore,
        date: String,
        amount: Double,
        now: Instant = Instant.now(),
    ): ExpenseStore {
        val rounded = MoneyMath.roundCents(amount)
        if (!Calendar.isValidDateOnly(date) || !rounded.isFinite()) return store
        val existing = store.finance.balanceCheckins[date]
        return store.copy(
            finance =
            store.finance.copy(
                balanceCheckins =
                store.finance.balanceCheckins + (date to BalanceCheckin(rounded, IsoTimestamps.after(existing?.updatedAt, now))),
            ),
        )
    }

    fun deleteBalance(
        store: ExpenseStore,
        date: String,
        now: Instant = Instant.now(),
    ): ExpenseStore {
        val existing = store.finance.balanceCheckins[date] ?: return store
        if (existing.deletedAt != null) return store
        val stamp = IsoTimestamps.after(existing.updatedAt, now)
        return store.copy(
            finance =
            store.finance.copy(
                balanceCheckins = store.finance.balanceCheckins + (date to existing.copy(deletedAt = stamp, updatedAt = stamp)),
            ),
        )
    }
}
