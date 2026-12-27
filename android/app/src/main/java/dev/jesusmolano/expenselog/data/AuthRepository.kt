package dev.jesusmolano.expenselog.data

import android.content.Intent
import dev.jesusmolano.expenselog.BuildConfig
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.auth.ExternalAuthAction
import io.github.jan.supabase.auth.FlowType
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.handleDeeplinks
import io.github.jan.supabase.auth.providers.Google
import io.github.jan.supabase.auth.status.SessionStatus
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.postgrest.Postgrest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface AuthState {
    data object Unconfigured : AuthState

    data object Initializing : AuthState

    data object SignedOut : AuthState

    data class SignedIn(
        val userId: String,
        val email: String?,
    ) : AuthState

    data class Error(
        val message: String,
    ) : AuthState
}

/**
 * Autenticación Google OAuth con PKCE y Custom Tabs sobre `supabase-kt 3.9.0`.
 * Solo inicializa `SupabaseClient` cuando `SUPABASE_URL` y `SUPABASE_PUBLISHABLE_KEY` están presentes.
 */
class AuthRepository(
    private val scope: CoroutineScope,
    private val onSignedIn: (userId: String) -> Unit,
    private val onSignedOut: (wipeLocal: Boolean) -> Unit,
    private val supabaseUrl: String = BuildConfig.SUPABASE_URL,
    private val supabaseKey: String = BuildConfig.SUPABASE_PUBLISHABLE_KEY,
    private val authScheme: String = if (BuildConfig.DEBUG) "expenselog-debug" else "expenselog",
) {
    val isConfigured: Boolean = supabaseUrl.isNotBlank() && supabaseKey.isNotBlank()

    val supabaseClient: SupabaseClient? by lazy {
        if (!isConfigured) return@lazy null
        createSupabaseClient(
            supabaseUrl = supabaseUrl,
            supabaseKey = supabaseKey,
        ) {
            install(Auth) {
                flowType = FlowType.PKCE
                scheme = authScheme
                host = "auth"
                defaultExternalAuthAction = ExternalAuthAction.CustomTabs()
            }
            install(Postgrest)
        }
    }

    private val stateFlow =
        MutableStateFlow<AuthState>(
            if (isConfigured) AuthState.Initializing else AuthState.Unconfigured,
        )
    val state: StateFlow<AuthState> = stateFlow.asStateFlow()

    val currentUserId: String?
        get() = (stateFlow.value as? AuthState.SignedIn)?.userId

    init {
        if (isConfigured) {
            val client = supabaseClient
            if (client != null) {
                scope.launch {
                    client.auth.sessionStatus.collect { status ->
                        when (status) {
                            is SessionStatus.Authenticated -> {
                                val user = status.session.user
                                val id = user?.id
                                if (!id.isNullOrBlank()) {
                                    stateFlow.value = AuthState.SignedIn(id, user.email)
                                    onSignedIn(id)
                                } else {
                                    stateFlow.value = AuthState.SignedOut
                                }
                            }

                            is SessionStatus.NotAuthenticated -> {
                                stateFlow.value = AuthState.SignedOut
                            }

                            is SessionStatus.Initializing -> {
                                stateFlow.value = AuthState.Initializing
                            }

                            is SessionStatus.RefreshFailure -> {
                                stateFlow.value = AuthState.Error("No se pudo renovar la sesión")
                            }
                        }
                    }
                }
            } else {
                stateFlow.value = AuthState.Unconfigured
            }
        }
    }

    suspend fun signInWithGoogle(): Result<Unit> {
        val client = supabaseClient ?: return Result.failure(IllegalStateException("Supabase no está configurado en este build"))
        return runCatching {
            client.auth.signInWith(
                provider = Google,
                redirectUrl = "$authScheme://auth/callback",
            )
        }.onFailure { err ->
            stateFlow.value = AuthState.Error(err.message ?: "No se pudo iniciar sesión con Google")
        }
    }

    private var lastConsumedCallbackUri: String? = null

    fun handleAuthCallback(intent: Intent?) {
        if (intent == null || !isConfigured) return
        val data = intent.data ?: return
        if (data.scheme != authScheme || data.host != "auth") return
        val rawUri = data.toString()
        if (rawUri == lastConsumedCallbackUri) return
        lastConsumedCallbackUri = rawUri
        val callbackIntent = Intent(intent)
        intent.data = null
        val client = supabaseClient ?: return
        client.handleDeeplinks(
            intent = callbackIntent,
            onSessionSuccess = { session ->
                val user = session.user
                val id = user?.id
                if (!id.isNullOrBlank()) {
                    stateFlow.value = AuthState.SignedIn(id, user.email)
                    onSignedIn(id)
                }
            },
            onError = { err ->
                stateFlow.value = AuthState.Error(err.message ?: "Error al completar el acceso")
            },
        )
    }

    suspend fun signOut(wipeLocal: Boolean): Result<Unit> {
        val client = supabaseClient
        return runCatching {
            client?.auth?.signOut()
            stateFlow.value = if (isConfigured) AuthState.SignedOut else AuthState.Unconfigured
            onSignedOut(wipeLocal)
        }.onFailure { err ->
            stateFlow.value = AuthState.Error(err.message ?: "No se pudo cerrar sesión")
        }
    }
}
