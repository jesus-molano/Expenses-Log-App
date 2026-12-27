package dev.jesusmolano.expenselog.data

import dev.jesusmolano.expenselog.core.commands.ExpenseCommands
import dev.jesusmolano.expenselog.core.model.BalanceAccount
import dev.jesusmolano.expenselog.core.model.BalanceAccountRole
import dev.jesusmolano.expenselog.core.model.DraftExpense
import dev.jesusmolano.expenselog.core.model.ExpenseStore
import dev.jesusmolano.expenselog.core.model.RecurrenceFrequency
import dev.jesusmolano.expenselog.core.model.RecurrenceRule
import dev.jesusmolano.expenselog.core.store.BackupFile
import dev.jesusmolano.expenselog.core.store.BackupScope
import dev.jesusmolano.expenselog.core.store.StoreCodec
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.time.Instant
import java.time.LocalDate

class SyncEngineTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private val today = LocalDate.parse("2026-10-15")
    private val now = Instant.parse("2026-10-15T10:00:00.000Z")

    private fun sampleStore(
        name: String,
        owner: String = "user-a",
        amount: Double = 50.0,
    ): ExpenseStore {
        val base =
            ExpenseCommands.addExpense(
                store = ExpenseStore(schemaVersion = 3),
                draft =
                DraftExpense(
                    name = name,
                    amount = amount,
                    categoryName = "Hogar",
                    dueDay = 10,
                    startDate = "2026-10-01",
                    recurrence = RecurrenceRule(RecurrenceFrequency.MONTHLY),
                ),
                today = today,
                now = "2026-10-15T09:00:00.000Z",
            )
        return base.copy(templates = base.templates.map { it.copy(userId = owner) })
    }

    @Test
    fun casSavedAndConflictMergeRetrySucceeds() = runTest {
        val storeDir = tempFolder.newFolder("store")
        val snapDir = tempFolder.newFolder("snaps")
        val localStorage = StoreLocalStorage(storeDir)
        val snapStore = LocalSnapshotStore(snapDir)

        val localStore = sampleStore("Luz Local", owner = "user-a", amount = 60.0)
        val remoteStore1 = sampleStore("Agua Nube", owner = "user-a", amount = 25.0)
        val remoteStore2 = sampleStore("Fibra Nube", owner = "user-a", amount = 45.0)
        localStorage.write(LocalStoreEnvelope(localStore, "user-a", dirty = true, revision = 1L))

        var loadCalls = 0
        var saveCalls = 0
        val expectedRevisionsSent = mutableListOf<Long?>()
        val engine =
            MockEngine { request ->
                val path = request.url.encodedPath
                when {
                    path.endsWith("/rest/v1/app_stores") -> {
                        loadCalls++
                        val storeObj = if (loadCalls == 1) remoteStore1 else remoteStore2
                        val rev = if (loadCalls == 1) 2 else 3
                        respond(
                            content = """[{"user_id":"user-a","revision":$rev,"store":${StoreCodec.encodeStore(storeObj)}}]""",
                            status = HttpStatusCode.OK,
                            headers = headersOf(HttpHeaders.ContentType, "application/json"),
                        )
                    }

                    path.endsWith("/rest/v1/rpc/save_app_store") -> {
                        saveCalls++
                        val bodyText = String(request.body.toByteArray(), Charsets.UTF_8)
                        val bodyJson = StoreCodec.decodeJsonObject(bodyText)
                        val sentRev = bodyJson["p_expected_revision"]?.jsonPrimitive?.content?.toLongOrNull()
                        expectedRevisionsSent.add(sentRev)
                        val content =
                            if (saveCalls == 1) {
                                """{"status":"conflict","revision":3}"""
                            } else {
                                """{"status":"saved","revision":4}"""
                            }
                        respond(
                            content = content,
                            status = HttpStatusCode.OK,
                            headers = headersOf(HttpHeaders.ContentType, "application/json"),
                        )
                    }

                    else -> {
                        respond("", HttpStatusCode.NotFound)
                    }
                }
            }
        val client = PostgrestHttpCloudStoreClient(HttpClient(engine), "https://example.supabase.co", "pk") { "tok" }
        var lastEnvelope: LocalStoreEnvelope? = null
        val sync =
            SyncEngine(
                localStorage = localStorage,
                snapshotStore = snapStore,
                cloudClient = client,
                scope = this,
                onStoreUpdated = { lastEnvelope = it },
                nowInstant = { now },
                todayProvider = { today },
            )

        val status = sync.syncNow("user-a")
        assertTrue(status is SyncStatus.Synced)
        assertEquals(2, saveCalls)
        assertEquals(listOf(2L, 3L), expectedRevisionsSent)
        assertEquals(2, loadCalls)
        assertEquals(4L, lastEnvelope?.revision)
        assertFalse(lastEnvelope!!.dirty)
        assertTrue(snapStore.hasRawCloudBackup())
        assertEquals(3, lastEnvelope.store.templates.size)
        val persisted = (localStorage.read(today) as LocalStoreReadResult.Loaded).envelope
        assertEquals("user-a", persisted.ownerId)
        assertEquals(4L, persisted.revision)
        assertFalse(persisted.dirty)
    }

    @Test
    fun casStopsAfterMaxRetriesWithoutBlindUpsert() = runTest {
        val storeDir = tempFolder.newFolder("store-conflict")
        val snapDir = tempFolder.newFolder("snaps-conflict")
        val localStorage = StoreLocalStorage(storeDir)
        val snapStore = LocalSnapshotStore(snapDir)
        localStorage.write(LocalStoreEnvelope(sampleStore("Local"), "user-a", dirty = true, revision = 1L))

        var rpcCalls = 0
        var otherWriteCalls = 0
        val engine =
            MockEngine { request ->
                val path = request.url.encodedPath
                when {
                    path.endsWith("/rest/v1/app_stores") && request.method.value == "GET" -> {
                        respond(
                            content = """[{"user_id":"user-a","revision":5,"store":${StoreCodec.encodeStore(sampleStore("Cloud"))}}]""",
                            status = HttpStatusCode.OK,
                            headers = headersOf(HttpHeaders.ContentType, "application/json"),
                        )
                    }

                    path.endsWith("/rest/v1/rpc/save_app_store") -> {
                        rpcCalls++
                        respond(
                            content = """{"status":"conflict","revision":${5 + rpcCalls}}""",
                            status = HttpStatusCode.OK,
                            headers = headersOf(HttpHeaders.ContentType, "application/json"),
                        )
                    }

                    else -> {
                        otherWriteCalls++
                        respond("", HttpStatusCode.InternalServerError)
                    }
                }
            }
        val client = PostgrestHttpCloudStoreClient(HttpClient(engine), "https://example.supabase.co", "pk") { "tok" }
        val sync = SyncEngine(localStorage, snapStore, client, this, {}, nowInstant = { now }, todayProvider = { today })

        val status = sync.syncNow("user-a")
        assertEquals(SyncStatus.Conflict, status)
        assertEquals(SyncEngine.MAX_CAS_RETRIES, rpcCalls)
        assertEquals(0, otherWriteCalls)
        assertTrue((localStorage.read(today) as LocalStoreReadResult.Loaded).envelope.dirty)
    }

    @Test
    fun offlinePreservesDirtyAndFlushesOnReconnect() = runTest {
        val storeDir = tempFolder.newFolder("store-offline")
        val snapDir = tempFolder.newFolder("snaps-offline")
        val localStorage = StoreLocalStorage(storeDir)
        val snapStore = LocalSnapshotStore(snapDir)
        localStorage.write(LocalStoreEnvelope(sampleStore("Pendiente"), "user-a", dirty = true, revision = null))

        var online = false
        val fakeClient =
            object : CloudStoreClient {
                override suspend fun load(
                    userId: String,
                    today: LocalDate,
                ): CloudStoreLoadResult {
                    if (!online) throw IOException("No network")
                    return CloudStoreLoadResult(null, null, null)
                }

                override suspend fun save(
                    userId: String,
                    store: ExpenseStore,
                    expectedRevision: Long?,
                ): CloudStoreSaveResult {
                    if (!online) throw IOException("No network")
                    return CloudStoreSaveResult.Saved(1L)
                }
            }
        val sync = SyncEngine(localStorage, snapStore, fakeClient, this, {}, nowInstant = { now }, todayProvider = { today })
        assertEquals(SyncStatus.Offline, sync.syncNow("user-a"))
        assertTrue((localStorage.read(today) as LocalStoreReadResult.Loaded).envelope.dirty)
        assertTrue(sync.recommendedBackoffMillis() > 0L)

        online = true
        assertTrue(sync.syncNow("user-a") is SyncStatus.Synced)
        assertFalse((localStorage.read(today) as LocalStoreReadResult.Loaded).envelope.dirty)
        assertEquals(0L, sync.recommendedBackoffMillis())
    }

    @Test
    fun localIsForeignBlocksCrossAccountMerge() = runTest {
        val storeDir = tempFolder.newFolder("store-foreign")
        val snapDir = tempFolder.newFolder("snaps-foreign")
        val localStorage = StoreLocalStorage(storeDir)
        val snapStore = LocalSnapshotStore(snapDir)
        localStorage.write(LocalStoreEnvelope(sampleStore("De A", owner = "user-a"), "user-a", dirty = true, revision = 2L))

        var networkHit = false
        val client =
            object : CloudStoreClient {
                override suspend fun load(
                    userId: String,
                    today: LocalDate,
                ): CloudStoreLoadResult {
                    networkHit = true
                    return CloudStoreLoadResult(null, null, null)
                }

                override suspend fun save(
                    userId: String,
                    store: ExpenseStore,
                    expectedRevision: Long?,
                ): CloudStoreSaveResult {
                    networkHit = true
                    return CloudStoreSaveResult.Saved(1L)
                }
            }
        val sync = SyncEngine(localStorage, snapStore, client, this, {}, nowInstant = { now }, todayProvider = { today })
        val status = sync.syncNow("user-b")
        assertEquals(SyncStatus.ForeignAccount("user-a"), status)
        assertFalse(networkHit)
    }

    @Test
    fun corruptLocalFileIsQuarantinedAndRecoveredCleanly() {
        val storeDir = tempFolder.newFolder("store-corrupt")
        val broken = File(storeDir, StoreLocalStorage.FILE_NAME)
        broken.writeText("{not valid json")

        val storage = StoreLocalStorage(storeDir, clockMillis = { 123456L })
        val read = storage.read(today)
        assertTrue(read is LocalStoreReadResult.RecoveredFromCorrupt)
        val quarantined = (read as LocalStoreReadResult.RecoveredFromCorrupt).quarantineFile
        assertTrue(quarantined.exists())
        assertEquals("expense_store.corrupt-123456.json", quarantined.name)
        assertFalse(broken.exists())
    }

    @Test
    fun legacyBackupImportPreservesBankSourceAndCardLast4Extras() {
        val storeWithBankExtras =
            ExpenseStore(
                schemaVersion = 3,
                finance =
                sampleStore("X").finance.copy(
                    balanceAccounts =
                    mapOf(
                        "acc-1" to
                            BalanceAccount(
                                name = "BBVA",
                                role = BalanceAccountRole.BILLS,
                                order = 1,
                                createdAt = "2026-10-01T00:00:00.000Z",
                                updatedAt = "2026-10-01T00:00:00.000Z",
                                extras =
                                buildJsonObject {
                                    put("bankSource", "bbva")
                                    put("cardLast4", "4321")
                                },
                            ),
                    ),
                ),
            )
        val serialized = BackupFile.buildJsonBackup(storeWithBankExtras, now)
        val parsed = BackupFile.parse("backup.json", serialized, today)
        val accJson =
            StoreCodec
                .toJsonObject(parsed.store)["finance"]!!
                .jsonObject["balanceAccounts"]!!
                .jsonObject["acc-1"]!!
                .jsonObject
        assertEquals("bbva", accJson["bankSource"]!!.jsonPrimitive.content)
        assertEquals("4321", accJson["cardLast4"]!!.jsonPrimitive.content)
    }

    @Test
    fun editDuringInFlightSyncIsMergedAndKeptDirtyAndWipeIsNotResurrected() = runTest {
        val storeDir = tempFolder.newFolder("store-h1")
        val snapDir = tempFolder.newFolder("snaps-h1")
        val storage = StoreLocalStorage(storeDir)
        val snaps = LocalSnapshotStore(snapDir)
        val initial = sampleStore("Inicial", owner = "user-a", amount = 50.0)
        storage.write(LocalStoreEnvelope(initial, "user-a", dirty = false, revision = 1L))

        var repushScheduled = false
        val client = object : CloudStoreClient {
            override suspend fun load(userId: String, today: LocalDate): CloudStoreLoadResult {
                // Simula una edición concurrente hecha en local mientras la red responde.
                val concurrent = sampleStore("EditadoDuranteSync", owner = "user-a", amount = 99.0)
                storage.write(LocalStoreEnvelope(concurrent, "user-a", dirty = true, revision = 1L))
                return CloudStoreLoadResult(initial, StoreCodec.encodeStore(initial), 1L)
            }

            override suspend fun save(userId: String, store: ExpenseStore, expectedRevision: Long?): CloudStoreSaveResult = CloudStoreSaveResult.Saved(2L)
        }
        var appliedEnvelope: LocalStoreEnvelope? = null
        val (read, gen) = storage.readWithGeneration(today)
        assertTrue(read is LocalStoreReadResult.Loaded)
        val cloud = client.load("user-a", today)
        appliedEnvelope = storage.applySyncResult(
            expectedGeneration = gen,
            synced = LocalStoreEnvelope(cloud.store!!, "user-a", dirty = false, revision = 2L),
            today = today,
            onNeedRepush = { repushScheduled = true },
        )
        assertTrue("must trigger repush when local changed mid-sync", repushScheduled)
        assertTrue("merged envelope must remain dirty", appliedEnvelope!!.dirty)
        assertTrue(
            "concurrent edit must survive sync",
            appliedEnvelope.store.templates.any { it.name == "EditadoDuranteSync" },
        )

        // Borrar datos locales durante sync no debe resucitar el almacén.
        val (_, wipeGen) = storage.readWithGeneration(today)
        storage.clear()
        val afterWipe = storage.applySyncResult(
            expectedGeneration = wipeGen,
            synced = LocalStoreEnvelope(initial, "user-a", dirty = false, revision = 3L),
            today = today,
        )
        assertEquals(null, afterWipe)
        assertEquals(LocalStoreReadResult.Empty, storage.read(today))
    }

    @Test
    fun preLoginLocalEditsWithNullOwnerPushOnFirstSync() = runTest {
        val storeDir = tempFolder.newFolder("store-h2")
        val snapDir = tempFolder.newFolder("snaps-h2")
        val storage = StoreLocalStorage(storeDir)
        val snaps = LocalSnapshotStore(snapDir)
        val offlineEdit = sampleStore("CreadoSinSesion", owner = "demo", amount = 30.0)
        // Simula dirty=false de un estado previo o edición sin userId.
        storage.write(LocalStoreEnvelope(offlineEdit, ownerId = null, dirty = false, revision = null))

        var saveCalls = 0
        val cloudStore = sampleStore("EnLaNube", owner = "user-a", amount = 45.0)
        val client = object : CloudStoreClient {
            override suspend fun load(userId: String, today: LocalDate): CloudStoreLoadResult = CloudStoreLoadResult(cloudStore, StoreCodec.encodeStore(cloudStore), 1L)

            override suspend fun save(userId: String, store: ExpenseStore, expectedRevision: Long?): CloudStoreSaveResult {
                saveCalls++
                assertTrue(store.templates.any { it.name == "CreadoSinSesion" })
                assertTrue(store.templates.any { it.name == "EnLaNube" })
                return CloudStoreSaveResult.Saved(2L)
            }
        }
        val sync = SyncEngine(storage, snaps, client, this, {}, nowInstant = { now }, todayProvider = { today })
        val status = sync.syncNow("user-a", forcePull = true)
        assertTrue(status is SyncStatus.Synced)
        assertEquals("must push when merged differs from cloud even if dirty was false", 1, saveCalls)
    }

    @Test
    fun localForeignGuardBlocksCrossAccountOwnerHijackInRepository() = runTest {
        val storeDir = tempFolder.newFolder("store-h4")
        val snapDir = tempFolder.newFolder("snaps-h4")
        val storage = StoreLocalStorage(storeDir)
        val snaps = LocalSnapshotStore(snapDir)
        val ownedByA = sampleStore("DeCuentaA", owner = "user-a", amount = 70.0)
        storage.write(LocalStoreEnvelope(ownedByA, ownerId = "user-a", dirty = false, revision = 5L))

        val client = object : CloudStoreClient {
            override suspend fun load(userId: String, today: LocalDate): CloudStoreLoadResult = error("must not call cloud for foreign store")

            override suspend fun save(userId: String, store: ExpenseStore, expectedRevision: Long?): CloudStoreSaveResult = error("must not save foreign store to account B")
        }
        val sync = SyncEngine(storage, snaps, client, this, {}, nowInstant = { now }, todayProvider = { today })
        val repo = ExpenseRepository(
            localStorage = storage,
            snapshotStore = snaps,
            syncEngine = sync,
            currentUserIdProvider = { "user-b" },
            todayProvider = { today },
            nowProvider = { now },
        )
        repo.addExpense(
            DraftExpense(
                name = "NuevoEnB",
                amount = 15.0,
                categoryName = "General",
                dueDay = 12,
                startDate = "2026-10-01",
                recurrence = RecurrenceRule(RecurrenceFrequency.MONTHLY),
            ),
        )
        val loaded = (storage.read(today) as LocalStoreReadResult.Loaded).envelope
        assertEquals("ownerId must stay user-a", "user-a", loaded.ownerId)
        assertTrue(StoreLocalStorage.localIsForeign(loaded.ownerId, loaded.store, "user-b"))
    }
}
