package dev.jesusmolano.expenselog.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.jesusmolano.expenselog.ui.theme.InstrumentHaptics
import dev.jesusmolano.expenselog.ui.theme.InstrumentMotion
import dev.jesusmolano.expenselog.ui.theme.LocalAnimationsOn
import dev.jesusmolano.expenselog.ui.theme.LocalInstrumentPalette
import dev.jesusmolano.expenselog.ui.theme.MonoCaptionStyle
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs

private fun resistMonthPull(rawDrag: Float, maxPullPx: Float): Float {
    if (maxPullPx <= 0f) return 0f
    val sign = if (rawDrag >= 0f) 1f else -1f
    val absRaw = abs(rawDrag)
    return sign * maxPullPx * (absRaw / (absRaw + maxPullPx * 1.15f))
}

private fun invertMonthPull(visualOffset: Float, maxPullPx: Float): Float {
    if (maxPullPx <= 0f) return 0f
    val sign = if (visualOffset >= 0f) 1f else -1f
    val absY = abs(visualOffset).coerceAtMost(maxPullPx * 0.95f)
    return sign * (1.15f * maxPullPx * absY / (maxPullPx - absY))
}

private fun monthPullSlope(rawDrag: Float, maxPullPx: Float): Float {
    if (maxPullPx <= 0f) return 0f
    val denom = abs(rawDrag) + maxPullPx * 1.15f
    return (1.15f * maxPullPx * maxPullPx) / (denom * denom)
}

/**
 * Cabecera de navegación entre meses compartida por `MesScreen` y `AhorroScreen`:
 * evalúa la guardia de borde (`24.dp`) sobre el `down` inicial antes del touch slop,
 * atrapa el movimiento en curso sin saltos, lee el desplazamiento solo en `graphicsLayer`
 * y anima el título siempre en el sentido cronológico real.
 */
