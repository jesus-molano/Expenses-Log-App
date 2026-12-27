package dev.jesusmolano.expenselog.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import dev.jesusmolano.expenselog.ui.theme.InstrumentHaptics
import dev.jesusmolano.expenselog.ui.theme.InstrumentMotion
import dev.jesusmolano.expenselog.ui.theme.LocalAnimationsOn
import dev.jesusmolano.expenselog.ui.theme.LocalInstrumentPalette
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Escala táctil con muelle para respuestas inmediatas al pulsar sin rebotes bruscos.
 */
fun Modifier.instrumentPressScale(
    interactionSource: MutableInteractionSource,
    enabled: Boolean = true,
): Modifier = composed {
    val pressed by interactionSource.collectIsPressedAsState()
    val animationsOn = LocalAnimationsOn.current
    val target = if (pressed && enabled) InstrumentMotion.style.pressedScale else 1f
    val scale by animateFloatAsState(
        targetValue = target,
        animationSpec = InstrumentMotion.maybeSnap(animationsOn, InstrumentMotion.springSnappy()),
        label = "pressScale",
    )
    graphicsLayer {
        val s = if (animationsOn) scale else 1f
        scaleX = s
        scaleY = s
    }
}

/**
 * Checkbox animado de Instrumento de Bolsillo:
 * - Llenado progresivo desde el centro, trazo `PathMeasure` dibujado/retraído y pulso sutil.
 * - Radio adaptado al tema activo (`palette.checkboxCorner`).
 * - Área táctil garantizada ≥ 48 dp.
 */
@Composable
fun InstrumentCheckbox(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    size: Dp = 24.dp,
    accentColor: Color? = null,
    checkmarkColor: Color? = null,
    contentDescription: String? = null,
) {
    val palette = LocalInstrumentPalette.current
    val view = LocalView.current
    val animationsOn = LocalAnimationsOn.current
    val interactionSource = remember { MutableInteractionSource() }

    val resolvedAccent = accentColor ?: palette.accent
    val resolvedCheckColor = checkmarkColor ?: if (palette.isLight) palette.surface else palette.bg
    val fillProgress by animateFloatAsState(
        targetValue = if (checked) 1f else 0f,
        animationSpec = InstrumentMotion.maybeSnap(animationsOn, InstrumentMotion.springSnappy()),
        label = "checkboxFill",
    )
    val checkProgress by animateFloatAsState(
        targetValue = if (checked) 1f else 0f,
        animationSpec = InstrumentMotion.maybeSnap(animationsOn, InstrumentMotion.springSnappy()),
        label = "checkboxMark",
    )
    val borderColor = lerp(palette.borderControl, resolvedAccent, fillProgress.coerceIn(0f, 1f))

    val bounceScale = remember { Animatable(1f) }
    var initialized by remember { mutableStateOf(false) }
    LaunchedEffect(checked, animationsOn) {
        if (!initialized) {
            initialized = true
            return@LaunchedEffect
        }
        if (!animationsOn) {
            bounceScale.snapTo(1f)
            return@LaunchedEffect
        }
        bounceScale.animateTo(
            targetValue = if (checked) 1.13f else 0.91f,
            animationSpec = InstrumentMotion.springSnappy(),
        )
        bounceScale.animateTo(
            targetValue = 1f,
            animationSpec = InstrumentMotion.springSnappy(),
        )
    }

    val checkPath = remember { Path() }
    val segmentPath = remember { Path() }
    val pathMeasure = remember { PathMeasure() }

    Box(
        modifier = modifier
            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
            .semantics {
                if (contentDescription != null) {
                    this.contentDescription = contentDescription
                }
                stateDescription = if (checked) "Marcado" else "Sin marcar"
            }
            .toggleable(
                value = checked,
                enabled = enabled,
                role = Role.Checkbox,
                interactionSource = interactionSource,
                indication = null,
                onValueChange = { next ->
                    InstrumentHaptics.toggle(view, next)
                    onCheckedChange(next)
                },
            )
            .instrumentPressScale(interactionSource, enabled),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(
            modifier = Modifier
                .size(size)
                .graphicsLayer {
                    val s = if (animationsOn) bounceScale.value else 1f
                    scaleX = s
                    scaleY = s
                    alpha = if (enabled) 1f else 0.48f
                },
        ) {
            val cornerPx = palette.checkboxCorner.toPx().coerceAtMost(this.size.minDimension / 2f)
            val corner = CornerRadius(cornerPx, cornerPx)
            val strokeW = 1.5.dp.toPx()
            val inset = strokeW / 2f
            val boxSize = Size(this.size.width - strokeW, this.size.height - strokeW)
            val clampedFill = fillProgress.coerceIn(0f, 1f)
            val clampedCheck = checkProgress.coerceIn(0f, 1f)

            drawRoundRect(
                color = palette.surfaceVariant,
                topLeft = Offset(inset, inset),
                size = boxSize,
                cornerRadius = corner,
            )

            if (clampedFill > 0.01f) {
                val innerW = this.size.width * clampedFill
                val innerH = this.size.height * clampedFill
                val left = (this.size.width - innerW) / 2f
                val top = (this.size.height - innerH) / 2f
                val innerCorner = cornerPx * (0.65f + 0.35f * clampedFill)
                drawRoundRect(
                    color = resolvedAccent.copy(alpha = clampedFill),
                    topLeft = Offset(left, top),
                    size = Size(innerW, innerH),
                    cornerRadius = CornerRadius(innerCorner, innerCorner),
                )
            }

            drawRoundRect(
                color = borderColor,
                topLeft = Offset(inset, inset),
                size = boxSize,
                cornerRadius = corner,
                style = Stroke(width = strokeW),
            )

            if (clampedCheck > 0.02f) {
                val w = this.size.width
                val h = this.size.height
                checkPath.reset()
                checkPath.moveTo(w * 0.23f, h * 0.52f)
                checkPath.lineTo(w * 0.42f, h * 0.72f)
                checkPath.lineTo(w * 0.78f, h * 0.29f)
                pathMeasure.setPath(checkPath, false)
                segmentPath.reset()
                pathMeasure.getSegment(0f, pathMeasure.length * clampedCheck, segmentPath, true)
                drawPath(
                    path = segmentPath,
                    color = resolvedCheckColor.copy(alpha = clampedCheck.coerceIn(0f, 1f)),
                    style = Stroke(
                        width = 2.2.dp.toPx(),
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round,
                    ),
                )
            }
        }
    }
}

