package dev.jesusmolano.expenselog.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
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
import dev.jesusmolano.expenselog.ui.theme.LocalInstrumentPalette
import kotlin.math.abs

/**
 * Pieza firma de Ahorro (`DESIGN.md`): barra segmentada con un segmento por cada apunte del mes
 * frente al objetivo. Las retiradas se trazan vacías en color de error.
 */
@Composable
fun SavingsMeter(
    entries: List<SavingsEntry>,
    target: Double,
    modifier: Modifier = Modifier,
) {
    val palette = LocalInstrumentPalette.current
    val active = entries.filter { it.deletedAt == null }.sortedBy { it.date }
    val total = MoneyMath.roundCents(active.sumOf { it.amount })
    val scaleMax = maxOf(target, active.filter { it.amount > 0 }.sumOf { it.amount }, 1.0)
    val desc = "Medidor de ahorro: ${MoneyMath.formatEur(total)} de objetivo ${MoneyMath.formatEur(target)}"

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(22.dp)
            .semantics { contentDescription = desc },
    ) {
        val trackRadius = CornerRadius(palette.radiusSmall.toPx(), palette.radiusSmall.toPx())
        val gap = 3.dp.toPx()
        val height = size.height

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

        var cursorX = 2.dp.toPx()
        val usableW = (size.width - 4.dp.toPx()).coerceAtLeast(1f)
        for (entry in active) {
            val fraction = (abs(entry.amount) / scaleMax).toFloat().coerceIn(0f, 1f)
            val segW = (usableW * fraction - gap).coerceAtLeast(4.dp.toPx())
            if (entry.amount >= 0) {
                val clampedW = segW.coerceAtMost((size.width - cursorX - 2.dp.toPx()).coerceAtLeast(0f))
                if (clampedW > 0f) {
                    drawRoundRect(
                        color = palette.statusPaid,
                        topLeft = Offset(cursorX, 2.dp.toPx()),
                        size = Size(clampedW, height - 4.dp.toPx()),
                        cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx()),
                    )
                    cursorX += clampedW + gap
                }
            } else {
                // Retirada: marca hueca en el borde derecho de lo acumulado.
                val startX = (cursorX - segW).coerceAtLeast(2.dp.toPx())
                drawRoundRect(
                    color = palette.statusError,
                    topLeft = Offset(startX, 3.dp.toPx()),
                    size = Size(segW.coerceAtMost(usableW), height - 6.dp.toPx()),
                    cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx()),
                    style = Stroke(width = 1.5.dp.toPx()),
                )
            }
        }

        // Marca del objetivo si existe.
        if (target > 0.0) {
            val targetX = ((target / scaleMax).toFloat().coerceIn(0f, 1f) * usableW) + 2.dp.toPx()
            drawLine(
                color = palette.textPrimary,
                start = Offset(targetX, 0f),
                end = Offset(targetX, height),
                strokeWidth = 2.dp.toPx(),
            )
        }
    }
}
