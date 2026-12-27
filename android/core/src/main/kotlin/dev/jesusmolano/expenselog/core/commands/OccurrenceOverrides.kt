package dev.jesusmolano.expenselog.core.commands

import dev.jesusmolano.expenselog.core.domain.Calendar
import dev.jesusmolano.expenselog.core.domain.OccurrenceKey
import dev.jesusmolano.expenselog.core.domain.Overrides
import dev.jesusmolano.expenselog.core.domain.Recurrence
import dev.jesusmolano.expenselog.core.model.ExpenseOccurrenceOverride
import dev.jesusmolano.expenselog.core.model.ExpenseStore
import dev.jesusmolano.expenselog.core.model.ExpenseTemplate
import dev.jesusmolano.expenselog.core.model.OccurrenceStatus
import dev.jesusmolano.expenselog.core.util.IsoTimestamps
import java.time.LocalDate

data class OverridePatch(
    val setDueDate: Boolean = false,
    val dueDate: String? = null,
    val setSortOrder: Boolean = false,
    val sortOrder: Int? = null,
    val setStatus: Boolean = false,
    val status: OccurrenceStatus = OccurrenceStatus.DUE,
    val setName: Boolean = false,
    val name: String? = null,
    val setAmount: Boolean = false,
    val amount: Double? = null,
    val setCategoryId: Boolean = false,
    val categoryId: String? = null,
    val setPaidAt: Boolean = false,
    val paidAt: String? = null,
    val setAmountPaid: Boolean = false,
    val amountPaid: Double? = null,
    val setNote: Boolean = false,
    val note: String? = null,
    val setReminderDismissedAt: Boolean = false,
    val reminderDismissedAt: String? = null,
    val setReminderDismissedChargeDate: Boolean = false,
    val reminderDismissedChargeDate: String? = null,
)

object OccurrenceOverrides {
    private fun statusRank(status: OccurrenceStatus): Int =
        when (status) {
            OccurrenceStatus.DUE -> 0
            OccurrenceStatus.SKIPPED -> 1
            OccurrenceStatus.PAID -> 2
        }

    fun upsert(
        store: ExpenseStore,
        key: OccurrenceKey,
        patch: OverridePatch,
        defaultStatus: OccurrenceStatus = OccurrenceStatus.DUE,
        now: String = IsoTimestamps.now(),
    ): ExpenseStore {
        val keyId = Overrides.occurrenceKeyOf(key)
        val id = Overrides.overrideIdFor(key)
        val matches = store.overrides.filter { Overrides.occurrenceKeyOf(it) == keyId }
        val existing = matches.reduceOrNull { winner, ovr -> Overrides.pickWinningOverride(winner, ovr) }

        val nextStatus = if (patch.setStatus) patch.status else (existing?.status ?: defaultStatus)
        val nextDueDate = if (patch.setDueDate) patch.dueDate else existing?.dueDate
        val nextSortOrder = if (patch.setSortOrder) patch.sortOrder else existing?.sortOrder
        val nextName = if (patch.setName) patch.name else existing?.name
        val nextAmount = if (patch.setAmount) patch.amount else existing?.amount
        val nextCategoryId = if (patch.setCategoryId) patch.categoryId else existing?.categoryId
        val nextPaidAt = if (patch.setPaidAt) patch.paidAt else existing?.paidAt
        val nextAmountPaid = if (patch.setAmountPaid) patch.amountPaid else existing?.amountPaid
        val nextNote = if (patch.setNote) patch.note else existing?.note
        val nextDismissedAt = if (patch.setReminderDismissedAt) patch.reminderDismissedAt else existing?.reminderDismissedAt
        val nextDismissedCharge =
            if (patch.setReminderDismissedChargeDate) patch.reminderDismissedChargeDate else existing?.reminderDismissedChargeDate

        val statusChanged = Overrides.statusChangedBetween(existing, nextStatus, nextPaidAt, nextAmountPaid)
        val next =
            ExpenseOccurrenceOverride(
                id = id,
                userId = existing?.userId ?: "demo",
                templateId = key.templateId,
                occurrenceDate = key.occurrenceDate,
                dueDate = nextDueDate,
                sortOrder = nextSortOrder,
                status = nextStatus,
                name = nextName,
                amount = nextAmount,
                categoryId = nextCategoryId,
                paidAt = nextPaidAt,
                amountPaid = nextAmountPaid,
                note = nextNote,
                reminderDismissedAt = nextDismissedAt,
                reminderDismissedChargeDate = nextDismissedCharge,
                updatedAt = now,
                statusUpdatedAt =
                    if (statusChanged) {
                        now
                    } else {
                        existing?.statusUpdatedAt ?: existing?.updatedAt ?: Overrides.NO_STATUS_DECISION
                    },
                extras = existing?.extras ?: dev.jesusmolano.expenselog.core.model.EmptyJsonObject,
            )

        val replacedIds = matches.map { it.id }.filter { it != id }
        val nextDeleted =
            if (replacedIds.isEmpty()) {
                store.deleted
            } else {
                store.deleted.copy(overrides = (store.deleted.overrides + replacedIds).distinct())
            }
        return store.copy(
            overrides = store.overrides.filter { Overrides.occurrenceKeyOf(it) != keyId } + next,
            deleted = nextDeleted,
        )
    }