@Composable
fun MonthNavigatorHeader(
    monthId: String,
    onStepMonth: (Int) -> Unit,
    modifier: Modifier = Modifier,
    rangeLabel: String? = null,
    statusAction: (@Composable ColumnScope.() -> Unit)? = null,
    content: (@Composable ColumnScope.() -> Unit)? = null,
) {
    val palette = LocalInstrumentPalette.current
    val density = LocalDensity.current
    val view = LocalView.current
    val animationsOn = LocalAnimationsOn.current
    val scope = rememberCoroutineScope()

    val currentOnStepMonth by rememberUpdatedState(onStepMonth)
    val currentAnimationsOn by rememberUpdatedState(animationsOn)

    val edgeGuardPx = with(density) { 24.dp.toPx() }
    val thresholdPx = with(density) { 56.dp.toPx() }
    val maxPullPx = with(density) { 64.dp.toPx() }
    val flickVelocityPx = with(density) { 320.dp.toPx() }
    val maxLaunchVelocityPx = with(density) { 420.dp.toPx() }

    val offsetAnim = remember { Animatable(0f) }
    var settleJob by remember { mutableStateOf<Job?>(null) }
    var armedDirState by remember { mutableIntStateOf(0) }

    val leftActive by remember(thresholdPx) {
        derivedStateOf { armedDirState < 0 || offsetAnim.value > thresholdPx * 0.45f }
    }
    val rightActive by remember(thresholdPx) {
        derivedStateOf { armedDirState > 0 || offsetAnim.value < -thresholdPx * 0.45f }
    }

    val leftFrac by animateFloatAsState(
        targetValue = if (leftActive) 1f else 0f,
        animationSpec = InstrumentMotion.maybeSnap(animationsOn, InstrumentMotion.fast()),
        label = "monthLeftFrac",
    )
    val rightFrac by animateFloatAsState(
        targetValue = if (rightActive) 1f else 0f,
        animationSpec = InstrumentMotion.maybeSnap(animationsOn, InstrumentMotion.fast()),
        label = "monthRightFrac",
    )
    val leftTint = lerp(palette.textPrimary, palette.accentText, leftFrac.coerceIn(0f, 1f))
    val rightTint = lerp(palette.textPrimary, palette.accentText, rightFrac.coerceIn(0f, 1f))

    fun triggerStep(dir: Int) {
        InstrumentHaptics.step(view)
        currentOnStepMonth(dir)
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .pointerInput(edgeGuardPx, thresholdPx, maxPullPx, flickVelocityPx) {
                val tracker = VelocityTracker()
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    // Evalúa la zona reservada a Predictive Back sobre el toque inicial real.
                    if (down.position.x <= edgeGuardPx || down.position.x >= size.width - edgeGuardPx) {
                        return@awaitEachGesture
                    }
                    tracker.resetTracking()
                    tracker.addPosition(down.uptimeMillis, down.position)
                    var overDrag = 0f
                    val drag = awaitHorizontalTouchSlopOrCancellation(down.id) { change, over ->
                        tracker.addPosition(change.uptimeMillis, change.position)
                        change.consume()
                        overDrag = over
                    } ?: return@awaitEachGesture

                    settleJob?.cancel()
                    var rawDrag = invertMonthPull(offsetAnim.value, maxPullPx) + overDrag
                    var armedDir = 0
                    val initialVisual = resistMonthPull(rawDrag, maxPullPx)
                    scope.launch(start = CoroutineStart.UNDISPATCHED) {
                        offsetAnim.snapTo(initialVisual)
                    }

                    val completed = horizontalDrag(drag.id) { change ->
                        tracker.addPosition(change.uptimeMillis, change.position)
                        val dx = change.positionChange().x
                        change.consume()
                        rawDrag += dx
                        val nextOffset = resistMonthPull(rawDrag, maxPullPx)
                        scope.launch(start = CoroutineStart.UNDISPATCHED) {
                            offsetAnim.snapTo(nextOffset)
                        }
                        val nextArmed = when {
                            rawDrag <= -thresholdPx -> 1
                            rawDrag >= thresholdPx -> -1
                            else -> 0
                        }
                        if (nextArmed != armedDir) {
                            InstrumentHaptics.threshold(view, armed = nextArmed != 0)
                            armedDir = nextArmed
                            armedDirState = nextArmed
                        }
                    }

                    val vel = if (completed) tracker.calculateVelocity().x else 0f
                    val commitDir = when {
                        !completed -> 0
                        armedDir != 0 -> armedDir
                        rawDrag <= -thresholdPx * 0.45f && vel <= -flickVelocityPx -> 1
                        rawDrag >= thresholdPx * 0.45f && vel >= flickVelocityPx -> -1
                        else -> 0
                    }
                    val visualVel = if (completed) {
                        (vel * monthPullSlope(rawDrag, maxPullPx)).coerceIn(-maxLaunchVelocityPx, maxLaunchVelocityPx)
                    } else {
                        0f
                    }
                    armedDirState = 0
                    if (commitDir != 0) {
                        triggerStep(commitDir)
                    }
                    settleJob = scope.launch {
                        offsetAnim.animateTo(
                            targetValue = 0f,
                            animationSpec = InstrumentMotion.maybeSnap(
                                currentAnimationsOn,
                                InstrumentMotion.springSpatial(),
                            ),
                            initialVelocity = visualVel,
                        )
                    }
                }
            },
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(
                onClick = { triggerStep(-1) },
                modifier = Modifier.size(48.dp),
            ) {
                Icon(
                    Icons.Filled.ChevronLeft,
                    contentDescription = "Mes anterior",
                    tint = leftTint,
                )
            }
            AnimatedContent(
                targetState = monthId to rangeLabel,
                modifier = Modifier
                    .weight(1f)
                    .graphicsLayer {
                        translationX = offsetAnim.value * 0.48f
                    },
                transitionSpec = {
                    if (!animationsOn) {
                        fadeIn(InstrumentMotion.maybeSnap(false, InstrumentMotion.fast())) togetherWith
                            fadeOut(InstrumentMotion.maybeSnap(false, InstrumentMotion.exit()))
                    } else {
                        val cmp = targetState.first.compareTo(initialState.first)
                        val dir = if (cmp >= 0) 1 else -1
                        (
                            slideInHorizontally(InstrumentMotion.springSpatial()) { it / 3 * dir } +
                                fadeIn(InstrumentMotion.fast())
                            ) togetherWith
                            (
                                slideOutHorizontally(InstrumentMotion.springSpatial()) { -it / 3 * dir } +
                                    fadeOut(InstrumentMotion.exit())
                                )
                    }
                },
                label = "monthTitle",
            ) { (targetMonth, targetRange) ->
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = formatMonthTitle(targetMonth),
                        style = MaterialTheme.typography.titleMedium,
                        color = palette.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (!targetRange.isNullOrBlank()) {
                        Text(
                            text = targetRange,
                            style = MonoCaptionStyle,
                            color = palette.textMuted,
                        )
                    }
                }
            }
            IconButton(
                onClick = { triggerStep(1) },
                modifier = Modifier.size(48.dp),
            ) {
                Icon(
                    Icons.Filled.ChevronRight,
                    contentDescription = "Mes siguiente",
                    tint = rightTint,
                )
            }
        }
        statusAction?.invoke(this)
        if (content != null) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        translationX = offsetAnim.value * 0.28f
                    },
            ) {
                content()
            }
        }
    }
}
