package dev.jesusmolano.expenselog.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.jesusmolano.expenselog.core.model.SavingsEntry
import dev.jesusmolano.expenselog.core.util.MoneyMath
import dev.jesusmolano.expenselog.ui.theme.InstrumentHaptics
import dev.jesusmolano.expenselog.ui.theme.InstrumentMotion
import dev.jesusmolano.expenselog.ui.theme.LocalAnimationsOn
import dev.jesusmolano.expenselog.ui.theme.LocalInstrumentPalette
import dev.jesusmolano.expenselog.ui.theme.MonoCaptionStyle
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt

private data class DepositSegment(
    val entry: SavingsEntry,
    val startValue: Double,
    val endValue: Double,
)

/**
 * Medidor calibrado e interactivo de Ahorro (`DESIGN.md`):
 * - Escala real hasta `max(objetivo, aportaciones, ahorrado + apartable)`.
 * - Las aportaciones no encogen al retirar: la zona retirada se traza rayada al final.
 * - Tocar o arrastrar selecciona un apunte y sincroniza con la lista de movimientos.
 */
@Composable
fun SavingsMeter(
    entries: List<SavingsEntry>,
    target: Double,
    modifier: Modifier = Modifier,
    availableToSetAside: Double = 0.0,
    selectedEntryId: String? = null,
    onSelectEntry: (SavingsEntry?) -> Unit = {},
    onInspectCaptionClick: (SavingsEntry) -> Unit = {},
) {
    val palette = LocalInstrumentPalette.current
    val view = LocalView.current
    val animationsOn = LocalAnimationsOn.current
    val textMeasurer = rememberTextMeasurer()

    val active =
        remember(entries) {
            entries
                .filter { it.deletedAt == null }
                .sortedWith(compareBy<SavingsEntry> { it.date }.thenBy { it.createdAt })
        }
    val deposits = remember(active) { active.filter { it.amount > 0.0 } }
    val withdrawals = remember(active) { active.filter { it.amount < 0.0 } }
    val depositsTotal = remember(deposits) { MoneyMath.roundCents(deposits.sumOf { it.amount }) }
    val withdrawalsTotal = remember(withdrawals) { MoneyMath.roundCents(withdrawals.sumOf { abs(it.amount) }) }
    val netTotal = remember(depositsTotal, withdrawalsTotal) { MoneyMath.roundCents(depositsTotal - withdrawalsTotal) }

    val segments =
        remember(deposits) {
            var cursor = 0.0
            deposits.map { entry ->
                val seg = DepositSegment(entry = entry, startValue = cursor, endValue = cursor + entry.amount)
                cursor += entry.amount
                seg
            }
        }

    val scaleMax =
        remember(target, depositsTotal, withdrawalsTotal, netTotal, availableToSetAside) {
            when {
                target > 0.0 || availableToSetAside > 0.0 -> {
                    maxOf(
                        target,
                        depositsTotal,
                        abs(minOf(netTotal, 0.0)),
                        maxOf(netTotal, 0.0) + availableToSetAside,
                        1.0,
                    )
                }

                depositsTotal > 0.0 -> {
                    maxOf(ceil((depositsTotal * 1.25) / 50.0) * 50.0, 50.0)
                }

                withdrawalsTotal > 0.0 -> {
                    maxOf(ceil((withdrawalsTotal * 1.25) / 50.0) * 50.0, 50.0)
                }

                else -> {
                    1.0
                }
            }
        }

    val lastCount = remember { mutableIntStateOf(deposits.size) }
    val growth = remember { Animatable(if (animationsOn) 0.25f else 1f) }
    LaunchedEffect(deposits.size, netTotal, animationsOn) {
        if (!animationsOn) {
            growth.snapTo(1f)
        } else if (deposits.size > lastCount.intValue) {
            growth.snapTo(0f)
            growth.animateTo(1f, InstrumentMotion.springGentle())
        } else {
            growth.snapTo(0.82f)
            growth.animateTo(1f, InstrumentMotion.springGentle())
        }
        lastCount.intValue = deposits.size
    }

    val animatedScaleMax by animateFloatAsState(
        targetValue = scaleMax.toFloat(),
        animationSpec = InstrumentMotion.maybeSnap(animationsOn, InstrumentMotion.springGentle()),
        label = "savingsScaleMax",
    )

    val goalMet = target > 0.0 && netTotal >= target
    val selectedEntry = remember(active, selectedEntryId) { active.firstOrNull { it.id == selectedEntryId } }
    val currentSelectedId by rememberUpdatedState(selectedEntryId)
    val currentOnSelectEntry by rememberUpdatedState(onSelectEntry)
    val desc =
        remember(netTotal, target, active.size) {
            "Medidor de ahorro: ${MoneyMath.formatEur(netTotal)} de objetivo ${MoneyMath.formatEur(target)}, ${active.size} apuntes"
        }

    fun pickEntryAt(
        x: Float,
        width: Float,
    ): SavingsEntry? {
        if (width <= 0f || active.isEmpty()) return null
        val padPx = 2f
        val usableW = (width - padPx * 2f).coerceAtLeast(1f)
        val valueAtX = (((x - padPx) / usableW).coerceIn(0f, 1f)) * scaleMax
        if (netTotal < 0.0 && withdrawals.isNotEmpty() && valueAtX <= abs(netTotal)) {
            return withdrawals.last()
        }
        if (withdrawalsTotal > 0.0 && depositsTotal > 0.0 && valueAtX in maxOf(netTotal, 0.0)..depositsTotal) {
            return withdrawals.lastOrNull()
        }
        return segments.firstOrNull { valueAtX >= it.startValue && valueAtX <= it.endValue }?.entry
    }

    Column(
        modifier =
        modifier
            .fillMaxWidth()
            .semantics { contentDescription = desc },
    ) {
        Canvas(
            modifier =
            Modifier
                .fillMaxWidth()
                .height(48.dp)
                .pointerInput(segments, withdrawals, scaleMax, netTotal) {
                    detectTapGestures { offset ->
                        val hit = pickEntryAt(offset.x, size.width.toFloat())
                        if (hit == null || hit.id == currentSelectedId) {
                            currentOnSelectEntry(null)
                        } else {
                            InstrumentHaptics.step(view)
                            currentOnSelectEntry(hit)
                        }
                    }
                }.pointerInput(segments, withdrawals, scaleMax, netTotal) {
                    detectHorizontalDragGestures { change, _ ->
                        val hit = pickEntryAt(change.position.x, size.width.toFloat())
                        if (hit != null && hit.id != currentSelectedId) {
                            InstrumentHaptics.step(view)
                            currentOnSelectEntry(hit)
                        }
                    }
                },
        ) {
            val effectiveScaleMax = (if (animationsOn) animatedScaleMax.toDouble() else scaleMax).coerceAtLeast(1.0)
            val trackH = 26.dp.toPx()
            val trackTop = 4.dp.toPx()
            val pad = 2.dp.toPx()
            val gap = 2.dp.toPx()
            val usableW = (size.width - pad * 2f).coerceAtLeast(1f)
            val trackRadius = CornerRadius(palette.radiusSmall.toPx(), palette.radiusSmall.toPx())
            val segRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx())
            val growthVal = if (animationsOn) growth.value else 1f

            // Carril mate con borde fino.
            drawRoundRect(
                color = palette.surfaceVariant,
                topLeft = Offset(0f, trackTop),
                size = Size(size.width, trackH),
                cornerRadius = trackRadius,
            )
            drawRoundRect(
                color = palette.borderHairline,
                topLeft = Offset(0f, trackTop),
                size = Size(size.width, trackH),
                cornerRadius = trackRadius,
                style = Stroke(width = 1.dp.toPx()),
            )

            // Marcas suaves de margen apartable disponible.
            if (availableToSetAside > 0.0 && netTotal >= 0.0) {
                val availStartX = pad + ((netTotal / effectiveScaleMax).toFloat().coerceIn(0f, 1f) * usableW)
                val availEndX =
                    pad + (((netTotal + availableToSetAside) / effectiveScaleMax).toFloat().coerceIn(0f, 1f) * usableW)
                val dotStep = 6.dp.toPx()
                var dx = availStartX + 4.dp.toPx()
                while (dx < availEndX - 2.dp.toPx()) {
                    drawLine(
                        color = palette.accent.copy(alpha = 0.35f),
                        start = Offset(dx, trackTop + trackH * 0.5f - 2.dp.toPx()),
                        end = Offset(dx, trackTop + trackH * 0.5f + 2.dp.toPx()),
                        strokeWidth = 1.dp.toPx(),
                    )
                    dx += dotStep
                }
            }

            // Caso neto negativo: barra clara de retirada neta en statusError.
            if (netTotal < 0.0) {
                val negW = ((abs(netTotal) / effectiveScaleMax).toFloat().coerceIn(0f, 1f) * usableW) * growthVal
                if (negW > 0f) {
                    drawRoundRect(
                        color = palette.statusError.copy(alpha = 0.24f),
                        topLeft = Offset(pad, trackTop + pad),
                        size = Size(negW, trackH - pad * 2f),
                        cornerRadius = segRadius,
                    )
                    drawRoundRect(
                        color = palette.statusError,
                        topLeft = Offset(pad, trackTop + pad),
                        size = Size(negW, trackH - pad * 2f),
                        cornerRadius = segRadius,
                        style = Stroke(width = 1.4.dp.toPx()),
                    )
                }
            } else {
                // Segmentos de aportación reales (no encogen al haber retiradas).
                segments.forEachIndexed { idx, seg ->
                    val xStart = pad + ((seg.startValue / effectiveScaleMax).toFloat().coerceIn(0f, 1f) * usableW)
                    val xEnd = pad + ((seg.endValue / effectiveScaleMax).toFloat().coerceIn(0f, 1f) * usableW)
                    val rawW = (xEnd - xStart - if (idx < segments.lastIndex) gap else 0f).coerceAtLeast(2.dp.toPx())
                    val isNewest = idx == segments.lastIndex
                    val segW = (if (isNewest) rawW * growthVal else rawW).coerceAtLeast(0f)
                    if (segW > 0f) {
                        val isSelected = selectedEntryId != null && seg.entry.id == selectedEntryId
                        val dim = selectedEntryId != null && !isSelected
                        val baseColor =
                            when {
                                isSelected -> palette.accent
                                goalMet -> palette.statusPaid
                                else -> palette.textPrimary.copy(alpha = 0.80f)
                            }
                        drawRoundRect(
                            color = if (dim) baseColor.copy(alpha = baseColor.alpha * 0.42f) else baseColor,
                            topLeft = Offset(xStart, trackTop + pad),
                            size = Size(segW.coerceAtMost((size.width - pad - xStart).coerceAtLeast(0f)), trackH - pad * 2f),
                            cornerRadius = segRadius,
                        )
                    }
                }

                // Zona retirada rayada diagonal al final sin encoger las aportaciones previas.
                if (withdrawalsTotal > 0.0 && depositsTotal > 0.0) {
                    val wStartX = pad + ((netTotal / effectiveScaleMax).toFloat().coerceIn(0f, 1f) * usableW)
                    val wEndX = pad + ((depositsTotal / effectiveScaleMax).toFloat().coerceIn(0f, 1f) * usableW)
                    val wWidth = (wEndX - wStartX).coerceAtLeast(4.dp.toPx()).coerceAtMost((size.width - pad - wStartX).coerceAtLeast(0f))
                    val wTop = trackTop + pad
                    val wHeight = trackH - pad * 2f
                    val isWithdrawalSelected = selectedEntryId != null && withdrawals.any { it.id == selectedEntryId }
                    if (wWidth > 0f) {
                        drawRoundRect(
                            color = palette.surface.copy(alpha = if (isWithdrawalSelected) 0.88f else 0.72f),
                            topLeft = Offset(wStartX, wTop),
                            size = Size(wWidth, wHeight),
                            cornerRadius = segRadius,
                        )
                        clipRect(
                            left = wStartX,
                            top = wTop,
                            right = wStartX + wWidth,
                            bottom = wTop + wHeight,
                        ) {
                            val step = 6.dp.toPx()
                            var hx = wStartX - wHeight
                            while (hx < wStartX + wWidth + wHeight) {
                                drawLine(
                                    color = palette.statusError.copy(alpha = if (isWithdrawalSelected) 1f else 0.82f),
                                    start = Offset(hx, wTop + wHeight),
                                    end = Offset(hx + wHeight, wTop),
                                    strokeWidth = 1.4.dp.toPx(),
                                )
                                hx += step
                            }
                        }
                        drawRoundRect(
                            color = palette.statusError,
                            topLeft = Offset(wStartX, wTop),
                            size = Size(wWidth, wHeight),
                            cornerRadius = segRadius,
                            style = Stroke(width = if (isWithdrawalSelected) 1.8.dp.toPx() else 1.2.dp.toPx()),
                        )
                    }
                }
            }

            // Marca calibrada de objetivo con muesca superior.
            if (target > 0.0) {
                val targetX = pad + ((target / effectiveScaleMax).toFloat().coerceIn(0f, 1f) * usableW)
                val markerColor = if (goalMet) palette.statusPaid else palette.textPrimary
                drawLine(
                    color = markerColor,
                    start = Offset(targetX, trackTop - 2.dp.toPx()),
                    end = Offset(targetX, trackTop + trackH + 3.dp.toPx()),
                    strokeWidth = 2.dp.toPx(),
                )
                val notchHalf = 3.5.dp.toPx()
                val notchPath =
                    Path().apply {
                        moveTo(targetX - notchHalf, trackTop - 3.dp.toPx())
                        lineTo(targetX + notchHalf, trackTop - 3.dp.toPx())
                        lineTo(targetX, trackTop + 1.5.dp.toPx())
                        close()
                    }
                drawPath(path = notchPath, color = markerColor)
            }

            // Etiquetas de escala: 0, objetivo (si hay hueco) y tope.
            val labelY = trackTop + trackH + 4.dp.toPx()
            val zeroLayout = textMeasurer.measure("0", style = MonoCaptionStyle.copy(color = palette.textMuted))
            drawText(zeroLayout, topLeft = Offset(0f, labelY))

            val maxLabel = compactScaleLabel(effectiveScaleMax)
            val maxLayout = textMeasurer.measure(maxLabel, style = MonoCaptionStyle.copy(color = palette.textMuted))
            val maxX = (size.width - maxLayout.size.width).coerceAtLeast(0f)
            drawText(maxLayout, topLeft = Offset(maxX, labelY))

            if (target > 0.0) {
                val targetX = pad + ((target / effectiveScaleMax).toFloat().coerceIn(0f, 1f) * usableW)
                val targetLayout =
                    textMeasurer.measure(
                        compactScaleLabel(target),
                        style = MonoCaptionStyle.copy(color = if (goalMet) palette.statusPaid else palette.textSecondary),
                    )
                val tLeft = (targetX - targetLayout.size.width / 2f).coerceIn(0f, size.width - targetLayout.size.width)
                val clearsZero = tLeft > zeroLayout.size.width + 8.dp.toPx()
                val clearsMax = tLeft + targetLayout.size.width < maxX - 8.dp.toPx()
                if (clearsZero && clearsMax) {
                    drawText(targetLayout, topLeft = Offset(tLeft, labelY))
                }
            }
        }

        // Pie interactivo vinculado con la lista de movimientos.
        Row(
            modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = if (selectedEntry != null) 48.dp else 24.dp)
                .then(
                    if (selectedEntry != null) {
                        Modifier.clickable { onInspectCaptionClick(selectedEntry) }
                    } else {
                        Modifier
                    },
                ).padding(top = 2.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (selectedEntry != null) {
                val entryLabel = selectedEntry.note ?: if (selectedEntry.amount < 0.0) "Retirada" else "Aportación"
                Text(
                    text = "${formatShortDate(selectedEntry.date)} · $entryLabel · editar",
                    style = MonoCaptionStyle,
                    color = palette.accentText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = MoneyMath.formatEur(selectedEntry.amount, signed = true),
                    style = MonoCaptionStyle,
                    color = if (selectedEntry.amount < 0.0) palette.statusError else palette.textPrimary,
                    maxLines = 1,
                )
            } else if (withdrawalsTotal > 0.0 && depositsTotal > 0.0) {
                Text(
                    text = "Aportado ${MoneyMath.formatEur(depositsTotal)} · Retirado ${MoneyMath.formatEur(withdrawalsTotal)}",
                    style = MonoCaptionStyle,
                    color = palette.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            } else if (active.isNotEmpty()) {
                Text(
                    text = "Toca un segmento para ver su apunte",
                    style = MonoCaptionStyle,
                    color = palette.textMuted,
                    maxLines = 1,
                )
            } else {
                Spacer(Modifier.height(1.dp))
            }
        }
    }
}

private fun compactScaleLabel(value: Double): String {
    val rounded = value.roundToInt()
    return if (rounded >= 1000) {
        val formatted =
            String
                .format(java.util.Locale.forLanguageTag("es-ES"), "%,d", rounded)
        "$formatted €"
    } else {
        "$rounded €"
    }
}
