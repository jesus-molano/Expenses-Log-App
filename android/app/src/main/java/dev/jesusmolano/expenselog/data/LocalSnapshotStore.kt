package dev.jesusmolano.expenselog.data

import dev.jesusmolano.expenselog.core.model.ExpenseStore
import dev.jesusmolano.expenselog.core.store.SnapshotMeta
import dev.jesusmolano.expenselog.core.store.SnapshotPolicy
import dev.jesusmolano.expenselog.core.store.SnapshotReason
import dev.jesusmolano.expenselog.core.store.StoreCodec
import dev.jesusmolano.expenselog.core.store.StoreNormalization
import dev.jesusmolano.expenselog.core.store.StoreSummary
import dev.jesusmolano.expenselog.core.util.IsoTimestamps
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID

/**
 * Instantáneas locales en `filesDir/snapshots/` (7 diarias + 5 de seguridad) con dedupe FNV-1a.
 */
class LocalSnapshotStore(
    private val snapshotsDir: File,
    private val zoneId: () -> ZoneId = { ZoneId.systemDefault() },
) {
    private val indexFile = File(snapshotsDir, INDEX_FILE)
    private val lock = Any()

    fun list(): List<SnapshotMeta> =
        synchronized(lock) {
            readIndexLocked().sortedByDescending { it.createdAt }
        }

    fun saveIfNeeded(
        store: ExpenseStore,
        reason: SnapshotReason,
        now: Instant = Instant.now(),
        today: LocalDate = now.atZone(zoneId()).toLocalDate(),
    ): SnapshotMeta? =
        synchronized(lock) {
            val current = readIndexLocked()
            val hash = SnapshotPolicy.hashStoreContent(store)
            if (reason == SnapshotReason.DAILY &&
                !SnapshotPolicy.shouldTakeDaily(current, today, hash, zoneId())
            ) {
                return null
            }

            val id = "${reason.wire}-${UUID.randomUUID().toString().take(8)}"
            val meta =
                SnapshotMeta(
                    id = id,
                    createdAt = IsoTimestamps.format(now),
                    reason = reason,
                    hash = hash,
                    summary = SnapshotPolicy.summarize(store),
                )
            snapshotsDir.mkdirs()
            StoreLocalStorage.writeAtomically(
                snapshotsDir,
                File(snapshotsDir, "$id.json"),
                StoreCodec.encodeStore(store),
            )

            val updated = (current + meta).sortedByDescending { it.createdAt }
            val toPrune = SnapshotPolicy.idsToPrune(updated).toSet()
            for (oldId in toPrune) {
                File(snapshotsDir, "$oldId.json").delete()
            }
            val kept = updated.filterNot { it.id in toPrune }
            writeIndexLocked(kept)
            return meta
        }

    fun read(
        id: String,
        today: LocalDate = LocalDate.now(),
    ): ExpenseStore? =
        synchronized(lock) {
            if (!id.matches(SAFE_ID_REGEX)) return null
            val file = File(snapshotsDir, "$id.json")
            if (!file.exists()) return null
            return runCatching {
                val raw = file.readText(Charsets.UTF_8)
                StoreNormalization.normalize(StoreCodec.decodeStore(raw), today, migrateSavingsToEntries = true)
            }.getOrNull()
        }

    fun saveRawCloudBackup(
        rawJson: String,
        now: Instant = Instant.now(),
    ): File =
        synchronized(lock) {
            snapshotsDir.mkdirs()
            val file = File(snapshotsDir, RAW_CLOUD_BACKUP_FILE)
            StoreLocalStorage.writeAtomically(snapshotsDir, file, rawJson)
            val marker = File(snapshotsDir, "$RAW_CLOUD_BACKUP_FILE.meta")
            StoreLocalStorage.writeAtomically(snapshotsDir, marker, IsoTimestamps.format(now))
            file
        }

    fun hasRawCloudBackup(): Boolean =
        synchronized(lock) {
            File(snapshotsDir, RAW_CLOUD_BACKUP_FILE).exists()
        }

    fun clear() =
        synchronized(lock) {
            snapshotsDir.listFiles()?.forEach { it.delete() }
        }

    private fun readIndexLocked(): List<SnapshotMeta> {
        if (!indexFile.exists()) return emptyList()
        return runCatching {
            val arr = StoreCodec.json.parseToJsonElement(indexFile.readText(Charsets.UTF_8)).jsonArray
            arr.mapNotNull { el ->
                val obj = el as? JsonObject ?: return@mapNotNull null
                val id = obj["id"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                val createdAt = obj["createdAt"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                val reasonWire = obj["reason"]?.jsonPrimitive?.contentOrNull
                val reason = SnapshotReason.entries.firstOrNull { it.wire == reasonWire } ?: SnapshotReason.MANUAL
                val hash = obj["hash"]?.jsonPrimitive?.contentOrNull ?: ""
                val sum = obj["summary"]?.jsonObject
                SnapshotMeta(
                    id = id,
                    createdAt = createdAt,
                    reason = reason,
                    hash = hash,
                    summary =
                        StoreSummary(
                            expenses = sum?.get("expenses")?.jsonPrimitive?.intOrNull ?: 0,
                            payments = sum?.get("payments")?.jsonPrimitive?.intOrNull ?: 0,
                            incomeEvents = sum?.get("incomeEvents")?.jsonPrimitive?.intOrNull ?: 0,
                        ),
                )
            }
        }.getOrDefault(emptyList())
    }

    private fun writeIndexLocked(items: List<SnapshotMeta>) {
        val arr: JsonArray =
            buildJsonArray {
                for (meta in items) {
                    add(
                        buildJsonObject {
                            put("id", meta.id)
                            put("createdAt", meta.createdAt)
                            put("reason", meta.reason.wire)
                            put("hash", meta.hash)
                            put(
                                "summary",
                                buildJsonObject {
                                    put("expenses", meta.summary.expenses)
                                    put("payments", meta.summary.payments)
                                    put("incomeEvents", meta.summary.incomeEvents)
                                },
                            )
                        },
                    )
                }
            }
        StoreLocalStorage.writeAtomically(
            snapshotsDir,
            indexFile,
            StoreCodec.json.encodeToString(JsonArray.serializer(), arr),
        )
    }

    companion object {
        private const val INDEX_FILE = "index.json"
        private const val RAW_CLOUD_BACKUP_FILE = "cloud-raw-initial.json"
        private val SAFE_ID_REGEX = Regex("^[a-z0-9-]+$")
    }
}
