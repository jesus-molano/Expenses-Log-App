package dev.jesusmolano.expenselog.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.jesusmolano.expenselog.core.domain.Categories
import dev.jesusmolano.expenselog.core.domain.Finance
import dev.jesusmolano.expenselog.core.domain.Pending
import dev.jesusmolano.expenselog.core.model.AppLanguage
import dev.jesusmolano.expenselog.core.model.CategoryTone
import dev.jesusmolano.expenselog.core.model.ExpenseOccurrence
import dev.jesusmolano.expenselog.core.model.OccurrenceStatus
import dev.jesusmolano.expenselog.core.util.MoneyMath
import dev.jesusmolano.expenselog.ui.theme.InstrumentHaptics
import dev.jesusmolano.expenselog.ui.theme.InstrumentMotion
import dev.jesusmolano.expenselog.ui.theme.LocalAnimationsOn
import dev.jesusmolano.expenselog.ui.theme.LocalInstrumentPalette
import dev.jesusmolano.expenselog.ui.theme.MonoBodyStyle
import dev.jesusmolano.expenselog.ui.theme.MonoCaptionStyle
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Física pura del deslizamiento de tarjetas: seguimiento 1:1 hasta el umbral, resistencia
 * elástica asintótica más allá, histéresis de armado, inversa exacta y pendiente para velocidad.
 */
object SwipePhysics {
    fun applySwipeResistance(
        rawDelta: Float,
        thresholdPx: Float,
        maxOverdragPx: Float,
        rightCapPx: Float,
    ): Float {
        if (rawDelta >= 0f) {
            if (rightCapPx <= 0f) return 0f
            return rightCapPx * (rawDelta / (rawDelta + rightCapPx * 3f))
        }
        val distance = -rawDelta
        if (distance <= thresholdPx) return rawDelta
        if (maxOverdragPx <= 0f) return -thresholdPx
        val excess = distance - thresholdPx
        val resisted = maxOverdragPx * (excess / (excess + maxOverdragPx * 1.4f))
        return -(thresholdPx + resisted)
    }

    fun updateArmedState(
        currentArmed: Boolean,
        visualOffset: Float,
        thresholdPx: Float,
    ): Boolean = if (currentArmed) {
        visualOffset <= -thresholdPx * 0.84f
    } else {
        visualOffset <= -thresholdPx
    }

    fun shouldCommitSwipe(
        visualOffset: Float,
        thresholdPx: Float,
        velocityPxPerSec: Float,
        armed: Boolean,
        commitVelocityPxPerSec: Float = 850f,
        cancelVelocityPxPerSec: Float = 650f,
    ): Boolean = if (armed) {
        velocityPxPerSec <= cancelVelocityPxPerSec
    } else {
        -visualOffset >= thresholdPx * 0.52f && velocityPxPerSec <= -commitVelocityPxPerSec
    }

    /** Pendiente exacta de `applySwipeResistance` para convertir velocidad de dedo a velocidad visual. */
    fun resistanceSlope(
        rawDelta: Float,
        thresholdPx: Float,
        maxOverdragPx: Float,
        rightCapPx: Float,
    ): Float {
        if (rawDelta >= 0f) {
            if (rightCapPx <= 0f) return 0f
            val denom = rawDelta + rightCapPx * 3f
            return (3f * rightCapPx * rightCapPx) / (denom * denom)
        }
        val distance = -rawDelta
        if (distance <= thresholdPx) return 1f
        if (maxOverdragPx <= 0f) return 0f
        val excess = distance - thresholdPx
        val denom = excess + maxOverdragPx * 1.4f
        return (1.4f * maxOverdragPx * maxOverdragPx) / (denom * denom)
    }

    fun effectiveVisualVelocity(
        rawDelta: Float,
        velocityPxPerSec: Float,
        thresholdPx: Float,
        maxOverdragPx: Float,
        rightCapPx: Float,
        maxLaunchVelocityPx: Float,
    ): Float {
        val slope = resistanceSlope(rawDelta, thresholdPx, maxOverdragPx, rightCapPx)
        return (velocityPxPerSec * slope).coerceIn(-maxLaunchVelocityPx, maxLaunchVelocityPx)
    }

