package dev.jesusmolano.expenselog.data

import dev.jesusmolano.expenselog.core.model.ExpenseStore
import dev.jesusmolano.expenselog.core.store.StoreCodec
import dev.jesusmolano.expenselog.core.store.StoreMerge
import dev.jesusmolano.expenselog.core.store.StoreNormalization
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import java.io.File
import java.io.FileOutputStream
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.time.LocalDate

/**
 * Sobre persistido localmente para garantizar consistencia entre datos, dueño y revisión CAS.
 */
data class LocalStoreEnvelope(
    val store: ExpenseStore,
    val ownerId: String?,
    val dirty: Boolean,
    val revision: Long?,
)

sealed interface LocalStoreReadResult {
    data object Empty : LocalStoreReadResult

    data class Loaded(
        val envelope: LocalStoreEnvelope,
    ) : LocalStoreReadResult

    data class RecoveredFromCorrupt(
        val quarantineFile: File,
    ) : LocalStoreReadResult
}

/**
 * Almacén atómico en JSON (`filesDir/store/expense_store.json`) con fsync, renombrado atómico
 * y cuarentena automática si el archivo local está corrupto.
 */
class StoreLocalStorage(
    private val storeDir: File,
    private val clockMillis: () -> Long = System::currentTimeMillis,
) {
    private val storeFile = File(storeDir, FILE_NAME)
    private val lock = Any()
    private var generation: Long = 0L

    fun read(today: LocalDate = LocalDate.now()): LocalStoreReadResult = readWithGeneration(today).first

    fun readWithGeneration(today: LocalDate = LocalDate.now()): Pair<LocalStoreReadResult, Long> = synchronized(lock) {
        readLocked(today) to generation
    }

    private fun readLocked(today: LocalDate): LocalStoreReadResult {
        if (!storeFile.exists()) return LocalStoreReadResult.Empty
        return try {
            val raw = storeFile.readText(Charsets.UTF_8)
            val obj = StoreCodec.decodeJsonObject(raw)
            val storeObj = obj["store"]?.jsonObject ?: return quarantine()
            val normalized =
                StoreNormalization.normalizeJson(
                    storeObj,
                    today = today,
                    migrateSavingsToEntries = true,
                )
            val ownerId =
                obj["ownerId"]
                    ?.takeUnless { it is JsonNull }
                    ?.let { (it as? JsonPrimitive)?.contentOrNull }
                    ?.takeIf { it.isNotBlank() }
            val dirty = (obj["dirty"] as? JsonPrimitive)?.booleanOrNull ?: false
            val revision =
                obj["revision"]
                    ?.takeUnless { it is JsonNull }
                    ?.let { (it as? JsonPrimitive)?.longOrNull }
            LocalStoreReadResult.Loaded(
                LocalStoreEnvelope(
                    store = normalized,
                    ownerId = ownerId,
                    dirty = dirty,
                    revision = revision,
                ),
            )
        } catch (_: Exception) {
            quarantine()
        }
    }

    fun write(envelope: LocalStoreEnvelope) = synchronized(lock) {
        writeLocked(envelope)
        generation++
    }

    private fun writeLocked(envelope: LocalStoreEnvelope) {
        storeDir.mkdirs()
        val payload =
            buildJsonObject {
                put("store", StoreCodec.toJsonObject(envelope.store))
                if (envelope.ownerId != null) put("ownerId", envelope.ownerId) else put("ownerId", JsonNull)
                put("dirty", envelope.dirty)
                if (envelope.revision != null) put("revision", envelope.revision) else put("revision", JsonNull)
            }
        val bytes = StoreCodec.encodeJsonObject(payload)
        writeAtomically(storeDir, storeFile, bytes)
    }

    /**
     * Aplica un resultado de red sin pisar ediciones ni borrados ocurridos mientras duraba la petición.
     */
    fun applySyncResult(
        expectedGeneration: Long,
        synced: LocalStoreEnvelope,
        today: LocalDate = LocalDate.now(),
        onNeedRepush: () -> Unit = {},
    ): LocalStoreEnvelope? = synchronized(lock) {
        if (generation == expectedGeneration) {
            writeLocked(synced)
            generation++
            return@synchronized synced
        }
        if (!storeFile.exists()) {
            // El usuario borró los datos locales durante la sincronización: no resucitarlos.
            return@synchronized null
        }
        val latest = (readLocked(today) as? LocalStoreReadResult.Loaded)?.envelope ?: return@synchronized null
        val mergedStore =
            StoreNormalization.assignOwner(
                StoreMerge.merge(
                    localStore = latest.store,
                    cloudStore = synced.store,
                    today = today,
                    migrateSavingsToEntries = true,
                ),
                synced.ownerId,
            )
        val mergedEnvelope =
            LocalStoreEnvelope(
                store = mergedStore,
                ownerId = synced.ownerId,
                dirty = true,
                revision = synced.revision,
            )
        writeLocked(mergedEnvelope)
        generation++
        onNeedRepush()
        mergedEnvelope
    }

    fun clear() = synchronized(lock) {
        if (storeFile.exists()) {
            storeFile.delete()
        }
        generation++
    }

    private fun quarantine(): LocalStoreReadResult.RecoveredFromCorrupt {
        storeDir.mkdirs()
        val target = File(storeDir, "expense_store.corrupt-${clockMillis()}.json")
        if (storeFile.exists()) {
            runCatching {
                Files.move(storeFile.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }.onFailure {
                storeFile.renameTo(target)
            }
        }
        return LocalStoreReadResult.RecoveredFromCorrupt(target)
    }

    companion object {
        const val FILE_NAME = "expense_store.json"

        /**
         * Protege contra contaminación cruzada al cambiar de cuenta en el mismo dispositivo.
         */
        fun localIsForeign(
            localOwnerId: String?,
            localStore: ExpenseStore,
            signedInUserId: String,
        ): Boolean {
            if (!localOwnerId.isNullOrBlank() && localOwnerId != signedInUserId) return true
            val inferred = StoreNormalization.inferOwnerId(localStore)
            return !inferred.isNullOrBlank() && inferred != signedInUserId
        }

        internal fun writeAtomically(
            dir: File,
            target: File,
            content: String,
        ) {
            dir.mkdirs()
            val temp = File(dir, "${target.name}.tmp")
            FileOutputStream(temp).use { out ->
                out.write(content.toByteArray(Charsets.UTF_8))
                out.flush()
                runCatching { out.fd.sync() }
            }
            try {
                Files.move(
                    temp.toPath(),
                    target.toPath(),
                    StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE,
                )
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(temp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
            } catch (_: Exception) {
                if (target.exists()) target.delete()
                if (!temp.renameTo(target)) {
                    temp.copyTo(target, overwrite = true)
                    temp.delete()
                }
            }
        }
    }
}

internal fun StoreCodec.encodeJsonObject(obj: JsonObject): String = json.encodeToString(JsonObject.serializer(), obj)