/**
 * Interruptor táctil con un único `Animatable` para toque y arrastre horizontal 1:1 del pulgar,
 * cancelación limpia sin cambiar el estado, estiramiento elástico y micro-indicador ON/OFF.
 */
@Composable
fun InstrumentSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    contentDescription: String? = null,
) {
    val palette = LocalInstrumentPalette.current
    val view = LocalView.current
    val density = LocalDensity.current
    val animationsOn = LocalAnimationsOn.current
    val scope = rememberCoroutineScope()
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()

    val currentChecked by rememberUpdatedState(checked)
    val currentOnCheckedChange by rememberUpdatedState(onCheckedChange)
    val currentAnimationsOn by rememberUpdatedState(animationsOn)

    val trackWidth = 50.dp
    val trackHeight = 28.dp
    val pad = 4.dp
    val thumbHeight = 20.dp
    val maxTravelPx = with(density) { (trackWidth - pad * 2 - thumbHeight).toPx() }
    val flingVelocityPxPerSec = with(density) { 180.dp.toPx() }

    val thumbProgress = remember { Animatable(if (checked) 1f else 0f) }
    var isDragging by remember { mutableStateOf(false) }
    var settleJob by remember { mutableStateOf<Job?>(null) }
    var launchedTarget by remember { mutableStateOf<Float?>(null) }

    LaunchedEffect(checked, animationsOn) {
        val target = if (checked) 1f else 0f
        if (!animationsOn) {
            launchedTarget = null
            thumbProgress.snapTo(target)
        } else if (!isDragging) {
            if (thumbProgress.isRunning && launchedTarget == target) return@LaunchedEffect
            launchedTarget = target
            thumbProgress.animateTo(target, InstrumentMotion.springSnappy())
            launchedTarget = null
        }
    }

    val effectiveFraction = thumbProgress.value.coerceIn(0f, 1f)

    // Estiramiento sutil durante el recorrido o al mantener pulsado.
    val travelStretch = sin(effectiveFraction * PI).toFloat() * 4f
    val thumbWidthTarget = thumbHeight + if (pressed || isDragging) 4.dp else travelStretch.dp
    val thumbWidth by animateDpAsState(
        targetValue = thumbWidthTarget,
        animationSpec = InstrumentMotion.maybeSnap(animationsOn, InstrumentMotion.springSnappy()),
        label = "switchThumbWidth",
    )

    val trackColor = lerp(palette.surfaceVariant, palette.accent, effectiveFraction)
    val trackBorder = lerp(palette.borderControl, palette.accent, effectiveFraction)
    val thumbColor = lerp(palette.textSecondary, palette.onAccent, effectiveFraction)
    val glyphColor = if (effectiveFraction > 0.5f) palette.accent else palette.surfaceVariant

    val trackRadius = palette.switchCorner
    val thumbRadius = maxOf(trackRadius - 2.dp, 2.dp)

    Box(
        modifier = modifier
            .sizeIn(minWidth = 50.dp, minHeight = 48.dp)
            .semantics {
                if (contentDescription != null) {
                    this.contentDescription = contentDescription
                }
            }
            .toggleable(
                value = checked,
                enabled = enabled,
                role = Role.Switch,
                interactionSource = interactionSource,
                indication = null,
                onValueChange = { next ->
                    InstrumentHaptics.toggle(view, next)
                    onCheckedChange(next)
                },
            )
            .pointerInput(enabled, maxTravelPx, flingVelocityPxPerSec) {
                if (!enabled) return@pointerInput
                val tracker = VelocityTracker()
                var dragFrac = 0f
                detectHorizontalDragGestures(
                    onDragStart = {
                        tracker.resetTracking()
                        settleJob?.cancel()
                        launchedTarget = null
                        isDragging = true
                        dragFrac = thumbProgress.value
                    },
                    onHorizontalDrag = { change, dragAmount ->
                        change.consume()
                        tracker.addPosition(change.uptimeMillis, change.position)
                        val next = (dragFrac + dragAmount / maxTravelPx.coerceAtLeast(1f)).coerceIn(0f, 1f)
                        val crossed = (dragFrac < 0.5f && next >= 0.5f) || (dragFrac >= 0.5f && next < 0.5f)
                        if (crossed) {
                            InstrumentHaptics.step(view)
                        }
                        dragFrac = next
                        scope.launch(start = CoroutineStart.UNDISPATCHED) {
                            thumbProgress.snapTo(next)
                        }
                    },
                    onDragCancel = {
                        isDragging = false
                        val target = if (currentChecked) 1f else 0f
                        launchedTarget = target
                        settleJob = scope.launch {
                            thumbProgress.animateTo(
                                targetValue = target,
                                animationSpec = InstrumentMotion.maybeSnap(
                                    currentAnimationsOn,
                                    InstrumentMotion.springSnappy(),
                                ),
                            )
                            launchedTarget = null
                        }
                    },
                    onDragEnd = {
                        val velX = tracker.calculateVelocity().x
                        val next = when {
                            velX > flingVelocityPxPerSec -> true
                            velX < -flingVelocityPxPerSec -> false
                            else -> dragFrac >= 0.5f
                        }
                        isDragging = false
                        val target = if (next) 1f else 0f
                        launchedTarget = target
                        val fracVel = (velX / maxTravelPx.coerceAtLeast(1f)).coerceIn(-6f, 6f)
                        settleJob = scope.launch {
                            thumbProgress.animateTo(
                                targetValue = target,
                                animationSpec = InstrumentMotion.maybeSnap(
                                    currentAnimationsOn,
                                    InstrumentMotion.springSnappy(),
                                ),
                                initialVelocity = fracVel,
                            )
                            launchedTarget = null
                        }
                        if (next != currentChecked) {
                            InstrumentHaptics.toggle(view, next)
                            currentOnCheckedChange(next)
                        }
                    },
                )
            }
            .graphicsLayer { alpha = if (enabled) 1f else 0.48f },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .width(trackWidth)
                .height(trackHeight)
                .clip(RoundedCornerShape(trackRadius))
                .background(trackColor)
                .border(1.dp, trackBorder, RoundedCornerShape(trackRadius))
                .padding(pad),
            contentAlignment = Alignment.CenterStart,
        ) {
            val usableTravelPx = with(density) { (trackWidth - pad * 2 - thumbWidth).toPx().coerceAtLeast(0f) }
            Box(
                modifier = Modifier
                    .offset { IntOffset((usableTravelPx * effectiveFraction).roundToInt(), 0) }
                    .width(thumbWidth)
                    .height(thumbHeight)
                    .clip(RoundedCornerShape(thumbRadius))
                    .background(thumbColor),
                contentAlignment = Alignment.Center,
            ) {
                // Micro-indicador geométrico: barra vertical en ON, aro tenue en OFF.
                Canvas(modifier = Modifier.size(10.dp)) {
                    val c = center
                    if (effectiveFraction > 0.5f) {
                        val p = ((effectiveFraction - 0.5f) * 2f).coerceIn(0f, 1f)
                        drawLine(
                            color = glyphColor.copy(alpha = p),
                            start = Offset(c.x, c.y - 3.dp.toPx() * p),
                            end = Offset(c.x, c.y + 3.dp.toPx() * p),
                            strokeWidth = 1.6.dp.toPx(),
                            cap = StrokeCap.Round,
                        )
                    } else {
                        val p = (1f - effectiveFraction * 2f).coerceIn(0f, 1f)
                        drawCircle(
                            color = glyphColor.copy(alpha = 0.72f * p),
                            radius = 2.6.dp.toPx(),
                            style = Stroke(width = 1.4.dp.toPx()),
                        )
                    }
                }
            }
        }
    }
}

