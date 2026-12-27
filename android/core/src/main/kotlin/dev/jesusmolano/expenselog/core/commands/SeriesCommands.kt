package dev.jesusmolano.expenselog.core.commands

import dev.jesusmolano.expenselog.core.domain.BudgetCycles
import dev.jesusmolano.expenselog.core.domain.BudgetMonth
import dev.jesusmolano.expenselog.core.domain.Calendar
import dev.jesusmolano.expenselog.core.domain.OccurrenceKey
import dev.jesusmolano.expenselog.core.domain.Recurrence
import dev.jesusmolano.expenselog.core.domain.SeriesLifecycle
import dev.jesusmolano.expenselog.core.model.ExpenseAmountChange
import dev.jesusmolano.expenselog.core.model.ExpensePause
import dev.jesusmolano.expenselog.core.model.ExpenseStore
import dev.jesusmolano.expenselog.core.model.ExpenseTemplate
import dev.jesusmolano.expenselog.core.model.OccurrenceStatus
import dev.jesusmolano.expenselog.core.model.RecurrenceFrequency
import dev.jesusmolano.expenselog.core.util.IsoTimestamps
import dev.jesusmolano.expenselog.core.util.MoneyMath
import java.time.LocalDate

object SeriesCommands {
    /**
     * Updates a series atomically: when a new amount and scope are supplied, applies [setSeriesAmount]
     * first so past/paid charges keep their amount and overlapping `amountChanges` are cleared.
     */
    fun updateSeries(
        store: ExpenseStore,
        templateId: String,
        amountScope: SeriesAmountScope? = null,
        nextAmount: Double? = null,
        today: LocalDate = LocalDate.now(),
        transform: (ExpenseTemplate) -> ExpenseTemplate,
    ): ExpenseStore {
        val priced =
            if (amountScope != null && nextAmount != null) {
                setSeriesAmount(store, templateId, nextAmount, amountScope, today)
            } else {
                store
            }
        return ExpenseCommands.updateTemplate(priced, templateId, today, transform)
    }

    fun setSeriesAmount(
        store: ExpenseStore,
        templateId: String,
        amount: Double,
        scope: SeriesAmountScope = SeriesAmountScope.CURRENT,
        today: LocalDate = LocalDate.now(),
    ): ExpenseStore {
        val template = store.templates.firstOrNull { it.id == templateId } ?: return store
        if (!amount.isFinite() || amount <= 0.0) return store
        val active = BudgetMonth.activeBudgetMonth(store.finance, today.toString())
        val from =
            if (scope == SeriesAmountScope.NEXT) {
                BudgetCycles.periodStart(BudgetCycles.addMonthId(active.monthId, 1), active.cycle)
            } else {
                active.start
            }
        val kept = ExpenseCommands.keepAmountBeforeSeriesChange(store, templateId, amount, scope, today)
        val futureChanges = template.amountChanges?.filter { it.from > from }?.takeIf { it.isNotEmpty() }
        return ExpenseCommands.updateTemplate(kept, templateId, today) {
            it.copy(amount = MoneyMath.roundCents(amount), amountChanges = futureChanges)
        }
    }

    fun scheduleAmountChange(
        store: ExpenseStore,
        templateId: String,
        change: ExpenseAmountChange,
        today: LocalDate = LocalDate.now(),
    ): ExpenseStore {
        if (store.templates.none { it.id == templateId }) return store
        if (!Calendar.isValidDateOnly(change.from) || !change.amount.isFinite() || change.amount <= 0.0) return store
        val kept = keepPaidAmountsFrom(store, templateId, change.from, today)
        return ExpenseCommands.updateTemplate(kept, templateId, today) {
            it.copy(
                amountChanges = Recurrence.withAmountChange(it.amountChanges, change.copy(amount = MoneyMath.roundCents(change.amount))),
            )
        }
    }

    fun removeAmountChange(
        store: ExpenseStore,
        templateId: String,
        from: String,
        today: LocalDate = LocalDate.now(),
    ): ExpenseStore {
        val tpl = store.templates.firstOrNull { it.id == templateId } ?: return store
        if (tpl.amountChanges?.none { it.from == from } != false) return store
        val kept = keepPaidAmountsFrom(store, templateId, from, today)
        return ExpenseCommands.updateTemplate(kept, templateId, today) {
            it.copy(amountChanges = it.amountChanges?.filter { ch -> ch.from != from }?.takeIf { l -> l.isNotEmpty() })
        }
    }

