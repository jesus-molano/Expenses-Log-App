package dev.jesusmolano.expenselog.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.jesusmolano.expenselog.core.domain.Calendar
import dev.jesusmolano.expenselog.core.domain.DateRange
import dev.jesusmolano.expenselog.core.model.ExpenseOccurrence
import dev.jesusmolano.expenselog.core.model.OccurrenceStatus
import dev.jesusmolano.expenselog.core.util.MoneyMath
import dev.jesusmolano.expenselog.ui.theme.InstrumentHaptics
import dev.jesusmolano.expenselog.ui.theme.LocalInstrumentPalette
import dev.jesusmolano.expenselog.ui.theme.MonoCaptionStyle
import java.time.LocalDate
import kotlin.math.sqrt

private data class RulerDay(
    val date: String,
    val dayLabel: String,
    val dueTotal: Double,
    val paidTotal: Double,
    val overdueTotal: Double,
    val items: List<ExpenseOccurrence>,
)

/**
 * Regla graduada del ciclo (`DESIGN.md`): segmentos apilados proporcionales cuando un día mezcla
 * cobros pagados y pendientes (L1), escala raíz cuadrada para que recibos pequeños sigan legibles,
 * cursor «hoy» y elipsis con importe fijo a la derecha (L2).
 */
@Composable
fun CycleRuler(
    range: DateRange,
    occurrences: List<ExpenseOccurrence>,
    today: String,
    modifier: Modifier = Modifier,
) {
    val palette = LocalInstrumentPalette.current
    val view = LocalView.current
    val textMeasurer = rememberTextMeasurer()

    val days =
        remember(range, occurrences, today) {
            val totalDays = (Calendar.daysBetween(range.start, range.end) + 1).coerceIn(1, 35)
            val startDate = LocalDate.parse(range.start)
            val byDate = occurrences.filter { it.status != OccurrenceStatus.SKIPPED }.groupBy { it.dueDate }
            (0 until totalDays).map { idx ->
                val date = startDate.plusDays(idx.toLong())
                val dateStr = date.toString()
                val list = byDate[dateStr].orEmpty()
                RulerDay(
                    date = dateStr,
                    dayLabel = date.dayOfMonth.toString(),
                    dueTotal =
                    list
                        .filter { it.status == OccurrenceStatus.DUE && it.estimatedChargeDate >= today }
                        .sumOf { it.template.amount },
                    paidTotal = list.filter { it.status == OccurrenceStatus.PAID }.sumOf { it.template.amount },
                    overdueTotal =
                    list
                        .filter { it.status == OccurrenceStatus.DUE && it.estimatedChargeDate < today }
                        .sumOf { it.template.amount },
                    items = list,
                )
            }
        }

    val maxSqrtTotal =
        remember(days) {
            days.maxOfOrNull { sqrt(it.dueTotal + it.paidTotal + it.overdueTotal) }?.coerceAtLeast(1.0) ?: 1.0
        }
    val todayIdx = remember(days, today) { days.indexOfFirst { it.date == today } }
    var inspectedIdx by remember(range) { mutableStateOf<Int?>(null) }

    val summaryDesc =
        remember(days) {
            val dueCount = days.sumOf { d -> d.items.count { it.status == OccurrenceStatus.DUE } }
            val paidCount = days.sumOf { d -> d.items.count { it.status == OccurrenceStatus.PAID } }
            "Regla del ciclo: $dueCount cobros pendientes y $paidCount pagados"
        }

    Column(
        modifier =
        modifier
            .fillMaxWidth()
            .semantics { contentDescription = summaryDesc },
    ) {
        Canvas(
            modifier =
            Modifier
                .fillMaxWidth()
                .height(84.dp)
                .pointerInput(days) {
                    detectTapGestures { offset ->
                        val idx = ((offset.x / size.width) * days.size).toInt().coerceIn(0, days.lastIndex)
                        if (inspectedIdx != idx) {
                            inspectedIdx = idx
                            InstrumentHaptics.step(view)
                        } else {
                            inspectedIdx = null
                        }
                    }
                }.pointerInput(days) {
                    detectHorizontalDragGestures(
                        onHorizontalDrag = { change, _ ->
                            val idx = ((change.position.x / size.width) * days.size).toInt().coerceIn(0, days.lastIndex)
                            if (inspectedIdx != idx) {
                                inspectedIdx = idx
                                InstrumentHaptics.step(view)
                            }
                        },
                    )
                },
        ) {
            val baseY = size.height - 20.dp.toPx()
            val maxBarH = size.height - 32.dp.toPx()
            val slotW = size.width / days.size.coerceAtLeast(1)
            val barW = (slotW * 0.56f).coerceIn(3.dp.toPx(), 10.dp.toPx())
            val radius = CornerRadius(1.5.dp.toPx(), 1.5.dp.toPx())

            drawLine(
                color = palette.borderHairline,
                start = Offset(0f, baseY),
                end = Offset(size.width, baseY),
                strokeWidth = 1.dp.toPx(),
            )

            days.forEachIndexed { idx, day ->
                val cx = idx * slotW + slotW / 2f
                val total = day.dueTotal + day.paidTotal + day.overdueTotal

                val tickH = if (idx == 0 || idx == days.lastIndex || (idx + 1) % 5 == 0) 6.dp.toPx() else 3.dp.toPx()
                drawLine(
                    color = if (inspectedIdx == idx) palette.accentText else palette.borderHairline,
                    start = Offset(cx, baseY),
                    end = Offset(cx, baseY + tickH),
                    strokeWidth = 1.dp.toPx(),
                )

                if (total > 0.0) {
                    val totalH = ((sqrt(total) / maxSqrtTotal).toFloat() * maxBarH).coerceAtLeast(8.dp.toPx())
                    val left = cx - barW / 2f
                    var cursorY = baseY

                    // L1: apila pagado (contorno), pendiente (acento) y atrasado (aviso) proporcionalmente.
                    if (day.paidTotal > 0.0) {
                        val segH = (totalH * (day.paidTotal / total).toFloat()).coerceAtLeast(3.dp.toPx())
                        cursorY -= segH
                        drawRoundRect(
                            color = palette.statusPaid,
                            topLeft = Offset(left, cursorY),
                            size = Size(barW, segH),
                            cornerRadius = radius,
                            style = Stroke(width = 1.3.dp.toPx()),
                        )
                    }
                    if (day.dueTotal > 0.0) {
                        val segH = (totalH * (day.dueTotal / total).toFloat()).coerceAtLeast(3.dp.toPx())
                        cursorY -= segH
                        drawRoundRect(
                            color = palette.accent,
                            topLeft = Offset(left, cursorY),
                            size = Size(barW, segH),
                            cornerRadius = radius,
                        )
                    }
                    if (day.overdueTotal > 0.0) {
                        val segH = (totalH * (day.overdueTotal / total).toFloat()).coerceAtLeast(3.dp.toPx())
                        cursorY -= segH
                        drawRoundRect(
                            color = palette.statusWarning,
                            topLeft = Offset(left, cursorY),
                            size = Size(barW, segH),
                            cornerRadius = radius,
                        )
                    }
                }

                if (idx == 0 || idx == days.lastIndex || day.dayLabel == "10" || day.dayLabel == "20") {
                    val layout =
                        textMeasurer.measure(
                            text = day.dayLabel,
                            style = MonoCaptionStyle.copy(color = palette.textMuted),
                        )
                    val labelX = (cx - layout.size.width / 2f).coerceIn(0f, size.width - layout.size.width)
                    drawText(textLayoutResult = layout, topLeft = Offset(labelX, baseY + 5.dp.toPx()))
                }
            }

            if (todayIdx >= 0) {
                val tx = todayIdx * slotW + slotW / 2f
                drawLine(
                    color = palette.accent,
                    start = Offset(tx, 2.dp.toPx()),
                    end = Offset(tx, baseY),
                    strokeWidth = 1.5.dp.toPx(),
                )
                drawCircle(
                    color = palette.accent,
                    radius = 3.dp.toPx(),
                    center = Offset(tx, 4.dp.toPx()),
                )
            }

            inspectedIdx?.let { idx ->
                val ix = idx * slotW + slotW / 2f
                drawLine(
                    color = palette.textPrimary.copy(alpha = 0.45f),
                    start = Offset(ix, 0f),
                    end = Offset(ix, baseY),
                    strokeWidth = 1.dp.toPx(),
                )
            }
        }

        val activeDay = inspectedIdx?.let { days.getOrNull(it) }
        Row(
            modifier =
            Modifier
                .fillMaxWidth()
                .padding(top = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (activeDay != null) {
                if (activeDay.items.isEmpty()) {
                    Text(
                        text = "Día ${activeDay.dayLabel}: sin cobros",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.textSecondary,
                        maxLines = 1,
                    )
                } else {
                    val names = activeDay.items.joinToString(", ") { it.template.name }
                    val sum = activeDay.items.sumOf { it.template.amount }
                    Text(
                        text = "Día ${activeDay.dayLabel} · $names",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = MoneyMath.formatEur(sum),
                        style = MonoCaptionStyle,
                        color = palette.textPrimary,
                        maxLines = 1,
                    )
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Pendiente", style = MaterialTheme.typography.bodySmall, color = palette.accentText)
                    Text("Pagado", style = MaterialTheme.typography.bodySmall, color = palette.statusPaid)
                    Text("Atrasado", style = MaterialTheme.typography.bodySmall, color = palette.statusWarning)
                }
                if (todayIdx >= 0) {
                    Text("Hoy · ${days[todayIdx].dayLabel}", style = MonoCaptionStyle, color = palette.textMuted)
                } else {
                    Spacer(Modifier)
                }
            }
        }
    }
}