    /** Inversa de `applySwipeResistance` para recapturar una tarjeta en pleno retorno sin salto. */
    fun invertSwipeResistance(
        visualOffset: Float,
        thresholdPx: Float,
        maxOverdragPx: Float,
        rightCapPx: Float,
    ): Float {
        if (visualOffset > 0f) {
            if (rightCapPx <= 0f) return 0f
            val y = visualOffset.coerceAtMost(rightCapPx * 0.95f)
            return 3f * rightCapPx * y / (rightCapPx - y)
        }
        if (visualOffset >= -thresholdPx) return visualOffset
        if (maxOverdragPx <= 0f) return -thresholdPx
        val yEx = (-visualOffset - thresholdPx).coerceAtMost(maxOverdragPx * 0.95f)
        return -(thresholdPx + 1.4f * maxOverdragPx * yEx / (maxOverdragPx - yEx))
    }
}

/**
 * Tarjeta mate de cobro con física continua 120 Hz:
 * - Raíl temporal fijo dibujado en el contenedor exterior (desacoplado del deslizamiento).
 * - Seguimiento 1:1 leído solo en fase de dibujo (`graphicsLayer`), sin recomponer por frame.
 * - Cancelación limpia vía `pointerInput` + `VelocityTracker` escalado por densidad.
 * - `InstrumentCheckbox` animado (`PathMeasure`) y colores interpolados desde fracciones.
 */
