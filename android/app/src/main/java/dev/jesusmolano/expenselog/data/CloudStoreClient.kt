package dev.jesusmolano.expenselog.data

import dev.jesusmolano.expenselog.core.model.ExpenseStore
import dev.jesusmolano.expenselog.core.store.StoreCodec
import dev.jesusmolano.expenselog.core.store.StoreNormalization
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.rpc
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import java.time.LocalDate

data class CloudStoreLoadResult(
    val store: ExpenseStore?,
    val rawJson: String?,
    val revision: Long?,
)

sealed interface CloudStoreSaveResult {
    data class Saved(
        val revision: Long,
    ) : CloudStoreSaveResult

    data class Conflict(
        val revision: Long?,
    ) : CloudStoreSaveResult
}

interface CloudStoreClient {
    suspend fun load(
        userId: String,
        today: LocalDate = LocalDate.now(),
    ): CloudStoreLoadResult

    /**
     * Guardado CAS exclusivo vía RPC `save_app_store`: nunca usa upsert ciego.
     */
    suspend fun save(
        userId: String,
        store: ExpenseStore,
        expectedRevision: Long?,
    ): CloudStoreSaveResult
}

internal fun parseCloudLoadArray(
    body: String,
    userId: String,
    today: LocalDate,
): CloudStoreLoadResult {
    val arr = StoreCodec.json.parseToJsonElement(body) as? JsonArray ?: return CloudStoreLoadResult(null, null, null)
    val row = arr.firstOrNull() as? JsonObject ?: return CloudStoreLoadResult(null, null, null)
    val rawStoreObj = row["store"] as? JsonObject
    val revision = row["revision"]?.takeUnless { it is JsonNull }?.let { (it as? JsonPrimitive)?.longOrNull }
    if (rawStoreObj == null) return CloudStoreLoadResult(null, null, revision)
    val rawJson = StoreCodec.encodeJsonObject(rawStoreObj)
    val normalized =
        StoreNormalization.assignOwner(
            StoreNormalization.normalizeJson(rawStoreObj, today = today, migrateSavingsToEntries = true),
            userId,
        )
    return CloudStoreLoadResult(normalized, rawJson, revision)
}

internal fun parseSaveRpcResponse(body: String): CloudStoreSaveResult {
    val obj = StoreCodec.decodeJsonObject(body)
    val status = (obj["status"] as? JsonPrimitive)?.contentOrNull
    val revision = obj["revision"]?.takeUnless { it is JsonNull }?.let { (it as? JsonPrimitive)?.longOrNull }
    return when (status) {
        "saved" -> CloudStoreSaveResult.Saved(revision ?: error("Respuesta saved sin revision"))
        "conflict" -> CloudStoreSaveResult.Conflict(revision)
        else -> error("Respuesta inesperada de save_app_store: $status")
    }
}

/**
 * Cliente real sobre `supabase-kt` Postgrest + RPC `save_app_store`.
 */
class SupabaseCloudStoreClient(
    private val supabaseProvider: () -> SupabaseClient?,
) : CloudStoreClient {
    override suspend fun load(
        userId: String,
        today: LocalDate,
    ): CloudStoreLoadResult {
        val supabase = supabaseProvider() ?: error("Supabase no configurado")
        val result =
            supabase.postgrest.from("app_stores").select {
                filter { eq("user_id", userId) }
                limit(1)
            }
        return parseCloudLoadArray(result.data, userId, today)
    }

    override suspend fun save(
        userId: String,
        store: ExpenseStore,
        expectedRevision: Long?,
    ): CloudStoreSaveResult {
        val supabase = supabaseProvider() ?: error("Supabase no configurado")
        val owned = StoreNormalization.assignOwner(store, userId)
        val params =
            buildJsonObject {
                put("p_store", StoreCodec.toJsonObject(owned))
                if (expectedRevision != null) put("p_expected_revision", expectedRevision) else put("p_expected_revision", JsonNull)
            }
        val response = supabase.postgrest.rpc("save_app_store", params)
        return parseSaveRpcResponse(response.data)
    }
}

/**
 * Cliente Ktor directo sobre el mismo contrato REST/RPC de Postgrest para tests con `MockEngine`.
 */
class PostgrestHttpCloudStoreClient(
    private val httpClient: HttpClient,
    private val baseUrl: String,
    private val publishableKey: String,
    private val accessTokenProvider: () -> String,
) : CloudStoreClient {
    override suspend fun load(
        userId: String,
        today: LocalDate,
    ): CloudStoreLoadResult {
        val response =
            httpClient.get("$baseUrl/rest/v1/app_stores?select=*&user_id=eq.$userId&limit=1") {
                header("apikey", publishableKey)
                header(HttpHeaders.Authorization, "Bearer ${accessTokenProvider()}")
            }
        check(response.status.isSuccess()) { "Error HTTP ${response.status.value} cargando app_stores" }
        return parseCloudLoadArray(response.bodyAsText(), userId, today)
    }

    override suspend fun save(
        userId: String,
        store: ExpenseStore,
        expectedRevision: Long?,
    ): CloudStoreSaveResult {
        val owned = StoreNormalization.assignOwner(store, userId)
        val body =
            buildJsonObject {
                put("p_store", StoreCodec.toJsonObject(owned))
                if (expectedRevision != null) put("p_expected_revision", expectedRevision) else put("p_expected_revision", JsonNull)
            }
        val response =
            httpClient.post("$baseUrl/rest/v1/rpc/save_app_store") {
                header("apikey", publishableKey)
                header(HttpHeaders.Authorization, "Bearer ${accessTokenProvider()}")
                contentType(ContentType.Application.Json)
                setBody(StoreCodec.encodeJsonObject(body))
            }
        check(response.status.isSuccess()) { "Error HTTP ${response.status.value} en save_app_store" }
        return parseSaveRpcResponse(response.bodyAsText())
    }
}
