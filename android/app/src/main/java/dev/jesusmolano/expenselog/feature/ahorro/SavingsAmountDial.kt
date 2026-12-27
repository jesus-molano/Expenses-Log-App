package dev.jesusmolano.expenselog.feature.ahorro

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import dev.jesusmolano.expenselog.core.util.MoneyMath
import dev.jesusmolano.expenselog.ui.theme.InstrumentHaptics
import dev.jesusmolano.expenselog.ui.theme.LocalInstrumentPalette
import dev.jesusmolano.expenselog.ui.theme.MonoCaptionStyle
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt

private fun computeDialMax(
    maxAmount: Double,
    targetLandmark: Double?,
    availableLandmark: Double?,
): Double {
    val raw = maxOf(maxAmount, targetLandmark ?: 0.0, availableLandmark ?: 0.0, 100.0)
    val block = if (raw <= 1000.0) 50.0 else 100.0
    return (ceil(raw / block) * block).coerceAtLeast(100.0)
}

/**
 * Dial táctil horizontal de precisión para `SavingsEntrySheet`: pasos calibrados de 5 €/10 €
 * con retenes hápticos magnéticos en el objetivo pendiente y en el margen apartable.
 * La escala no se encoge durante un gesto de arrastre para evitar saltos o cancelaciones.
 */