@Composable
fun SwipeableExpenseRow(
    occurrence: ExpenseOccurrence,
    categoryName: String,
    today: String,
    onOpen: () -> Unit,
    onTogglePaid: () -> Unit,
    modifier: Modifier = Modifier,
    categoryTone: CategoryTone = CategoryTone.SLATE,
    categoryIcon: String? = null,
    hasActiveReminder: Boolean = false,
    showTimelineRail: Boolean = false,
    railColor: Color? = null,
    connectBottomRail: Boolean = true,
    isLastInSection: Boolean = false,
    showDateInSubtitle: Boolean = false,
    showShiftedChargeInRow: Boolean = true,
) {
    val palette = LocalInstrumentPalette.current
    val view = LocalView.current
    val density = LocalDensity.current
    val animationsOn = LocalAnimationsOn.current
    val scope = rememberCoroutineScope()

    val currentOnTogglePaid by rememberUpdatedState(onTogglePaid)
    val currentAnimationsOn by rememberUpdatedState(animationsOn)

    val thresholdPx = with(density) { 84.dp.toPx() }
    val maxOverdragPx = with(density) { 36.dp.toPx() }
    val rightCapPx = with(density) { 10.dp.toPx() }
    val commitVelocityPxPerSec = with(density) { 320.dp.toPx() }
    val cancelVelocityPxPerSec = with(density) { 240.dp.toPx() }
    val maxLaunchVelocityPx = with(density) { 480.dp.toPx() }

    val isPaid = occurrence.status == OccurrenceStatus.PAID
    val isSkipped = occurrence.status == OccurrenceStatus.SKIPPED
    val isOverdue = Pending.isOccurrenceOverdue(occurrence, today)
    val plannedAmount = occurrence.template.amount
    val paidAmount = Finance.paidAmount(occurrence)
    val hasDifferentPaid = isPaid && abs(paidAmount - plannedAmount) >= 0.005
    val localizedCategory = Categories.label(categoryName, AppLanguage.ES)
    val effectiveRailColor = railColor ?: palette.borderHairline
    val showShiftedCharge =
        !isPaid && !isSkipped && occurrence.estimatedChargeDate != occurrence.dueDate && showShiftedChargeInRow
    val cardShape = RoundedCornerShape(palette.radiusBase)

    val paidFraction by animateFloatAsState(
        targetValue = if (isPaid) 1f else 0f,
        animationSpec = InstrumentMotion.maybeSnap(animationsOn, InstrumentMotion.fast()),
        label = "rowPaidFrac",
    )
    val clampedPaid = paidFraction.coerceIn(0f, 1f)
    val unpaidCardBg = if (palette.isLight) palette.surface else palette.surfaceVariant
    val paidCardBg = if (palette.isLight) palette.surface.copy(alpha = 0.65f).compositeOver(palette.bg) else palette.surface
    val cardBg = lerp(unpaidCardBg, paidCardBg, clampedPaid)
    val unpaidBorder = if (isOverdue) palette.statusWarning.copy(alpha = 0.55f) else palette.borderHairline.copy(alpha = 0.55f)
    val cardBorder = lerp(unpaidBorder, palette.borderHairline.copy(alpha = 0.30f), clampedPaid)
    val barColor = palette.categoryToneColor(categoryTone).copy(alpha = 1f - 0.55f * clampedPaid)
    val titleColor = lerp(palette.textPrimary, palette.textSecondary, clampedPaid)
    val amountColor = lerp(palette.textPrimary, palette.textSecondary, clampedPaid)
    val subtitleText =
        when {
            isOverdue && showDateInSubtitle -> localizedCategory
            isOverdue -> "Atrasado · $localizedCategory"
            isSkipped -> "Saltado · $localizedCategory"
            else -> localizedCategory
        }

    val offsetAnim = remember(occurrence.id) { Animatable(0f) }
    var settleJob by remember(occurrence.id) { mutableStateOf<Job?>(null) }
    var armed by remember(occurrence.id) { mutableStateOf(false) }
    val armBounce = remember(occurrence.id) { Animatable(1f) }

    val armedFraction by animateFloatAsState(
        targetValue = if (armed) 1f else 0f,
        animationSpec = InstrumentMotion.maybeSnap(animationsOn, InstrumentMotion.fast()),
        label = "rowArmedFrac",
    )
    val clampedArmed = armedFraction.coerceIn(0f, 1f)

    LaunchedEffect(armed, animationsOn) {
        if (!armed || !animationsOn) {
            armBounce.snapTo(if (armed) 1.04f else 1f)
            return@LaunchedEffect
        }
        armBounce.animateTo(1.18f, InstrumentMotion.springSnappy())
        armBounce.animateTo(1.04f, InstrumentMotion.springSnappy())
    }

    val isRevealed by remember(occurrence.id, isSkipped) {
        derivedStateOf { !isSkipped && offsetAnim.value < -0.5f }
    }

    val revealBgColor = if (isPaid) {
        lerp(palette.surfaceVariant, palette.surfaceHover, clampedArmed)
    } else {
        val baseAlpha = if (palette.isLight) 0.12f else 0.18f
        val armedAlpha = if (palette.isLight) 0.20f else 0.30f
        palette.statusPaid.copy(alpha = baseAlpha + (armedAlpha - baseAlpha) * clampedArmed)
    }
    val revealTint = if (isPaid) palette.textPrimary else palette.statusPaid

    // Dibuja el raíl en el contenedor exterior para que permanezca inmóvil al deslizar la tarjeta.
    Box(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (showTimelineRail) {
                    Modifier.drawBehind {
                        val railX = 20.dp.toPx()
                        val endY = if (connectBottomRail) size.height else (size.height - 6.dp.toPx()).coerceAtLeast(0f)
                        drawLine(
                            color = effectiveRailColor,
                            start = Offset(railX, 0f),
                            end = Offset(railX, endY),
                            strokeWidth = 2.dp.toPx(),
                        )
                    }
                } else {
                    Modifier
                },
            ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = if (showTimelineRail) 36.dp else 16.dp,
                    end = 16.dp,
                    bottom = if (isLastInSection) 2.dp else 8.dp,
                )
                .clip(cardShape)
                .then(
                    if (!isSkipped) {
                        Modifier.pointerInput(occurrence.id, isSkipped, thresholdPx, commitVelocityPxPerSec) {
                            val tracker = VelocityTracker()
                            var rawX = 0f
                            var localArmed = false
                            detectHorizontalDragGestures(
                                onDragStart = {
                                    tracker.resetTracking()
                                    settleJob?.cancel()
                                    rawX = SwipePhysics.invertSwipeResistance(
                                        visualOffset = offsetAnim.value,
                                        thresholdPx = thresholdPx,
                                        maxOverdragPx = maxOverdragPx,
                                        rightCapPx = rightCapPx,
                                    )
                                    localArmed = SwipePhysics.updateArmedState(false, offsetAnim.value, thresholdPx)
                                    armed = localArmed
                                },
                                onHorizontalDrag = { change, dragAmount ->
                                    change.consume()
                                    tracker.addPosition(change.uptimeMillis, change.position)
                                    rawX += dragAmount
                                    val visual = SwipePhysics.applySwipeResistance(rawX, thresholdPx, maxOverdragPx, rightCapPx)
                                    scope.launch(start = CoroutineStart.UNDISPATCHED) {
                                        offsetAnim.snapTo(visual)
                                    }
                                    val nextArmed = SwipePhysics.updateArmedState(localArmed, visual, thresholdPx)
                                    if (nextArmed != localArmed) {
                                        localArmed = nextArmed
                                        armed = nextArmed
                                        InstrumentHaptics.threshold(view, armed = nextArmed)
                                    }
                                },
                                onDragCancel = {
                                    localArmed = false
                                    armed = false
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
                                    val shouldCommit = SwipePhysics.shouldCommitSwipe(
                                        visualOffset = releaseOffset,
                                        thresholdPx = thresholdPx,
                                        velocityPxPerSec = vel,
                                        armed = localArmed,
                                        commitVelocityPxPerSec = commitVelocityPxPerSec,
                                        cancelVelocityPxPerSec = cancelVelocityPxPerSec,
                                    )
                                    localArmed = false
                                    armed = false
                                    val launchVel = SwipePhysics.effectiveVisualVelocity(
                                        rawDelta = rawX,
                                        velocityPxPerSec = vel,
                                        thresholdPx = thresholdPx,
                                        maxOverdragPx = maxOverdragPx,
                                        rightCapPx = rightCapPx,
                                        maxLaunchVelocityPx = maxLaunchVelocityPx,
                                    )
                                    settleJob = scope.launch {
                                        if (shouldCommit) {
                                            InstrumentHaptics.done(view)
                                            currentOnTogglePaid()
                                            offsetAnim.animateTo(
                                                targetValue = 0f,
                                                animationSpec = InstrumentMotion.maybeSnap(
                                                    currentAnimationsOn,
                                                    InstrumentMotion.springSnappy(),
                                                ),
                                                initialVelocity = launchVel,
                                            )
                                        } else {
                                            offsetAnim.animateTo(
                                                targetValue = 0f,
                                                animationSpec = InstrumentMotion.maybeSnap(
                                                    currentAnimationsOn,
                                                    InstrumentMotion.springSpatial(),
                                                ),
                                                initialVelocity = launchVel,
                                            )
                                        }
                                    }
                                },
                            )
                        }
                    } else {
                        Modifier
                    },
                ),
        ) {
            if (isRevealed) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(revealBgColor)
                        .padding(end = 20.dp),
                    contentAlignment = Alignment.CenterEnd,
                ) {
                    Row(
                        modifier = Modifier.graphicsLayer {
                            val progress = (-offsetAnim.value / thresholdPx.coerceAtLeast(1f)).coerceIn(0f, 1.3f)
                            val clamped = progress.coerceIn(0f, 1f)
                            alpha = (progress * 1.15f).coerceIn(0f, 1f)
                            translationX = (1f - clamped) * 18f
                            val s = (0.86f + 0.14f * clamped) * (if (animationsOn) armBounce.value else 1f)
                            scaleX = s
                            scaleY = s
                        },
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = if (isPaid) Icons.Filled.Replay else Icons.Filled.Check,
                            contentDescription = null,
                            tint = revealTint,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = if (isPaid) "Pendiente" else "Pagado",
                            style = MaterialTheme.typography.labelLarge,
                            color = revealTint,
                        )
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        translationX = if (isSkipped) 0f else offsetAnim.value
                    }
                    .clip(cardShape)
                    .background(cardBg)
                    .border(0.5.dp, cardBorder, cardShape)
                    .clickable(onClick = onOpen),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .padding(start = 10.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .width(3.dp)
                            .height(26.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(barColor),
                    )
                    Spacer(Modifier.width(8.dp))
                    Box(
                        modifier = Modifier.width(20.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = CategoryIcons.resolve(categoryIcon, categoryName),
                            contentDescription = null,
                            tint = barColor,
                            modifier = Modifier.size(17.dp),
                        )
                    }
                    Spacer(Modifier.width(8.dp))

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 10.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Text(
                                text = occurrence.template.name,
                                style = MaterialTheme.typography.titleSmall.copy(
                                    fontSize = 15.sp,
                                    fontWeight = if (isPaid) FontWeight.Normal else FontWeight.SemiBold,
                                ),
                                color = titleColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            if (hasActiveReminder && !isPaid && !isSkipped) {
                                Icon(
                                    imageVector = Icons.Outlined.Notifications,
                                    contentDescription = "Aviso activo",
                                    tint = palette.textMuted,
                                    modifier = Modifier.size(13.dp),
                                )
                            }
                        }
                        val subtitleLine =
                            buildString {
                                if (showDateInSubtitle) {
                                    append(formatShortDate(occurrence.dueDate))
                                    append(" · ")
                                    append(subtitleText)
                                } else {
                                    append(subtitleText)
                                    if (showShiftedCharge) {
                                        append(" · Cargo ")
                                        append(formatShortDate(occurrence.estimatedChargeDate))
                                    }
                                }
                            }
                        Text(
                            text = subtitleLine,
                            style = MaterialTheme.typography.bodySmall,
                            color = when {
                                isOverdue -> palette.statusWarning
                                isPaid -> palette.statusPaid
                                else -> palette.textMuted
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    Column(
                        horizontalAlignment = Alignment.End,
                        modifier = Modifier.padding(end = 2.dp),
                    ) {
                        Text(
                            text = MoneyMath.formatEur(if (isPaid) paidAmount else plannedAmount),
                            style = MonoBodyStyle.copy(
                                fontSize = if (isPaid) 14.sp else 15.sp,
                                fontWeight = if (isPaid) FontWeight.Medium else FontWeight.SemiBold,
                            ),
                            color = amountColor,
                        )
                        if (hasDifferentPaid) {
                            Text(
                                text = "prev. ${MoneyMath.formatEur(plannedAmount)}",
                                style = MonoCaptionStyle,
                                color = palette.textMuted,
                            )
                        }
                    }

                    if (!isSkipped) {
                        InstrumentCheckbox(
                            checked = isPaid,
                            onCheckedChange = {
                                settleJob?.cancel()
                                settleJob = scope.launch {
                                    offsetAnim.animateTo(
                                        targetValue = 0f,
                                        animationSpec = InstrumentMotion.maybeSnap(
                                            currentAnimationsOn,
                                            InstrumentMotion.springSnappy(),
                                        ),
                                    )
                                }
                                currentOnTogglePaid()
                            },
                            size = 24.dp,
                            accentColor = palette.statusPaid,
                            contentDescription = if (isPaid) {
                                "Marcar ${occurrence.template.name} como pendiente"
                            } else {
                                "Marcar ${occurrence.template.name} como pagado"
                            },
                        )
                    }
                }
            }
        }
    }
}

