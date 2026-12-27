package dev.jesusmolano.expenselog.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.jesusmolano.expenselog.core.model.SavingsEntry
import dev.jesusmolano.expenselog.core.util.MoneyMath
import dev.jesusmolano.expenselog.ui.theme.InstrumentMotion
import dev.jesusmolano.expenselog.ui.theme.LocalAnimationsOn
import dev.jesusmolano.expenselog.ui.theme.LocalInstrumentPalette
import kotlin.math.abs

/**
 * Barra segmentada de Ahorro (M15) con animación suave de proporciones:
 * el relleno verde representa exactamente el ahorro NETO (`aportaciones - retiradas`).
 */
@Composable
fun SavingsMeter(
    entries: List<SavingsEntry>,
    target: Double,
    modifier: Modifier = Modifier,
) {
    val palette = LocalInstrumentPalette.current
    val animationsOn = LocalAnimationsOn.current
    val active = entries.filter { it.deletedAt == null }.sortedBy { it.date }
    val depositsList = active.filter { it.amount > 0.0 }
    val depositsTotal = depositsList.sumOf { it.amount }
    val withdrawalsTotal = active.filter { it.amount < 0.0 }.sumOf { abs(it.amount) }
    val netTotal = (depositsTotal - withdrawalsTotal).coerceAtLeast(0.0)
    val scaleMax = maxOf(target, depositsTotal, 1.0)
    val desc = "Medidor de ahorro: ${MoneyMath.formatEur(MoneyMath.roundCents(depositsTotal - withdrawalsTotal))} de objetivo ${MoneyMath.formatEur(target)}"

    val gentleSpec = InstrumentMotion.maybeSnap<Float>(animationsOn, InstrumentMotion.springGentle())
    val netRatio by animateFloatAsState(
        targetValue = (netTotal / scaleMax).toFloat().coerceIn(0f, 1f),
        animationSpec = gentleSpec,
        label = "savingsNetRatio",
    )
    val grossRatio by animateFloatAsState(
        targetValue = (depositsTotal / scaleMax).toFloat().coerceIn(0f, 1f),
        animationSpec = gentleSpec,
        label = "savingsGrossRatio",
    )
    val targetRatio by animateFloatAsState(
        targetValue = if (target > 0.0) (target / scaleMax).toFloat().coerceIn(0f, 1f) else 0f,
        animationSpec = gentleSpec,
        label = "savingsTargetRatio",
    )

    Canvas(
        modifier =
        modifier
            .fillMaxWidth()
            .height(22.dp)
            .semantics { contentDescription = desc },
    ) {
        val trackRadius = CornerRadius(palette.radiusSmall.toPx(), palette.radiusSmall.toPx())
        val pad = 2.dp.toPx()
        val gap = 2.dp.toPx()
        val height = size.height
        val usableW = (size.width - pad * 2).coerceAtLeast(1f)

        drawRoundRect(
            color = palette.surfaceVariant,
            topLeft = Offset.Zero,
            size = Size(size.width, height),
            cornerRadius = trackRadius,
        )
        drawRoundRect(
            color = palette.borderHairline,
            topLeft = Offset.Zero,
            size = Size(size.width, height),
            cornerRadius = trackRadius,
            style = Stroke(width = 1.dp.toPx()),
        )

        val netWidth = netRatio.coerceIn(0f, 1f) * usableW
        var cursorX = pad
        if (depositsTotal > 0.0 && netWidth > 0f) {
            depositsList.forEach { entry ->
                val share = (entry.amount / depositsTotal).toFloat()
                val segW = (netWidth * share - gap).coerceAtLeast(2.dp.toPx())
                    .coerceAtMost((pad + netWidth - cursorX).coerceAtLeast(0f))
                if (segW > 0f) {
                    drawRoundRect(
                        color = palette.statusPaid,
                        topLeft = Offset(cursorX, pad),
                        size = Size(segW, height - pad * 2),
                        cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx()),
                    )
                    cursorX += segW + gap
                }
            }
        }

        if (withdrawalsTotal > 0.0 && depositsTotal > 0.0) {
            val withdrawnStart = pad + netWidth
            val grossWidth = grossRatio.coerceIn(0f, 1f) * usableW
            val withdrawnWidth = (grossWidth - netWidth - gap).coerceAtLeast(3.dp.toPx())
                .coerceAtMost((size.width - withdrawnStart - pad).coerceAtLeast(0f))
            if (withdrawnWidth > 0f) {
                drawRoundRect(
                    color = palette.statusError,
                    topLeft = Offset(withdrawnStart + 1.dp.toPx(), pad + 1.dp.toPx()),
                    size = Size(withdrawnWidth, height - pad * 2 - 2.dp.toPx()),
                    cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx()),
                    style = Stroke(width = 1.3.dp.toPx()),
                )
            }
        }

        if (target > 0.0) {
            val targetX = (targetRatio.coerceIn(0f, 1f) * usableW) + pad
            drawLine(
                color = palette.textPrimary,
                start = Offset(targetX, 0f),
                end = Offset(targetX, height),
                strokeWidth = 2.dp.toPx(),
            )
        }
    }
}
