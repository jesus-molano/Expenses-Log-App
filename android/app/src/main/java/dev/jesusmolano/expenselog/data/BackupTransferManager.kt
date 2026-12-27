package dev.jesusmolano.expenselog.data

import android.content.ContentResolver
import android.net.Uri
import dev.jesusmolano.expenselog.core.model.AppLanguage
import dev.jesusmolano.expenselog.core.model.ExpenseStore
import dev.jesusmolano.expenselog.core.store.BackupFile
import dev.jesusmolano.expenselog.core.store.BackupScope
import dev.jesusmolano.expenselog.core.store.StoreCsv
import dev.jesusmolano.expenselog.core.store.StoreMerge
import dev.jesusmolano.expenselog.core.store.StoreNormalization
import java.time.Instant
import java.time.LocalDate

enum class BackupFormat { JSON, CSV }

data class BackupImportPreview(
    val format: BackupFormat,
    val incomingStore: ExpenseStore,
    val templateCount: Int,
    val overrideCount: Int,
    val savingsEntryCount: Int,
    val skippedCsvRows: Int = 0,
)

/**
 * Exportación/importación SAF (JSON y CSV) con vista previa y copia `before-import`.
 */
class BackupTransferManager(
    private val contentResolver: ContentResolver,
) {
    fun exportJson(
        uri: Uri,
        store: ExpenseStore,
        now: Instant = Instant.now(),
    ): Result<Unit> =
        runCatching {
            val content = BackupFile.buildJsonBackup(store, now)
            writeText(uri, content)
        }

    fun exportCsv(
        uri: Uri,
        store: ExpenseStore,
        today: LocalDate = LocalDate.now(),
    ): Result<Unit> =
        runCatching {
            val content = StoreCsv.storeToCsv(store, today, AppLanguage.ES)
            writeText(uri, content)
        }

    fun previewImport(
        uri: Uri,
        currentStore: ExpenseStore,
        today: LocalDate = LocalDate.now(),
    ): Result<BackupImportPreview> =
        runCatching {
            val raw = readText(uri)
            val trimmed = raw.trimStart()
            if (trimmed.startsWith("{")) {
                val parsed = BackupFile.parse("backup.json", raw, today)
                val normalized = StoreNormalization.normalize(parsed.store, today, migrateSavingsToEntries = true)
                BackupImportPreview(
                    format = BackupFormat.JSON,
                    incomingStore = normalized,
                    templateCount = normalized.templates.size,
                    overrideCount = normalized.overrides.size,
                    savingsEntryCount =
                        normalized.finance.savingsEntries.values
                            .count { it.deletedAt == null },
                )
            } else {
                val imported = StoreCsv.csvToStore(raw, today, current = currentStore)
                val normalized = StoreNormalization.normalize(imported.store, today, migrateSavingsToEntries = true)
                BackupImportPreview(
                    format = BackupFormat.CSV,
                    incomingStore = normalized,
                    templateCount = normalized.templates.size,
                    overrideCount = normalized.overrides.size,
                    savingsEntryCount =
                        normalized.finance.savingsEntries.values
                            .count { it.deletedAt == null },
                    skippedCsvRows = imported.skippedRows,
                )
            }
        }

    private fun writeText(
        uri: Uri,
        content: String,
    ) {
        val stream =
            contentResolver.openOutputStream(uri, "wt")
                ?: error("No se pudo abrir el archivo de destino")
        stream.use { out ->
            out.write(content.toByteArray(Charsets.UTF_8))
            out.flush()
        }
    }

    private fun readText(uri: Uri): String {
        val stream =
            contentResolver.openInputStream(uri)
                ?: error("No se pudo leer el archivo seleccionado")
        return stream.bufferedReader(Charsets.UTF_8).use { it.readText() }
    }

    companion object {
        fun mergeImported(
            current: ExpenseStore,
            incoming: ExpenseStore,
            today: LocalDate,
        ): ExpenseStore = StoreMerge.merge(incoming, current, today, migrateSavingsToEntries = true)
    }
}
