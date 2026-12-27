package dev.jesusmolano.expenselog.core.store

import dev.jesusmolano.expenselog.core.domain.Overrides
import dev.jesusmolano.expenselog.core.model.ExpenseStore
import dev.jesusmolano.expenselog.core.model.OccurrenceStatus
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

enum class SnapshotReason(
    val wire: String,
) {
    DAILY("daily"),
    BEFORE_IMPORT("before-import"),
    BEFORE_RESTORE("before-restore"),
    BEFORE_CLEAR("before-clear"),
    MANUAL("manual"),
}

data class StoreSummary(
    val expenses: Int,
    val payments: Int,
    val incomeEvents: Int,
)

data class SnapshotMeta(
    val id: String,
    val createdAt: String,
    val reason: SnapshotReason,
    val hash: String,
    val summary: StoreSummary,
)

object SnapshotPolicy {
    const val LIMIT_DAILY = 7
    const val LIMIT_OTHER = 5

    fun summarize(store: ExpenseStore): StoreSummary {
        val paidKeys = mutableSetOf<String>()
        val overrideKeys = mutableSetOf<String>()
        for (override in store.overrides) {
            val key = Overrides.occurrenceKeyOf(override)
            overrideKeys += key
            if (override.status == OccurrenceStatus.PAID) paidKeys += key
        }
        for (record in store.occurrenceRecords) {
            val key = Overrides.occurrenceKeyOf(record.templateId, record.occurrenceDate)
            if (record.status == OccurrenceStatus.PAID && key !in overrideKeys) paidKeys += key
        }
        return StoreSummary(store.templates.size, paidKeys.size, store.finance.incomeEvents.size)
    }

    /** FNV-1a 32 bits sin preferencias (cambiar tema no genera copia diaria nueva). */
    fun hashStoreContent(store: ExpenseStore): String {
        val stripped = store.copy(preferences = store.preferences.copy(themeRaw = "", reminders = null))
        val content = StoreCodec.encodeStore(stripped)
        var hash = 0x811c9dc5u
        for (ch in content) {
            hash = hash xor ch.code.toUInt()
            hash *= 0x01000193u
        }
        return hash.toString(16).padStart(8, '0')
    }

    fun shouldTakeDaily(
        snapshots: List<SnapshotMeta>,
        today: LocalDate,
        hash: String,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): Boolean {
        val latest = snapshots.maxByOrNull { it.createdAt }
        val tookToday =
            snapshots.any {
                it.reason == SnapshotReason.DAILY &&
                    runCatching { Instant.parse(it.createdAt).atZone(zoneId).toLocalDate() == today }.getOrDefault(false)
            }
        return !tookToday && latest?.hash != hash
    }

    fun idsToPrune(snapshots: List<SnapshotMeta>): List<String> {
        val sorted = snapshots.sortedByDescending { it.createdAt }
        val daily = sorted.filter { it.reason == SnapshotReason.DAILY }.drop(LIMIT_DAILY)
        val other = sorted.filter { it.reason != SnapshotReason.DAILY }.drop(LIMIT_OTHER)
        return (daily + other).map { it.id }
    }
}
