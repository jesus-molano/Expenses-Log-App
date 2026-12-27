package dev.jesusmolano.expenselog.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import dev.jesusmolano.expenselog.ui.theme.InstrumentHaptics
import dev.jesusmolano.expenselog.ui.theme.InstrumentMotion
import dev.jesusmolano.expenselog.ui.theme.LocalAnimationsOn
import dev.jesusmolano.expenselog.ui.theme.LocalInstrumentPalette
import dev.jesusmolano.expenselog.ui.theme.SegmentedStyle
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** Proyección pura del índice destino para el arrastre horizontal de `SegmentedControl`. */
object SegmentedPhysics {
    fun resolveTargetIndex(
        offsetPx: Float,
        velocityPxPerSec: Float,
        segmentWidthPx: Float,
        count: Int,
        projectionSeconds: Float = 0.045f,
    ): Int {
        if (count <= 1 || segmentWidthPx <= 0f) return 0
        val projected = offsetPx + velocityPxPerSec * projectionSeconds
        return (projected / segmentWidthPx).roundToInt().coerceIn(0, count - 1)
    }

    /** Anula la velocidad cuando el indicador ya está apoyado en un extremo y se empuja hacia fuera. */
    fun effectiveReleaseVelocity(
        dragOffsetPx: Float,
        velocityPxPerSec: Float,
        maxOffsetPx: Float,
        maxLaunchVelocityPx: Float,
    ): Float {
        val pushingOutward =
            (dragOffsetPx <= 0.5f && velocityPxPerSec < 0f) ||
                (dragOffsetPx >= maxOffsetPx - 0.5f && velocityPxPerSec > 0f)
        if (pushingOutward) return 0f
        return velocityPxPerSec.coerceIn(-maxLaunchVelocityPx, maxLaunchVelocityPx)
    }
}

/**
 * Control segmentado mate con un único `Animatable` para seguimiento 1:1 del dedo,
 * retorno por muelle preservando velocidad al soltar y cancelación limpia sin seleccionar.
 */
