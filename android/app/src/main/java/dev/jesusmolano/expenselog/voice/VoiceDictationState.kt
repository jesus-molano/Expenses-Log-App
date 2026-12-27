package dev.jesusmolano.expenselog.voice

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.jesusmolano.expenselog.ui.theme.LocalInstrumentPalette
import java.util.Locale

/**
 * Dictado por voz adaptado de `alisio-launcher` (`SpeechRecognizer`, `es-ES` con respaldo del
 * sistema) y cancelación segura al pasar la app a segundo plano.
 */
@Stable
class VoiceDictationState internal constructor(
    private val hasPermission: () -> Boolean,
    private val askPermission: (onGranted: () -> Unit) -> Unit,
    private val beginListening: () -> Boolean,
    private val stopListening: () -> Unit,
) {
    var listening by mutableStateOf(false)
        internal set

    fun toggle() {
        if (listening) {
            stop()
            return
        }
        if (!hasPermission()) {
            askPermission { beginListening() }
            return
        }
        beginListening()
    }

    fun stop() {
        if (!listening) return
        listening = false
        stopListening()
    }
}

@Composable
fun rememberVoiceDictation(
    onResult: (text: String, isFinal: Boolean) -> Unit,
    onAskPermission: (onGranted: () -> Unit) -> Unit,
    onUnavailable: () -> Unit = {},
): VoiceDictationState {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val currentOnResult by rememberUpdatedState(onResult)
    val currentAskPermission by rememberUpdatedState(onAskPermission)
    val currentUnavailable by rememberUpdatedState(onUnavailable)
    val recognizerHolder = remember { arrayOfNulls<SpeechRecognizer>(1) }
    val sessionToken = remember { intArrayOf(0) }
    lateinit var state: VoiceDictationState
    state = remember {
        VoiceDictationState(
            hasPermission = {
                ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                    PackageManager.PERMISSION_GRANTED
            },
            askPermission = { onGranted -> currentAskPermission(onGranted) },
            beginListening = {
                if (!SpeechRecognizer.isRecognitionAvailable(context)) {
                    currentUnavailable()
                    false
                } else {
                    val token = ++sessionToken[0]
                    val engine = recognizerHolder[0]
                        ?: SpeechRecognizer.createSpeechRecognizer(context).also { recognizerHolder[0] = it }
                    engine.setRecognitionListener(
                        object : RecognitionListener {
                            override fun onReadyForSpeech(params: Bundle?) = Unit
                            override fun onBeginningOfSpeech() = Unit
                            override fun onRmsChanged(rmsdB: Float) = Unit
                            override fun onBufferReceived(buffer: ByteArray?) = Unit
                            override fun onEndOfSpeech() = Unit

                            override fun onError(error: Int) {
                                if (token != sessionToken[0]) return
                                state.listening = false
                                if (error != SpeechRecognizer.ERROR_NO_MATCH &&
                                    error != SpeechRecognizer.ERROR_SPEECH_TIMEOUT &&
                                    error != SpeechRecognizer.ERROR_CLIENT
                                ) {
                                    currentUnavailable()
                                }
                            }

                            override fun onResults(results: Bundle?) {
                                if (token != sessionToken[0]) return
                                state.listening = false
                                val spoken = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                                if (!spoken.isNullOrBlank()) currentOnResult(spoken, true)
                            }

                            override fun onPartialResults(partialResults: Bundle?) {
                                if (token != sessionToken[0] || !state.listening) return
                                val spoken = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                                if (!spoken.isNullOrBlank()) currentOnResult(spoken, false)
                            }

                            override fun onEvent(eventType: Int, params: Bundle?) = Unit
                        },
                    )
                    val lang = if (Locale.getDefault().language == "es") Locale.getDefault().toLanguageTag() else "es-ES"
                    val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                        .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                        .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                        .putExtra(RecognizerIntent.EXTRA_LANGUAGE, lang)
                    state.listening = true
                    engine.startListening(intent)
                    true
                }
            },
            stopListening = {
                // `stopListening()` entrega el resultado final en `onResults` en lugar de descartarlo con `cancel()` (M7).
                recognizerHolder[0]?.stopListening()
            },
        )
    }

    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) state.stop()
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    DisposableEffect(Unit) {
        onDispose {
            sessionToken[0]++
            state.listening = false
            recognizerHolder[0]?.cancel()
            recognizerHolder[0]?.destroy()
            recognizerHolder[0] = null
        }
    }
    return state
}

@Composable
fun VoiceCaptureIconButton(
    onTranscript: (String) -> Unit,
    onUnavailable: () -> Unit = {},
) {
    val palette = LocalInstrumentPalette.current
    var pendingCallback by remember { mutableStateOf<(() -> Unit)?>(null) }
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) pendingCallback?.invoke()
        pendingCallback = null
    }
    val dictation = rememberVoiceDictation(
        onResult = { text, isFinal -> if (isFinal) onTranscript(text) },
        onAskPermission = { grantedAction ->
            pendingCallback = grantedAction
            permLauncher.launch(Manifest.permission.RECORD_AUDIO)
        },
        onUnavailable = onUnavailable,
    )
    IconButton(
        onClick = { dictation.toggle() },
        modifier = Modifier.size(48.dp),
    ) {
        Icon(
            imageVector = if (dictation.listening) Icons.Filled.Stop else Icons.Filled.Mic,
            contentDescription = if (dictation.listening) "Detener dictado" else "Dictar gasto",
            tint = if (dictation.listening) palette.accent else palette.textSecondary,
        )
    }
}
