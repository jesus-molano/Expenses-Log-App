package dev.jesusmolano.expenselog

import android.content.Context
import dev.jesusmolano.expenselog.core.model.ExpenseStore
import dev.jesusmolano.expenselog.data.AuthRepository
import dev.jesusmolano.expenselog.data.BackupTransferManager
import dev.jesusmolano.expenselog.data.DevicePrefs
import dev.jesusmolano.expenselog.data.ExpenseRepository
import dev.jesusmolano.expenselog.data.LocalSnapshotStore
import dev.jesusmolano.expenselog.data.StoreLocalStorage
import dev.jesusmolano.expenselog.data.SupabaseCloudStoreClient
import dev.jesusmolano.expenselog.data.SyncEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File

/**
 * Contenedor de dependencias de aplicación en proceso (evita fugas de Activity y permite que
 * receivers y workers en segundo plano accedan al mismo almacén atómico).
 */
class ExpenseAppContainer(
    private val appContext: Context,
    var onDataChangedHook: (ExpenseStore) -> Unit = {},
) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val devicePrefs = DevicePrefs(appContext)
    val localStorage = StoreLocalStorage(File(appContext.filesDir, "store"))
    val snapshotStore = LocalSnapshotStore(File(appContext.filesDir, "snapshots"))
    val backupTransfer = BackupTransferManager(appContext.contentResolver)

    lateinit var authRepository: AuthRepository
        private set
    lateinit var syncEngine: SyncEngine
        private set
    lateinit var expenseRepository: ExpenseRepository
        private set

    init {
        val cloudClient = SupabaseCloudStoreClient { authRepository.supabaseClient }
        syncEngine =
            SyncEngine(
                localStorage = localStorage,
                snapshotStore = snapshotStore,
                cloudClient = cloudClient,
                scope = scope,
                onStoreUpdated = { envelope ->
                    expenseRepository.applySyncedEnvelope(envelope)
                },
                rawBackupAlreadyDone = { devicePrefs.current().rawCloudBackedUp || snapshotStore.hasRawCloudBackup() },
                markRawBackupDone = { devicePrefs.setRawCloudBackedUp(true) },
            )
        authRepository =
            AuthRepository(
                scope = scope,
                onSignedIn = { userId ->
                    scope.launch { syncEngine.syncNow(userId, forcePull = true) }
                },
                onSignedOut = { wipeLocal ->
                    if (wipeLocal) expenseRepository.wipeLocalData()
                },
            )
        expenseRepository =
            ExpenseRepository(
                localStorage = localStorage,
                snapshotStore = snapshotStore,
                syncEngine = syncEngine,
                currentUserIdProvider = { authRepository.currentUserId },
                onDataChanged = { store -> onDataChangedHook(store) },
            )
    }

    companion object {
        @Volatile
        private var instance: ExpenseAppContainer? = null

        fun get(context: Context): ExpenseAppContainer = instance ?: synchronized(this) {
            instance ?: ExpenseAppContainer(context.applicationContext).also { instance = it }
        }
    }
}
