package dev.jesusmolano.expenselog.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarData
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.AccessibilityManager
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.dismiss
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.jesusmolano.expenselog.data.MotionStyle
import dev.jesusmolano.expenselog.data.UndoTicket
import dev.jesusmolano.expenselog.ui.theme.InstrumentMotion
import dev.jesusmolano.expenselog.ui.theme.LocalAnimationsOn
import dev.jesusmolano.expenselog.ui.theme.LocalInstrumentPalette
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs

private const val UNDO_MILLIS = 6_000L
private const val INFORM_MILLIS = 3_500L

/** Física pura del descarte lateral de `UndoBar` exigiendo coherencia de dirección. */
object UndoSwipePhysics {
    fun shouldDismiss(
        offsetPx: Float,
        thresholdPx: Float,
        velocityPxPerSec: Float,
        velocityThresholdPxPerSec: Float,
    ): Boolean {
        if (abs(offsetPx) >= thresholdPx) {
            val reversedByFlick =
                (offsetPx > 0f && velocityPxPerSec <= -velocityThresholdPxPerSec) ||
                    (offsetPx < 0f && velocityPxPerSec >= velocityThresholdPxPerSec)
            return !reversedByFlick
        }
        val sameDirection = (offsetPx > 0f && velocityPxPerSec > 0f) || (offsetPx < 0f && velocityPxPerSec < 0f)
        return sameDirection &&
            abs(offsetPx) >= thresholdPx * 0.25f &&
            abs(velocityPxPerSec) >= velocityThresholdPxPerSec
    }

    fun exitSign(offsetPx: Float, velocityPxPerSec: Float): Float = when {
        offsetPx > 0f -> 1f
        offsetPx < 0f -> -1f
        velocityPxPerSec < 0f -> -1f
        else -> 1f
    }
}

@Stable
class UndoState internal constructor(
    private val scope: CoroutineScope,
    private val accessibility: AccessibilityManager?,
) {
    internal val host = SnackbarHostState()
    private var showing: Job? = null

    fun show(ticket: UndoTicket) = show(ticket.message, "Deshacer", ticket.undo, UNDO_MILLIS)

    fun show(message: String, onUndo: () -> Unit) = show(message, "Deshacer", onUndo, UNDO_MILLIS)

    fun inform(message: String) = show(message, null, {}, INFORM_MILLIS)

    private fun show(message: String, action: String?, onAction: () -> Unit, millis: Long) {
        showing?.cancel()
        showing = scope.launch {
            val timeout = accessibility?.calculateRecommendedTimeoutMillis(
                originalTimeoutMillis = millis,
                containsText = true,
                containsControls = action != null,
            ) ?: millis
            val result = withTimeoutOrNull(timeout) {
                host.showSnackbar(message, action, duration = SnackbarDuration.Indefinite)
            }
            if (result == SnackbarResult.ActionPerformed) onAction()
        }
    }
}

@Composable
fun rememberUndoState(): UndoState {
    val scope = rememberCoroutineScope()
    val accessibility = LocalAccessibilityManager.current
    return remember(scope, accessibility) { UndoState(scope, accessibility) }
}

val LocalUndo = staticCompositionLocalOf<UndoState> { error("Falta UndoState") }

@Composable
fun UndoBar(state: UndoState, modifier: Modifier = Modifier) {
    val animationsOn = LocalAnimationsOn.current
    AnimatedContent(
        targetState = state.host.currentSnackbarData,
        modifier = modifier,
        transitionSpec = {
            if (!animationsOn) {
                fadeIn(snap()) togetherWith fadeOut(snap())
            } else {
                (
                    slideInVertically(InstrumentMotion.springSnappy()) { it / 2 } +
                        fadeIn(InstrumentMotion.fast()) +
                        scaleIn(InstrumentMotion.springSnappy(), initialScale = 0.94f)
                    ) togetherWith
                    (
                        slideOutVertically(InstrumentMotion.springSpatial()) { it / 2 } +
                            fadeOut(InstrumentMotion.exit()) +
                            scaleOut(InstrumentMotion.springSpatial(), targetScale = 0.94f)
                        )
            }
        },
        label = "undoBarTransition",
    ) { data ->
        if (data != null) {
            SwipeDismissUndoCard(data = data)
        }
    }
}

