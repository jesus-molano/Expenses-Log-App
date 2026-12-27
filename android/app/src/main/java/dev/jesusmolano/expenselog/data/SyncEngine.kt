package dev.jesusmolano.expenselog.data

import dev.jesusmolano.expenselog.core.model.ExpenseStore
import dev.jesusmolano.expenselog.core.store.StoreMerge
import dev.jesusmolano.expenselog.core.store.StoreNormalization
import dev.jesusmolano.expenselog.core.util.IsoTimestamps
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.IOException
import java.time.Instant
import java.time.LocalDate

sealed interface SyncStatus {
    data object Idle : SyncStatus

    data object Syncing : SyncStatus

    data class Synced(
        val atIso: String,
    ) : SyncStatus

    data object Offline : SyncStatus

    data object Conflict : SyncStatus

    data class ForeignAccount(
        val localOwnerId: String?,
    ) : SyncStatus

    data class Error(
        val message: String,
    ) : SyncStatus
}

/**
 * Motor de sincronización serializado con debounce de 350 ms, copia cruda de la nube antes del
 * primer escrito, CAS (`save_app_store`) con hasta 3 reintentos de fusión y protección `localIsForeign`.
 */
class SyncEngine(
    private val localStorage: StoreLocalStorage,
    private val snapshotStore: LocalSnapshotStore,
    private val cloudClient: CloudStoreClient,
    private val scope: CoroutineScope,
    private val onStoreUpdated: (LocalStoreEnvelope) -> Unit,
    private val rawBackupAlreadyDone: suspend () -> Boolean = { snapshotStore.hasRawCloudBackup() },
    private val markRawBackupDone: suspend () -> Unit = {},
    private val nowInstant: () -> Instant = Instant::now,
    private val todayProvider: () -> LocalDate = LocalDate::now,
    private val delayMs: suspend (Long) -> Unit = { delay(it) },
    private val debounceMs: Long = DEFAULT_DEBOUNCE_MS,
    private val foregroundThrottleMs: Long = DEFAULT_FOREGROUND_THROTTLE_MS,
) {
    private val mutex = Mutex()
    private val statusFlow = MutableStateFlow<SyncStatus>(SyncStatus.Idle)
    private var debounceJob: Job? = null
    private var lastPullAtMillis: Long = 0L
    private var failureStreak: Int = 0

    val status: StateFlow<SyncStatus> = statusFlow.asStateFlow()

    fun schedulePush(userId: String) {
        debounceJob?.cancel()
        debounceJob =
            scope.launch {
                delayMs(debounceMs)
                syncNow(userId, forcePull = false)
            }
    }

    fun onForeground(userId: String?) {
        if (userId.isNullOrBlank()) return
        val elapsed = nowInstant().toEpochMilli() - lastPullAtMillis
        if (elapsed < foregroundThrottleMs && failureStreak == 0) return
        scope.launch { syncNow(userId, forcePull = true) }
    }

    suspend fun syncNow(
        userId: String,
        forcePull: Boolean = true,
        allowForeignOverwrite: Boolean = false,
    ): SyncStatus =
        mutex.withLock {
            val today = todayProvider()
            val envelope = readCurrentEnvelope(today)
            if (!allowForeignOverwrite &&
                StoreLocalStorage.localIsForeign(envelope.ownerId, envelope.store, userId)
            ) {
                val foreign =
                    SyncStatus.ForeignAccount(
                        envelope.ownerId ?: StoreNormalization.inferOwnerId(envelope.store),
                    )
                statusFlow.value = foreign
                return@withLock foreign
            }

            statusFlow.value = SyncStatus.Syncing
            try {
                val cloudInitial = cloudClient.load(userId, today)
                lastPullAtMillis = nowInstant().toEpochMilli()
                if (cloudInitial.rawJson != null && !rawBackupAlreadyDone()) {
                    snapshotStore.saveRawCloudBackup(cloudInitial.rawJson, nowInstant())
                    markRawBackupDone()
                }

                if (!envelope.dirty && forcePull && cloudInitial.store != null) {
                    val merged =
                        StoreMerge.merge(
                            localStore = envelope.store,
                            cloudStore = cloudInitial.store,
                            today = today,
                            migrateSavingsToEntries = true,
                        )
                    val owned = StoreNormalization.assignOwner(merged, userId)
                    val updated =
                        LocalStoreEnvelope(
                            store = owned,
                            ownerId = userId,
                            dirty = false,
                            revision = cloudInitial.revision,
                        )
                    localStorage.write(updated)
                    onStoreUpdated(updated)
                    failureStreak = 0
                    val ok = SyncStatus.Synced(IsoTimestamps.format(nowInstant()))
                    statusFlow.value = ok
                    return@withLock ok
                }

                if (!envelope.dirty && cloudInitial.store == null && !hasData(envelope.store)) {
                    failureStreak = 0
                    val ok = SyncStatus.Synced(IsoTimestamps.format(nowInstant()))
                    statusFlow.value = ok
                    return@withLock ok
                }

                var workingStore =
                    StoreNormalization.assignOwner(
                        if (cloudInitial.store != null) {
                            StoreMerge.merge(
                                localStore = envelope.store,
                                cloudStore = cloudInitial.store,
                                today = today,
                                migrateSavingsToEntries = true,
                            )
                        } else {
                            envelope.store
                        },
                        userId,
                    )
                var expectedRevision = cloudInitial.revision

                // Hasta 3 intentos merge-and-retry sobre CAS; nunca cae a upsert ciego.
                repeat(MAX_CAS_RETRIES) { attempt ->
                    when (val save = cloudClient.save(userId, workingStore, expectedRevision)) {
                        is CloudStoreSaveResult.Saved -> {
                            val savedEnvelope =
                                LocalStoreEnvelope(
                                    store = workingStore,
                                    ownerId = userId,
                                    dirty = false,
                                    revision = save.revision,
                                )
                            localStorage.write(savedEnvelope)
                            onStoreUpdated(savedEnvelope)
                            failureStreak = 0
                            val ok = SyncStatus.Synced(IsoTimestamps.format(nowInstant()))
                            statusFlow.value = ok
                            return@withLock ok
                        }

                        is CloudStoreSaveResult.Conflict -> {
                            if (attempt == MAX_CAS_RETRIES - 1) {
                                val pendingEnvelope =
                                    LocalStoreEnvelope(
                                        store = workingStore,
                                        ownerId = userId,
                                        dirty = true,
                                        revision = save.revision,
                                    )
                                localStorage.write(pendingEnvelope)
                                onStoreUpdated(pendingEnvelope)
                                statusFlow.value = SyncStatus.Conflict
                                return@withLock SyncStatus.Conflict
                            }
                            val refreshed = cloudClient.load(userId, today)
                            workingStore =
                                StoreNormalization.assignOwner(
                                    StoreMerge.merge(
                                        localStore = workingStore,
                                        cloudStore = refreshed.store,
                                        today = today,
                                        migrateSavingsToEntries = true,
                                    ),
                                    userId,
                                )
                            expectedRevision = refreshed.revision
                        }
                    }
                }
                statusFlow.value = SyncStatus.Conflict
                SyncStatus.Conflict
            } catch (ce: CancellationException) {
                throw ce
            } catch (io: IOException) {
                failureStreak++
                statusFlow.value = SyncStatus.Offline
                SyncStatus.Offline
            } catch (ex: Exception) {
                failureStreak++
                val message = ex.message?.takeIf { it.isNotBlank() } ?: "Error al sincronizar"
                val state = if (looksOffline(message)) SyncStatus.Offline else SyncStatus.Error(message)
                statusFlow.value = state
                state
            }
        }

    fun recommendedBackoffMillis(): Long {
        if (failureStreak <= 0) return 0L
        val exp = (1L shl minOf(failureStreak - 1, 5))
        return minOf(BASE_BACKOFF_MS * exp, MAX_BACKOFF_MS)
    }

    private fun readCurrentEnvelope(today: LocalDate): LocalStoreEnvelope =
        when (val read = localStorage.read(today)) {
            is LocalStoreReadResult.Loaded -> {
                read.envelope
            }

            is LocalStoreReadResult.Empty,
            is LocalStoreReadResult.RecoveredFromCorrupt,
            -> {
                LocalStoreEnvelope(
                    store = ExpenseStore(schemaVersion = 3),
                    ownerId = null,
                    dirty = false,
                    revision = null,
                )
            }
        }

    private fun hasData(store: ExpenseStore): Boolean =
        dev.jesusmolano.expenselog.core.domain.Finance
            .hasUserData(store)

    private fun looksOffline(msg: String): Boolean {
        val low = msg.lowercase()
        return "unable to resolve host" in low ||
            "timeout" in low ||
            "network" in low ||
            "failed to connect" in low
    }

    companion object {
        const val DEFAULT_DEBOUNCE_MS = 350L
        const val DEFAULT_FOREGROUND_THROTTLE_MS = 30_000L
        const val MAX_CAS_RETRIES = 3
        const val BASE_BACKOFF_MS = 2_000L
        const val MAX_BACKOFF_MS = 60_000L
    }
}
