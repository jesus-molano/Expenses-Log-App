package dev.jesusmolano.expenselog

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import dev.jesusmolano.expenselog.data.AuthRepository
import dev.jesusmolano.expenselog.data.BackupTransferManager
import dev.jesusmolano.expenselog.data.DevicePrefs
import dev.jesusmolano.expenselog.data.ExpenseRepository
import dev.jesusmolano.expenselog.data.LocalSnapshotStore
import dev.jesusmolano.expenselog.data.StoreLocalStorage
import dev.jesusmolano.expenselog.data.SupabaseCloudStoreClient
import dev.jesusmolano.expenselog.data.SyncEngine
import dev.jesusmolano.expenselog.reminders.ReminderAlarmScheduler
import dev.jesusmolano.expenselog.widget.ExpenseGlanceWidget
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File

/**
 * Contenedor de dependencias de aplicación en proceso (evita fugas de Activity y permite que
 * receivers y workers en segundo plano actualicen avisos y widget aunque no haya UI abierta).
 */
class ExpenseAppContainer(
    private val appContext: Context,
) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val devicePrefs = DevicePrefs(appContext)
    val localStorage = StoreLocalStorage(File(appContext.filesDir, "store"))
    val snapshotStore = LocalSnapshotStore(File(appContext.filesDir, "snapshots"))
    val backupTransfer = BackupTransferManager(appContext.contentResolver)

    val authRepository: AuthRepository
    val syncEngine: SyncEngine
    val expenseRepository: ExpenseRepository

    init {
        lateinit var authRef: AuthRepository
        lateinit var repoRef: ExpenseRepository
        val cloudClient = SupabaseCloudStoreClient { authRef.supabaseClient }
        syncEngine =
            SyncEngine(
                localStorage = localStorage,
                snapshotStore = snapshotStore,
                cloudClient = cloudClient,
                scope = scope,
                onStoreUpdated = { envelope ->
                    repoRef.applySyncedEnvelope(envelope)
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
                    if (wipeLocal) repoRef.wipeLocalData()
                },
            ).also { authRef = it }
        expenseRepository =
            ExpenseRepository(
                localStorage = localStorage,
                snapshotStore = snapshotStore,
                syncEngine = syncEngine,
                currentUserIdProvider = { authRef.currentUserId },
                onDataChanged = { store ->
                    scope.launch {
                        val prefs = devicePrefs.current()
                        ReminderAlarmScheduler.reconcile(appContext, store, prefs.deliveredReminders, devicePrefs)
                        ExpenseGlanceWidget.refreshAll(appContext)
                    }
                },
            ).also { repoRef = it }

        // Reintenta sincronización pendiente al recuperar conexión real.
        runCatching {
            val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val request =
                NetworkRequest.Builder()
                    .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                    .addCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
                    .build()
            cm.registerNetworkCallback(
                request,
                object : ConnectivityManager.NetworkCallback() {
                    override fun onAvailable(network: Network) {
                        syncEngine.onNetworkAvailable(authRepository.currentUserId)
                    }
                },
            )
        }
    }

    companion object {
        @Volatile
        private var instance: ExpenseAppContainer? = null

        fun get(context: Context): ExpenseAppContainer = instance ?: synchronized(this) {
            instance ?: ExpenseAppContainer(context.applicationContext).also { instance = it }
        }
    }
}