@Composable
private fun SwipeDismissUndoCard(data: SnackbarData) {
    val palette = LocalInstrumentPalette.current
    val density = LocalDensity.current
    val animationsOn = LocalAnimationsOn.current
    val scope = rememberCoroutineScope()
    val currentAnimationsOn by rememberUpdatedState(animationsOn)

    val dismissThresholdPx = with(density) { 88.dp.toPx() }
    val velocityThresholdPx = with(density) { 360.dp.toPx() }
    val maxLaunchVelocityPx = with(density) { 600.dp.toPx() }
    val fallbackExitPx = with(density) { 320.dp.toPx() }
    val extraExitPx = with(density) { 32.dp.toPx() }

    val offsetAnim = remember(data) { Animatable(0f) }
    var cardWidthPx by remember(data) { mutableFloatStateOf(0f) }
    var settleJob by remember(data) { mutableStateOf<Job?>(null) }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .onSizeChanged { cardWidthPx = it.width.toFloat() }
            .pointerInput(data, dismissThresholdPx, velocityThresholdPx) {
                val tracker = VelocityTracker()
                var dragX = 0f
                detectHorizontalDragGestures(
                    onDragStart = {
                        tracker.resetTracking()
                        settleJob?.cancel()
                        dragX = offsetAnim.value
                    },
                    onHorizontalDrag = { change, dragAmount ->
                        change.consume()
                        tracker.addPosition(change.uptimeMillis, change.position)
                        dragX += dragAmount
                        val snapX = dragX
                        scope.launch(start = CoroutineStart.UNDISPATCHED) {
                            offsetAnim.snapTo(snapX)
                        }
                    },
                    onDragCancel = {
                        settleJob = scope.launch {
                            offsetAnim.animateTo(
                                targetValue = 0f,
                                animationSpec = InstrumentMotion.maybeSnap(
                                    currentAnimationsOn,
                                    InstrumentMotion.springSpatial(),
                                ),
                            )
                        }
                    },
                    onDragEnd = {
                        val vel = tracker.calculateVelocity().x
                        val releaseOffset = offsetAnim.value
                        val shouldDismiss = UndoSwipePhysics.shouldDismiss(
                            offsetPx = releaseOffset,
                            thresholdPx = dismissThresholdPx,
                            velocityPxPerSec = vel,
                            velocityThresholdPxPerSec = velocityThresholdPx,
                        )
                        val clampedVel = vel.coerceIn(-maxLaunchVelocityPx, maxLaunchVelocityPx)
                        settleJob = scope.launch {
                            if (shouldDismiss) {
                                val sign = UndoSwipePhysics.exitSign(releaseOffset, vel)
                                val exitDistance = (cardWidthPx.takeIf { it > 0f } ?: fallbackExitPx) + extraExitPx
                                offsetAnim.animateTo(
                                    targetValue = sign * exitDistance,
                                    animationSpec = InstrumentMotion.maybeSnap(
                                        currentAnimationsOn,
                                        spring(
                                            dampingRatio = 1f,
                                            stiffness = if (InstrumentMotion.style == MotionStyle.EXPRESSIVE) 480f else 540f,
                                            visibilityThreshold = 12f,
                                        ),
                                    ),
                                    initialVelocity = clampedVel,
                                )
                                data.dismiss()
                            } else {
                                offsetAnim.animateTo(
                                    targetValue = 0f,
                                    animationSpec = InstrumentMotion.maybeSnap(
                                        currentAnimationsOn,
                                        InstrumentMotion.springSpatial(),
                                    ),
                                    initialVelocity = clampedVel,
                                )
                            }
                        }
                    },
                )
            },
    ) {
        Surface(
            modifier = Modifier
                .padding(horizontal = 16.dp)
                .fillMaxWidth()
                .heightIn(min = 52.dp)
                .semantics {
                    liveRegion = LiveRegionMode.Polite
                    dismiss {
                        data.dismiss()
                        true
                    }
                }
                .graphicsLayer {
                    val x = offsetAnim.value
                    translationX = x
                    val fadeDistance = (cardWidthPx.takeIf { it > 0f } ?: (dismissThresholdPx * 2.5f)).coerceAtLeast(1f)
                    alpha = (1f - abs(x) / fadeDistance).coerceIn(0f, 1f)
                },
            shape = RoundedCornerShape(palette.radiusBase),
            color = palette.surfaceVariant,
            border = BorderStroke(1.dp, palette.borderControl),
        ) {
            Row(
                modifier = Modifier.padding(start = 16.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = data.visuals.message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.textPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                data.visuals.actionLabel?.let { label ->
                    TextButton(
                        onClick = data::performAction,
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Text(
                            text = label,
                            color = palette.accentText,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }
    }
}