@Composable
fun <T> SegmentedControl(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalInstrumentPalette.current
    val view = LocalView.current
    val density = LocalDensity.current
    val animationsOn = LocalAnimationsOn.current
    val scope = rememberCoroutineScope()
    val count = options.size.coerceAtLeast(1)
    val selectedIndex = options.indexOfFirst { it.first == selected }.coerceAtLeast(0)

    val currentSelectedIndex by rememberUpdatedState(selectedIndex)
    val currentOptions by rememberUpdatedState(options)
    val currentSelected by rememberUpdatedState(selected)
    val currentOnSelect by rememberUpdatedState(onSelect)
    val currentAnimationsOn by rememberUpdatedState(animationsOn)

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .height(48.dp),
        shape = RoundedCornerShape(palette.radiusBase),
        color = palette.surfaceVariant,
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(3.dp),
        ) {
            val segmentWidth = maxWidth / count
            val segmentWidthPx = with(density) { segmentWidth.toPx().coerceAtLeast(1f) }
            val maxOffsetPx = segmentWidthPx * (count - 1)
            val maxLaunchVelocityPx = with(density) { 800.dp.toPx() }

            val offsetPxAnim = remember { Animatable(0f) }
            var hasLaidOut by remember { mutableStateOf(false) }
            var isDragging by remember { mutableStateOf(false) }
            var settleJob by remember { mutableStateOf<Job?>(null) }
            var activeTargetIdx by remember { mutableStateOf<Int?>(null) }

            LaunchedEffect(selectedIndex, segmentWidthPx, animationsOn) {
                val target = selectedIndex * segmentWidthPx
                if (!hasLaidOut || !animationsOn) {
                    offsetPxAnim.snapTo(target)
                    hasLaidOut = true
                    activeTargetIdx = null
                } else if (!isDragging) {
                    if (activeTargetIdx == selectedIndex && offsetPxAnim.isRunning) return@LaunchedEffect
                    activeTargetIdx = selectedIndex
                    offsetPxAnim.animateTo(target, InstrumentMotion.springSpatial())
                    activeTargetIdx = null
                }
            }

            val activeHighlightIndex by remember(count, segmentWidthPx, selectedIndex) {
                derivedStateOf {
                    when {
                        isDragging -> (offsetPxAnim.value / segmentWidthPx).roundToInt().coerceIn(0, count - 1)
                        activeTargetIdx != null -> activeTargetIdx!!.coerceIn(0, count - 1)
                        else -> selectedIndex
                    }
                }
            }

            val indicatorShape = RoundedCornerShape(palette.radiusSmall)
            val indicatorModifier = Modifier
                .offset {
                    val x = (if (hasLaidOut) offsetPxAnim.value else selectedIndex * segmentWidthPx)
                        .coerceIn(0f, maxOffsetPx)
                    IntOffset(x.roundToInt(), 0)
                }
                .width(segmentWidth)
                .fillMaxHeight()
                .clip(indicatorShape)
                .then(
                    when (palette.segmentedStyle) {
                        SegmentedStyle.UNDERLINE_TICK -> {
                            Modifier.background(if (palette.isLight) palette.surface else palette.surfaceHover)
                        }

                        SegmentedStyle.TONAL_PILL -> {
                            Modifier
                                .background(
                                    if (palette.isLight) palette.surface else palette.accent.copy(alpha = 0.16f),
                                )
                                .border(
                                    width = 1.dp,
                                    color = palette.accent.copy(alpha = 0.48f),
                                    shape = indicatorShape,
                                )
                        }
                    },
                )

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(count, segmentWidthPx, maxOffsetPx) {
                        if (count <= 1) return@pointerInput
                        val tracker = VelocityTracker()
                        var dragX = 0f
                        var lastDragIndex = 0
                        detectHorizontalDragGestures(
                            onDragStart = {
                                tracker.resetTracking()
                                settleJob?.cancel()
                                activeTargetIdx = null
                                isDragging = true
                                dragX = offsetPxAnim.value.coerceIn(0f, maxOffsetPx)
                                lastDragIndex = (dragX / segmentWidthPx).roundToInt().coerceIn(0, count - 1)
                            },
                            onHorizontalDrag = { change, dragAmount ->
                                change.consume()
                                tracker.addPosition(change.uptimeMillis, change.position)
                                dragX = (dragX + dragAmount).coerceIn(0f, maxOffsetPx)
                                val snapX = dragX
                                scope.launch(start = CoroutineStart.UNDISPATCHED) {
                                    offsetPxAnim.snapTo(snapX)
                                }
                                val hoverIdx = (dragX / segmentWidthPx).roundToInt().coerceIn(0, count - 1)
                                if (hoverIdx != lastDragIndex) {
                                    lastDragIndex = hoverIdx
                                    InstrumentHaptics.step(view)
                                }
                            },
                            onDragCancel = {
                                isDragging = false
                                val fallbackIdx = currentSelectedIndex.coerceIn(0, count - 1)
                                activeTargetIdx = fallbackIdx
                                settleJob = scope.launch {
                                    offsetPxAnim.animateTo(
                                        targetValue = fallbackIdx * segmentWidthPx,
                                        animationSpec = InstrumentMotion.maybeSnap(
                                            currentAnimationsOn,
                                            InstrumentMotion.springSpatial(),
                                        ),
                                    )
                                    activeTargetIdx = null
                                }
                            },
                            onDragEnd = {
                                val vel = tracker.calculateVelocity().x
                                val targetIdx = SegmentedPhysics.resolveTargetIndex(
                                    offsetPx = dragX,
                                    velocityPxPerSec = vel,
                                    segmentWidthPx = segmentWidthPx,
                                    count = count,
                                )
                                isDragging = false
                                activeTargetIdx = targetIdx
                                val option = currentOptions[targetIdx]
                                if (option.first != currentSelected) {
                                    InstrumentHaptics.select(view)
                                    currentOnSelect(option.first)
                                }
                                val launchVel = SegmentedPhysics.effectiveReleaseVelocity(
                                    dragOffsetPx = dragX,
                                    velocityPxPerSec = vel,
                                    maxOffsetPx = maxOffsetPx,
                                    maxLaunchVelocityPx = maxLaunchVelocityPx,
                                )
                                settleJob = scope.launch {
                                    offsetPxAnim.animateTo(
                                        targetValue = targetIdx * segmentWidthPx,
                                        animationSpec = InstrumentMotion.maybeSnap(
                                            currentAnimationsOn,
                                            InstrumentMotion.springSpatial(),
                                        ),
                                        initialVelocity = launchVel,
                                    )
                                    activeTargetIdx = null
                                }
                            },
                        )
                    },
            ) {
                Box(modifier = indicatorModifier) {
                    if (palette.segmentedStyle == SegmentedStyle.UNDERLINE_TICK) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth(0.42f)
                                .height(2.dp)
                                .background(palette.accent),
                        )
                    }
                }
                Row(modifier = Modifier.fillMaxSize()) {
                    options.forEachIndexed { idx, (value, label) ->
                        val isSelected = idx == activeHighlightIndex
                        val selFrac by animateFloatAsState(
                            targetValue = if (isSelected) 1f else 0f,
                            animationSpec = InstrumentMotion.maybeSnap(animationsOn, InstrumentMotion.fast()),
                            label = "segmentSelFrac",
                        )
                        val activeColor = if (palette.segmentedStyle == SegmentedStyle.TONAL_PILL) {
                            palette.accentText
                        } else {
                            palette.textPrimary
                        }
                        val textColor = lerp(palette.textMuted, activeColor, selFrac.coerceIn(0f, 1f))
                        val textScale by animateFloatAsState(
                            targetValue = if (isSelected) 1.02f else 0.98f,
                            animationSpec = InstrumentMotion.maybeSnap(animationsOn, InstrumentMotion.springSnappy()),
                            label = "segmentScale",
                        )
                        val interactionSource = remember { MutableInteractionSource() }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .clip(indicatorShape)
                                .semantics { this.selected = value == selected }
                                .clickable(
                                    role = Role.Tab,
                                    interactionSource = interactionSource,
                                    indication = null,
                                ) {
                                    if (value != selected) {
                                        InstrumentHaptics.select(view)
                                        onSelect(value)
                                    }
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                color = textColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.graphicsLayer {
                                    val s = if (animationsOn) textScale else 1f
                                    scaleX = s
                                    scaleY = s
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}