/**
 * Chip selector mate con colores y borde interpolados desde una fracción única, escala táctil,
 * área táctil ≥ 48 dp y expansión continua del indicador de selección sin saltos de espacio.
 */
@Composable
fun InstrumentChip(
    selected: Boolean,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leadingIcon: (@Composable () -> Unit)? = null,
) {
    val palette = LocalInstrumentPalette.current
    val view = LocalView.current
    val animationsOn = LocalAnimationsOn.current
    val interactionSource = remember { MutableInteractionSource() }

    val selFrac by animateFloatAsState(
        targetValue = if (selected) 1f else 0f,
        animationSpec = InstrumentMotion.maybeSnap(animationsOn, InstrumentMotion.fast()),
        label = "chipSelFrac",
    )
    val clamped = selFrac.coerceIn(0f, 1f)
    val selectedBg = if (palette.isLight) palette.surfaceHover else palette.accent.copy(alpha = 0.16f)
    val containerColor = lerp(palette.surfaceVariant, selectedBg, clamped)
    val borderColor = lerp(palette.borderHairline, palette.accent, clamped)
    val labelColor = lerp(palette.textSecondary, palette.accentText, clamped)

    Box(
        modifier = modifier
            .heightIn(min = 48.dp)
            .semantics { this.selected = selected }
            .clickable(
                enabled = enabled,
                role = Role.RadioButton,
                interactionSource = interactionSource,
                indication = null,
                onClick = {
                    InstrumentHaptics.select(view)
                    onClick()
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            modifier = Modifier
                .heightIn(min = 40.dp)
                .instrumentPressScale(interactionSource, enabled),
            shape = RoundedCornerShape(palette.radiusSmall),
            color = containerColor,
            border = BorderStroke(if (selected) 1.25.dp else 1.dp, borderColor),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (leadingIcon != null) {
                    leadingIcon()
                    Spacer(Modifier.width(6.dp))
                } else {
                    AnimatedVisibility(
                        visible = selected,
                        enter = if (animationsOn) {
                            expandHorizontally(InstrumentMotion.springSnappy()) +
                                fadeIn(InstrumentMotion.fast()) +
                                scaleIn(InstrumentMotion.springSnappy(), initialScale = 0.6f)
                        } else {
                            fadeIn(snap())
                        },
                        exit = if (animationsOn) {
                            shrinkHorizontally(InstrumentMotion.springSnappy()) +
                                fadeOut(InstrumentMotion.fast()) +
                                scaleOut(InstrumentMotion.springSnappy(), targetScale = 0.6f)
                        } else {
                            fadeOut(snap())
                        },
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Filled.Check,
                                contentDescription = null,
                                tint = labelColor,
                                modifier = Modifier.size(14.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                        }
                    }
                }
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    color = labelColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