private val SPANISH_MONTHS = arrayOf("ene", "feb", "mar", "abr", "may", "jun", "jul", "ago", "sep", "oct", "nov", "dic")

fun formatShortDate(dateOnly: String): String {
    val parts = dateOnly.split("-")
    if (parts.size != 3) return dateOnly
    val month = parts[1].toIntOrNull()?.minus(1)?.takeIf { it in 0..11 } ?: return dateOnly
    val day = parts[2].toIntOrNull() ?: return dateOnly
    return "$day ${SPANISH_MONTHS[month]}"
}

fun formatDateWithYear(dateOnly: String): String {
    val parts = dateOnly.split("-")
    if (parts.size != 3) return dateOnly
    val month = parts[1].toIntOrNull()?.minus(1)?.takeIf { it in 0..11 } ?: return dateOnly
    val day = parts[2].toIntOrNull() ?: return dateOnly
    return "$day ${SPANISH_MONTHS[month]} ${parts[0]}"
}

fun formatSmartDate(dateOnly: String, today: String): String = if (dateOnly.length >= 4 && today.length >= 4 && dateOnly.take(4) == today.take(4)) {
    formatShortDate(dateOnly)
} else {
    formatDateWithYear(dateOnly)
}

fun formatMonthTitle(monthId: String): String {
    val parts = monthId.split("-")
    if (parts.size != 2) return monthId
    val names = arrayOf("Enero", "Febrero", "Marzo", "Abril", "Mayo", "Junio", "Julio", "Agosto", "Septiembre", "Octubre", "Noviembre", "Diciembre")
    val m = parts[1].toIntOrNull()?.minus(1)?.takeIf { it in 0..11 } ?: return monthId
    return "${names[m]} ${parts[0]}"
}
