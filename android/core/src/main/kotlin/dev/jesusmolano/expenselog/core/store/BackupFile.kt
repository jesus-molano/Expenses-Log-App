package dev.jesusmolano.expenselog.core.store

import dev.jesusmolano.expenselog.core.model.ExpenseStore
import dev.jesusmolano.expenselog.core.util.IsoTimestamps
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.time.Instant
import java.time.LocalDate

enum class BackupError { TOO_LARGE, EMPTY, UNREADABLE, NOT_A_BACKUP, CSV_COLUMNS, CSV_NO_ROWS }

class BackupException(
    val code: BackupError,
) : RuntimeException(code.name)

enum class BackupFormat { JSON, CSV }

enum class BackupScope { ALL, EXPENSES }

data class ParsedBackup(
    val format: BackupFormat,
    val scope: BackupScope,
    val store: ExpenseStore,
    val exportedAt: String? = null,
    val skippedRows: Int = 0,
)

object BackupFile {
    const val KIND = "expense-log-backup"
    const val VERSION = 1
    const val MAX_BYTES = 5 * 1024 * 1024

    fun buildJsonBackup(
        store: ExpenseStore,
        now: Instant = Instant.now(),
    ): String {
        val envelope =
            buildJsonObject {
                put("kind", KIND)
                put("version", VERSION)
                put("exportedAt", IsoTimestamps.format(now))
                put("store", StoreCodec.toJsonObject(store))
            }
        return StoreCodec.prettyJson.encodeToString(JsonObject.serializer(), envelope)
    }

    fun fileName(
        format: BackupFormat,
        today: LocalDate = LocalDate.now(),
    ): String = "expense-log-$today.${if (format == BackupFormat.JSON) "json" else "csv"}"

    fun parse(
        name: String,
        text: String,
        today: LocalDate = LocalDate.now(),
        nowIso: String = IsoTimestamps.now(),
        current: ExpenseStore? = null,
    ): ParsedBackup {
        if (text.length > MAX_BYTES) throw BackupException(BackupError.TOO_LARGE)
        val trimmed = text.removePrefix(StoreCsv.CSV_BOM).trim()
        if (trimmed.isEmpty()) throw BackupException(BackupError.EMPTY)

        val looksLikeJson = trimmed.startsWith("{") || name.lowercase().endsWith(".json")
        if (!looksLikeJson) {
            val csv = StoreCsv.csvToStore(trimmed, today, nowIso, current)
            return ParsedBackup(BackupFormat.CSV, BackupScope.EXPENSES, csv.store, skippedRows = csv.skippedRows)
        }
        val payload =
            runCatching { StoreCodec.decodeJsonObject(trimmed) }
                .getOrElse { throw BackupException(BackupError.UNREADABLE) }
        val isEnvelope = payload["kind"]?.jsonPrimitive?.contentOrNull == KIND && payload["store"] is JsonObject
        val storeObj = if (isEnvelope) payload["store"]!!.jsonObject else payload
        if (StoreCodec.STORE_KEYS.none { it in storeObj }) throw BackupException(BackupError.NOT_A_BACKUP)
        val exportedAt =
            if (isEnvelope) {
                payload["exportedAt"]?.jsonPrimitive?.contentOrNull?.takeIf { IsoTimestamps.isValid(it) }
            } else {
                null
            }
        return ParsedBackup(
            format = BackupFormat.JSON,
            scope = BackupScope.ALL,
            store = StoreNormalization.normalizeJson(storeObj, today, migrateSavingsToEntries = true),
            exportedAt = exportedAt,
        )
    }
}
