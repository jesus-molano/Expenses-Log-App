package dev.jesusmolano.expenselog.ui.components

import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import dev.jesusmolano.expenselog.ui.theme.InstrumentMotion
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

internal const val SHEET_BACK_FADE = 0.1f

/**
 * Seguimiento real del gesto atrás predictivo de Android 16 (adaptado de `alisio-launcher`).
 */
@Stable
class BackFollow internal constructor(private val scope: CoroutineScope) {
    private val progress = Animatable(0f)
    private var layer by mutableStateOf<Any?>(null)

    fun progressOf(layer: Any): Float = if (this.layer == layer) progress.value else 0f

    internal suspend fun begin(layer: Any?) {
        this.layer = layer
        progress.snapTo(0f)
    }

    internal suspend fun follow(event: BackEventCompat) {
        progress.snapTo(event.progress)
    }

    fun settle() {
        scope.launch { progress.animateTo(0f, InstrumentMotion.follow()) }
    }
}

@Composable
fun rememberBackFollow(): BackFollow {
    val scope = rememberCoroutineScope()
    return remember(scope) { BackFollow(scope) }
}

@Composable
fun FollowingBackHandler(
    back: BackFollow,
    enabled: Boolean = true,
    layer: () -> Any?,
    onBack: (layer: Any?) -> Unit,
) {
    val currentLayer by rememberUpdatedState(layer)
    val currentOnBack by rememberUpdatedState(onBack)
    PredictiveBackHandler(enabled) { events ->
        val target = currentLayer()
        back.begin(target)
        try {
            events.collect { back.follow(it) }
        } catch (cancelled: CancellationException) {
            back.settle()
            throw cancelled
        }
        currentOnBack(target)
    }
}

fun Modifier.followBack(back: BackFollow, layer: Any, fade: Float = SHEET_BACK_FADE): Modifier = graphicsLayer {
    val done = back.progressOf(layer)
    translationY = done * InstrumentMotion.Rise.toPx()
    alpha = 1f - done * fade
}