    fun scheduleChanged(
        previous: ExpenseTemplate,
        next: ExpenseTemplate,
    ): Boolean =
        previous.dueDay != next.dueDay ||
            previous.startDate != next.startDate ||
            previous.recurrence != next.recurrence

    fun rekeyOverridesForTemplateChange(
        store: ExpenseStore,
        previous: ExpenseTemplate,
        next: ExpenseTemplate,
        today: LocalDate = LocalDate.now(),
    ): ExpenseStore = if (!scheduleChanged(previous, next)) store else rekeyOpenOverrides(store, next, today)

    fun reconcileOrphanOverrides(
        store: ExpenseStore,
        today: LocalDate = LocalDate.now(),
    ): ExpenseStore {
        val openFrom = today.withDayOfMonth(1).toString()
        val candidates =
            store.overrides
                .filter { it.occurrenceDate >= openFrom && !Overrides.isNeutralOverride(it) }
                .map { it.templateId }
                .toSet()
        if (candidates.isEmpty()) return store
        return store.templates
            .filter { it.id in candidates }
            .fold(store) { acc, template -> rekeyOpenOverrides(acc, template, today) }
    }

    private fun rekeyOpenOverrides(
        store: ExpenseStore,
        template: ExpenseTemplate,
        today: LocalDate,
    ): ExpenseStore {
        val openFrom = today.withDayOfMonth(1).toString()
        val now = IsoTimestamps.now()
        var result = store
        for (override in store.overrides) {
            if (override.templateId != template.id ||
                override.occurrenceDate < openFrom ||
                Overrides.isNeutralOverride(override)
            ) {
                continue
            }
            val month = Calendar.parseDate(override.occurrenceDate)
            val monthStart = month.withDayOfMonth(1).toString()
            val monthEnd = month.withDayOfMonth(month.lengthOfMonth()).toString()
            val scheduledWithoutLifecycle =
                Recurrence.generateTemplateDates(
                    template.copy(endDate = null, pauses = null),
                    monthStart,
                    monthEnd,
                )
            if (override.occurrenceDate in scheduledWithoutLifecycle) continue
            val targets = Recurrence.generateTemplateDates(template, monthStart, monthEnd)
            val target = targets.singleOrNull() ?: continue
            if (target == override.occurrenceDate) continue

            val targetExisting =
                result.overrides.firstOrNull {
                    it.templateId == template.id && it.occurrenceDate == target
                }
            if (targetExisting == null ||
                Overrides.isNeutralOverride(targetExisting) ||
                statusRank(override.status) > statusRank(targetExisting.status)
            ) {
                result =
                    upsert(
                        result,
                        OccurrenceKey(template.id, target),
                        OverridePatch(
                            setDueDate = true,
                            dueDate = override.dueDate?.takeIf { it != target },
                            setSortOrder = true,
                            sortOrder = override.sortOrder,
                            setStatus = true,
                            status = override.status,
                            setName = true,
                            name = override.name,
                            setAmount = true,
                            amount = override.amount,
                            setCategoryId = true,
                            categoryId = override.categoryId,
                            setPaidAt = true,
                            paidAt = override.paidAt,
                            setAmountPaid = true,
                            amountPaid = override.amountPaid,
                            setNote = true,
                            note = override.note,
                            setReminderDismissedAt = true,
                            reminderDismissedAt = override.reminderDismissedAt,
                            setReminderDismissedChargeDate = true,
                            reminderDismissedChargeDate = override.reminderDismissedChargeDate,
                        ),
                        now = now,
                    )
            }
            result = neutralize(result, OccurrenceKey(override.templateId, override.occurrenceDate), now)
        }
        return result
    }

    private fun neutralize(
        store: ExpenseStore,
        key: OccurrenceKey,
        now: String,
    ): ExpenseStore {
        val keyId = Overrides.occurrenceKeyOf(key)
        val existing = store.overrides.firstOrNull { Overrides.occurrenceKeyOf(it) == keyId }
        val neutral =
            ExpenseOccurrenceOverride(
                id = Overrides.overrideIdFor(key),
                userId = existing?.userId ?: "demo",
                templateId = key.templateId,
                occurrenceDate = key.occurrenceDate,
                status = OccurrenceStatus.DUE,
                updatedAt = now,
                statusUpdatedAt = now,
            )
        return store.copy(overrides = store.overrides.filter { Overrides.occurrenceKeyOf(it) != keyId } + neutral)
    }
}
