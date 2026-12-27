package dev.jesusmolano.expenselog.feature.ahorro

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Canvas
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.jesusmolano.expenselog.core.domain.AnnualSavingsSummary
import dev.jesusmolano.expenselog.core.model.PlanPhase
import dev.jesusmolano.expenselog.core.util.MoneyMath
import dev.jesusmolano.expenselog.ui.theme.InstrumentHaptics
import dev.jesusmolano.expenselog.ui.theme.InstrumentMotion
import dev.jesusmolano.expenselog.ui.theme.LocalAnimationsOn
import dev.jesusmolano.expenselog.ui.theme.LocalInstrumentPalette
import dev.jesusmolano.expenselog.ui.theme.MonoCaptionStyle
import kotlin.math.abs

/**
 * Regla anual de ahorro (hermana de `CycleRuler`, `DESIGN.md`):
 * doce columnas con muesca de objetivo por mes, barras negativas bajo línea base y scrubbing
 * táctil con háptica para saltar directamente a cualquier mes.
 */
@Composable
fun AnnualSavingsRuler(
    summary: AnnualSavingsSummary,
    selectedMonthId: String,
    onSelectMonth: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalInstrumentPalette.current
    val view = LocalView.current
    val animationsOn = LocalAnimationsOn.current
    val textMeasurer = rememberTextMeasurer(cacheSize = 32)

    var inspectedIdx by remember(summary.year) { mutableStateOf<Int?>(null) }
    val selectedIdx = summary.months.indexOfFirst { it.monthId == selectedMonthId }.takeIf { it >= 0 }
    val activeIdx = inspectedIdx ?: selectedIdx ?: summary.months.indexOfLast { it.phase != PlanPhase.PROJECTED }.coerceAtLeast(0)

    val reveal = remember { Animatable(if (animationsOn) 0f else 1f) }
    LaunchedEffect(summary.year, animationsOn) {
        if (animationsOn) {
            reveal.snapTo(0f)
            reveal.animateTo(1f, InstrumentMotion.move())
        } else {
            reveal.snapTo(1f)
        }
    }

    val maxPos =
        remember(summary) {
            summary.months
                .maxOfOrNull { maxOf(it.netSaved, it.target, 0.0) }
                ?.coerceAtLeast(1.0) ?: 1.0
        }
    val maxNeg =
        remember(summary) {
            summary.months
                .maxOfOrNull { abs(minOf(it.netSaved, 0.0)) } ?: 0.0
        }
    val hasNegative = maxNeg > 0.0
    val desc =
        remember(summary) {
            "Regla anual de ahorro ${summary.year}: acumulado ${MoneyMath.formatEur(summary.ytdSaved)}"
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
                .height(92.dp)
                .pointerInput(summary.months) {
                    detectTapGestures { offset ->
                        val idx = ((offset.x / size.width) * 12).toInt().coerceIn(0, 11)
                        val month = summary.months[idx]
                        inspectedIdx = null
                        InstrumentHaptics.step(view)
                        onSelectMonth(month.monthId)
                    }
                }.pointerInput(summary.months) {
                    detectHorizontalDragGestures(
                        onHorizontalDrag = { change, _ ->
                            val idx = ((change.position.x / size.width) * 12).toInt().coerceIn(0, 11)
                            if (inspectedIdx != idx) {
                                inspectedIdx = idx
                                InstrumentHaptics.step(view)
                            }
                        },
                        onDragEnd = {
                            inspectedIdx?.let { idx ->
                                val month = summary.months[idx]
                                onSelectMonth(month.monthId)
                            }
                            inspectedIdx = null
                        },
                        onDragCancel = { inspectedIdx = null },
                    )
                },
        ) {
            val slotW = size.width / 12f
            val barW = (slotW * 0.48f).coerceIn(6.dp.toPx(), 16.dp.toPx())
            val labelsH = 18.dp.toPx()
            val topPad = 8.dp.toPx()
            val usableH = (size.height - labelsH - topPad).coerceAtLeast(24.dp.toPx())
            val negSpace = if (hasNegative) usableH * 0.24f else 0f
            val posSpace = usableH - negSpace
            val baselineY = topPad + posSpace
            val factor = if (animationsOn) reveal.value else 1f
            val radius = CornerRadius(2.dp.toPx(), 2.dp.toPx())

            drawLine(
                color = palette.borderHairline,
                start = Offset(0f, baselineY),
                end = Offset(size.width, baselineY),
                strokeWidth = 1.dp.toPx(),
            )

            summary.months.forEachIndexed { idx, item ->
                val cx = idx * slotW + slotW / 2f
                val isActive = idx == activeIdx
                val isProjectedEmpty = item.phase == PlanPhase.PROJECTED && item.netSaved == 0.0
                val metGoal = item.target > 0.0 && item.netSaved >= item.target

                if (!isProjectedEmpty && item.netSaved > 0.0) {
                    val h = ((item.netSaved / maxPos).toFloat() * posSpace * factor).coerceAtLeast(2.dp.toPx())
                    val color =
                        when {
                            isActive -> palette.accent
                            metGoal -> palette.statusPaid
                            else -> palette.textSecondary.copy(alpha = 0.72f)
                        }
                    drawRoundRect(
                        color = color,
                        topLeft = Offset(cx - barW / 2f, baselineY - h),
                        size = Size(barW, h),
                        cornerRadius = radius,
                    )
                } else if (item.netSaved < 0.0 && maxNeg > 0.0) {
                    val h = ((abs(item.netSaved) / maxNeg).toFloat() * negSpace * factor).coerceAtLeast(3.dp.toPx())
                    drawRoundRect(
                        color = if (isActive) palette.statusError else palette.statusError.copy(alpha = 0.78f),
                        topLeft = Offset(cx - barW / 2f, baselineY + 1.dp.toPx()),
                        size = Size(barW, h),
                        cornerRadius = radius,
                    )
                }

                // Muesca horizontal de objetivo en cada columna.
                if (item.target > 0.0) {
                    val ty = baselineY - ((item.target / maxPos).toFloat() * posSpace).coerceAtLeast(2.dp.toPx())
                    val tickHalf = barW * 0.62f
                    drawLine(
                        color =
                        when {
                            isProjectedEmpty -> palette.borderControl
                            isActive -> palette.textPrimary
                            else -> palette.textPrimary.copy(alpha = 0.68f)
                        },
                        start = Offset(cx - tickHalf, ty),
                        end = Offset(cx + tickHalf, ty),
                        strokeWidth = if (isActive) 2.dp.toPx() else 1.4.dp.toPx(),
                    )
                }

                val letterLayout =
                    textMeasurer.measure(
                        text = item.shortLetter,
                        style = MonoCaptionStyle.copy(color = if (isActive) palette.accentText else palette.textMuted),
                    )
                drawText(
                    letterLayout,
                    topLeft = Offset(cx - letterLayout.size.width / 2f, size.height - labelsH + 3.dp.toPx()),
                )

                if (isActive) {
                    drawLine(
                        color = palette.accent,
                        start = Offset(cx - barW * 0.4f, size.height - 1.dp.toPx()),
                        end = Offset(cx + barW * 0.4f, size.height - 1.dp.toPx()),
                        strokeWidth = 2.dp.toPx(),
                    )
                }
            }
        }

        val item = summary.months.getOrNull(activeIdx)
        if (item != null) {
            Row(
                modifier =
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 24.dp)
                    .padding(top = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val statusText =
                    when {
                        item.phase == PlanPhase.PROJECTED && item.netSaved == 0.0 -> "previsto"
                        item.target > 0.0 -> "obj. ${MoneyMath.formatEur(item.target)}"
                        else -> "sin objetivo"
                    }
                Text(
                    text = "${item.label} ${summary.year} · $statusText",
                    style = MonoCaptionStyle,
                    color = palette.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = MoneyMath.formatEur(item.netSaved, signed = item.netSaved < 0.0),
                    style = MonoCaptionStyle,
                    color =
                    when {
                        item.netSaved < 0.0 -> palette.statusError
                        item.target > 0.0 && item.netSaved >= item.target -> palette.statusPaid
                        else -> palette.textPrimary
                    },
                    maxLines = 1,
                )
            }
        }
    }
}
