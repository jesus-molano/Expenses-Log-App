package dev.jesusmolano.expenselog.core.domain

import dev.jesusmolano.expenselog.core.model.ExpenseOccurrenceOverride
import dev.jesusmolano.expenselog.core.model.OccurrenceStatus

data class OccurrenceKey(
    val templateId: String,
    val occurrenceDate: String,
)

object Overrides {
    const val NO_STATUS_DECISION = "1970-01-01T00:00:00.000Z"

    fun overrideIdFor(key: OccurrenceKey): String = "ovr:${key.templateId}:${key.occurrenceDate}"

    fun overrideIdFor(
        templateId: String,
        occurrenceDate: String,
    ): String = "ovr:$templateId:$occurrenceDate"

    fun occurrenceKeyOf(
        templateId: String,
        occurrenceDate: String,
    ): String = "$templateId:$occurrenceDate"

    fun occurrenceKeyOf(override: ExpenseOccurrenceOverride): String = "${override.templateId}:${override.occurrenceDate}"

    fun occurrenceKeyOf(key: OccurrenceKey): String = "${key.templateId}:${key.occurrenceDate}"

    private fun statusRank(status: OccurrenceStatus): Int =
        when (status) {
            OccurrenceStatus.DUE -> 0
            OccurrenceStatus.SKIPPED -> 1
            OccurrenceStatus.PAID -> 2
        }

    fun isNeutralOverride(override: ExpenseOccurrenceOverride): Boolean =
        override.status == OccurrenceStatus.DUE &&
            override.dueDate == null &&
            override.sortOrder == null &&
            override.name == null &&
            override.amount == null &&
            override.categoryId == null &&
            override.paidAt == null &&
            override.amountPaid == null &&
            override.note == null &&
            override.reminderDismissedAt == null &&
            override.reminderDismissedChargeDate == null

    fun statusChangedBetween(
        previous: ExpenseOccurrenceOverride?,
        nextStatus: OccurrenceStatus,
        nextPaidAt: String?,
        nextAmountPaid: Double?,
    ): Boolean {
        val beforeStatus = previous?.status ?: OccurrenceStatus.DUE
        val beforePaidAt = previous?.paidAt
        val beforeAmountPaid = previous?.amountPaid
        return beforeStatus != nextStatus || beforePaidAt != nextPaidAt || beforeAmountPaid != nextAmountPaid
    }

    private fun laterOf(
        a: ExpenseOccurrenceOverride,
        b: ExpenseOccurrenceOverride,
        changedAt: (ExpenseOccurrenceOverride) -> String,
    ): ExpenseOccurrenceOverride {
        val aChanged = changedAt(a)
        val bChanged = changedAt(b)
        if (aChanged != bChanged) return if (aChanged > bChanged) a else b
        return if (statusRank(a.status) > statusRank(b.status)) a else b
    }

    fun pickWinningOverride(
        a: ExpenseOccurrenceOverride,
        b: ExpenseOccurrenceOverride,
    ): ExpenseOccurrenceOverride {
        val latest = laterOf(a, b) { it.updatedAt ?: "" }
        val statusSource = laterOf(a, b) { it.statusUpdatedAt ?: it.updatedAt ?: "" }
        if (latest === statusSource) return latest

        return latest.copy(
            status = statusSource.status,
            paidAt = statusSource.paidAt,
            amountPaid = statusSource.amountPaid,
            statusUpdatedAt = statusSource.statusUpdatedAt ?: statusSource.updatedAt ?: NO_STATUS_DECISION,
        )
    }

    fun dedupeOverrides(
        overrides: List<ExpenseOccurrenceOverride>,
        deletedIds: Collection<String> = emptyList(),
    ): List<ExpenseOccurrenceOverride> {
        val deleted = deletedIds.toSet()
        val byKey = LinkedHashMap<String, ExpenseOccurrenceOverride>()

        for (override in overrides) {
            if (override.id in deleted) continue
            val key = occurrenceKeyOf(override)
            val existing = byKey[key]
            byKey[key] = if (existing != null) pickWinningOverride(existing, override) else override
        }

        return byKey.values.map { override ->
            val deterministicId = overrideIdFor(override.templateId, override.occurrenceDate)
            if (override.id == deterministicId) override else override.copy(id = deterministicId)
        }
    }
}