    fun endSeries(
        store: ExpenseStore,
        templateId: String,
        lastChargeDate: String,
        today: LocalDate = LocalDate.now(),
    ): ExpenseStore {
        if (store.templates.none { it.id == templateId } || !Calendar.isValidDateOnly(lastChargeDate)) return store
        val lastPaid = SeriesLifecycle.latestPaidChargeDate(store, templateId, today)
        val endDate = if (lastPaid != null && lastPaid > lastChargeDate) lastPaid else lastChargeDate
        return ExpenseCommands.updateTemplate(store, templateId, today) { it.copy(endDate = endDate) }
    }

    fun reactivateSeries(
        store: ExpenseStore,
        templateId: String,
        today: LocalDate = LocalDate.now(),
    ): ExpenseStore {
        val tpl = store.templates.firstOrNull { it.id == templateId } ?: return store
        val endDate = tpl.endDate ?: return store
        if (tpl.recurrence.frequency == RecurrenceFrequency.ONCE) {
            return ExpenseCommands.updateTemplate(store, templateId, today) { it.copy(endDate = null) }
        }
        val yesterday = today.minusDays(1).toString()
        val gapFrom = if (Calendar.isValidDateOnly(endDate)) Calendar.parseDate(endDate).plusDays(1).toString() else null
        val pauses =
            if (gapFrom != null && gapFrom <= yesterday) {
                Recurrence.withPause(tpl.pauses, ExpensePause(gapFrom, yesterday))
            } else {
                tpl.pauses
            }
        return ExpenseCommands.updateTemplate(store, templateId, today) { it.copy(endDate = null, pauses = pauses) }
    }

    fun pauseSeries(
        store: ExpenseStore,
        templateId: String,
        pause: ExpensePause,
        today: LocalDate = LocalDate.now(),
    ): ExpenseStore {
        if (store.templates.none { it.id == templateId } || !Calendar.isValidDateOnly(pause.from)) return store
        if (pause.to != null && !Calendar.isValidDateOnly(pause.to)) return store
        val lastPaid = SeriesLifecycle.latestPaidChargeDate(store, templateId, today)
        val from =
            if (lastPaid != null && lastPaid >= pause.from) {
                Calendar.parseDate(lastPaid).plusDays(1).toString()
            } else {
                pause.from
            }
        if (pause.to != null && pause.to < from) return store
        return ExpenseCommands.updateTemplate(store, templateId, today) {
            it.copy(pauses = Recurrence.withPause(it.pauses, ExpensePause(from, pause.to)))
        }
    }

    fun resumeSeries(
        store: ExpenseStore,
        templateId: String,
        today: LocalDate = LocalDate.now(),
    ): ExpenseStore {
        val tpl = store.templates.firstOrNull { it.id == templateId } ?: return store
        if (tpl.pauses.isNullOrEmpty()) return store
        val nextPauses =
            if (tpl.recurrence.frequency == RecurrenceFrequency.ONCE) {
                tpl.pauses
                    .filter { !Recurrence.isPausedOn(listOf(it), tpl.startDate) }
                    .let { remaining -> Recurrence.resumePausesOn(remaining, today.toString()) }
                    .takeIf { it.isNotEmpty() }
            } else {
                Recurrence.resumePausesOn(tpl.pauses, today.toString()).takeIf { it.isNotEmpty() }
            }
        return ExpenseCommands.updateTemplate(store, templateId, today) {
            it.copy(pauses = nextPauses)
        }
    }

    fun removePause(
        store: ExpenseStore,
        templateId: String,
        from: String,
        today: LocalDate = LocalDate.now(),
    ): ExpenseStore {
        val tpl = store.templates.firstOrNull { it.id == templateId } ?: return store
        if (tpl.pauses?.none { it.from == from } != false) return store
        return ExpenseCommands.updateTemplate(store, templateId, today) {
            it.copy(pauses = it.pauses?.filter { p -> p.from != from }?.takeIf { l -> l.isNotEmpty() })
        }
    }

    private fun keepPaidAmountsFrom(
        store: ExpenseStore,
        templateId: String,
        from: String,
        today: LocalDate,
    ): ExpenseStore {
        val now = IsoTimestamps.now()
        return SeriesLifecycle
            .seriesOccurrencesFrom(store, templateId, from, today)
            .filter { it.status == OccurrenceStatus.PAID && it.record == null && it.override?.amount == null }
            .fold(store) { acc, occ ->
                OccurrenceOverrides.upsert(
                    acc,
                    OccurrenceKey(occ.template.id, occ.occurrenceDate),
                    OverridePatch(setAmount = true, amount = occ.template.amount),
                    defaultStatus = occ.status,
                    now = now,
                )
            }
    }
}