@Composable
fun SavingsAmountDial(
    amount: Double,
    maxAmount: Double,
    targetLandmark: Double?,
    availableLandmark: Double?,
    onAmountChange: (Double) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalInstrumentPalette.current
    val view = LocalView.current
    val textMeasurer = rememberTextMeasurer(cacheSize = 16)

    var isDragging by remember { mutableStateOf(false) }
    var stableMax by remember(targetLandmark, availableLandmark) {
        mutableDoubleStateOf(computeDialMax(maxAmount, targetLandmark, availableLandmark))
    }
    LaunchedEffect(amount, maxAmount, isDragging) {
        if (!isDragging) {
            val needed = computeDialMax(maxOf(maxAmount, amount), targetLandmark, availableLandmark)
            if (needed > stableMax) {
                stableMax = needed
            }
        }
    }

    val currentAmount by rememberUpdatedState(amount)
    val currentMax by rememberUpdatedState(stableMax)
    val currentOnAmountChange by rememberUpdatedState(onAmountChange)

    var lastEmitted by remember { mutableDoubleStateOf(amount) }
    var lastHitLimit by remember { mutableStateOf(false) }
    var snappedLandmark by remember { mutableStateOf<Double?>(null) }

    fun emitAt(
        x: Float,
        width: Float,
        padPx: Float,
    ) {
        if (width <= 0f) return
        val maxVal = currentMax
        val step = if (maxVal <= 1000.0) 5.0 else 10.0
        val usable = (width - padPx * 2f).coerceAtLeast(1f)
        val fraction = ((x - padPx) / usable).coerceIn(0f, 1f)
        var raw = ((fraction * maxVal) / step).roundToInt() * step

        val landmarks =
            listOfNotNull(
                targetLandmark?.takeIf { it > 0.0 && it <= maxVal },
                availableLandmark?.takeIf { it > 0.0 && it <= maxVal },
            )
        val nearLandmark = landmarks.firstOrNull { abs(it - raw) <= step }
        if (nearLandmark != null) {
            raw = MoneyMath.roundCents(nearLandmark)
            if (snappedLandmark != nearLandmark) {
                snappedLandmark = nearLandmark
                InstrumentHaptics.threshold(view, armed = true)
            }
        } else {
            snappedLandmark = null
        }

        val clamped = raw.coerceIn(0.0, maxVal)
        val atLimit = clamped == 0.0 || clamped == maxVal
        if (atLimit && !lastHitLimit) {
            InstrumentHaptics.limit(view)
        } else if (!atLimit && clamped != lastEmitted && nearLandmark == null) {
            InstrumentHaptics.step(view)
        }
        lastHitLimit = atLimit
        if (clamped != lastEmitted) {
            lastEmitted = clamped
            currentOnAmountChange(clamped)
        }
    }

    val desc = "Dial de importe: ${MoneyMath.formatEur(amount)} de máximo ${MoneyMath.formatEur(stableMax)}"

    Canvas(
        modifier =
        modifier
            .fillMaxWidth()
            .height(58.dp)
            .semantics { contentDescription = desc }
            .pointerInput(targetLandmark, availableLandmark) {
                val padPx = 8.dp.toPx()
                detectTapGestures { offset ->
                    lastEmitted = currentAmount
                    emitAt(offset.x, size.width.toFloat(), padPx)
                }
            }.pointerInput(targetLandmark, availableLandmark) {
                val padPx = 8.dp.toPx()
                detectHorizontalDragGestures(
                    onDragStart = {
                        isDragging = true
                        lastEmitted = currentAmount
                        lastHitLimit = false
                        snappedLandmark = null
                    },
                    onHorizontalDrag = { change, _ ->
                        emitAt(change.position.x, size.width.toFloat(), padPx)
                    },
                    onDragEnd = { isDragging = false },
                    onDragCancel = { isDragging = false },
                )
            },
    ) {
        val pad = 8.dp.toPx()
        val usable = (size.width - pad * 2f).coerceAtLeast(1f)
        val railY = 30.dp.toPx()
        val displayMax = stableMax

        drawRoundRect(
            color = palette.surfaceVariant,
            topLeft = Offset(pad, railY - 3.dp.toPx()),
            size = Size(usable, 6.dp.toPx()),
            cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx()),
        )

        val currentFraction = (amount / displayMax).toFloat().coerceIn(0f, 1f)
        val cursorX = pad + currentFraction * usable
        if (currentFraction > 0f) {
            drawRoundRect(
                color = palette.accent.copy(alpha = 0.85f),
                topLeft = Offset(pad, railY - 3.dp.toPx()),
                size = Size((cursorX - pad).coerceAtLeast(0f), 6.dp.toPx()),
                cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx()),
            )
        }

        val tickCount = 20
        for (i in 0..tickCount) {
            val tx = pad + (i.toFloat() / tickCount) * usable
            val major = i % 5 == 0
            val h = if (major) 10.dp.toPx() else 5.dp.toPx()
            drawLine(
                color = if (major) palette.borderControl else palette.borderHairline,
                start = Offset(tx, railY + 5.dp.toPx()),
                end = Offset(tx, railY + 5.dp.toPx() + h),
                strokeWidth = 1.dp.toPx(),
            )
        }

        val landmarkList =
            buildList {
                targetLandmark?.takeIf { it > 0.0 && it <= displayMax }?.let { add(it to "Obj.") }
                availableLandmark?.takeIf { it > 0.0 && it <= displayMax }?.let { avail ->
                    val distinct = targetLandmark == null || abs(avail - targetLandmark) > displayMax * 0.14
                    if (distinct) add(avail to "Máx.")
                }
            }
        landmarkList.forEach { (value, label) ->
            val lx = pad + ((value / displayMax).toFloat().coerceIn(0f, 1f) * usable)
            val color = if (label == "Obj.") palette.statusPaid else palette.textSecondary
            drawLine(
                color = color,
                start = Offset(lx, 17.dp.toPx()),
                end = Offset(lx, railY + 6.dp.toPx()),
                strokeWidth = 1.6.dp.toPx(),
            )
            val textLayout = textMeasurer.measure(label, style = MonoCaptionStyle.copy(color = color))
            val labelX = (lx - textLayout.size.width / 2f).coerceIn(0f, size.width - textLayout.size.width)
            drawText(textLayout, topLeft = Offset(labelX, 1.dp.toPx()))
        }

        drawRoundRect(
            color = palette.accent,
            topLeft = Offset(cursorX - 2.dp.toPx(), railY - 12.dp.toPx()),
            size = Size(4.dp.toPx(), 24.dp.toPx()),
            cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx()),
        )

        val zeroLayout = textMeasurer.measure("0", style = MonoCaptionStyle.copy(color = palette.textMuted))
        drawText(zeroLayout, topLeft = Offset(pad - 2.dp.toPx(), size.height - 14.dp.toPx()))
        val maxLayout = textMeasurer.measure("${displayMax.roundToInt()} €", style = MonoCaptionStyle.copy(color = palette.textMuted))
        drawText(maxLayout, topLeft = Offset((size.width - maxLayout.size.width - pad).coerceAtLeast(0f), size.height - 14.dp.toPx()))
    }
}
