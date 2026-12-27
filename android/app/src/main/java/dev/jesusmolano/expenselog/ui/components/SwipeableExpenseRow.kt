package dev.jesusmolano.expenselog.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.AnchoredDraggableState
import androidx.compose.foundation.gestures.DraggableAnchors
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.anchoredDraggable
import androidx.compose.foundation.gestures.snapTo
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import dev.jesusmolano.expenselog.core.domain.Categories
import dev.jesusmolano.expenselog.core.domain.Finance
import dev.jesusmolano.expenselog.core.domain.Pending
import dev.jesusmolano.expenselog.core.model.AppLanguage
import dev.jesusmolano.expenselog.core.model.CategoryTone
import dev.jesusmolano.expenselog.core.model.ExpenseOccurrence
import dev.jesusmolano.expenselog.core.model.OccurrenceStatus
import dev.jesusmolano.expenselog.core.util.MoneyMath
import dev.jesusmolano.expenselog.ui.theme.InstrumentHaptics
import dev.jesusmolano.expenselog.ui.theme.LocalInstrumentPalette
import dev.jesusmolano.expenselog.ui.theme.MonoBodyStyle
import dev.jesusmolano.expenselog.ui.theme.MonoCaptionStyle
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

private enum class RowDragAnchor { SETTLED, ARMED }

/**
 * Fila de cobro con deslizamiento izquierdo `AnchoredDraggable` (`settledValue`), botón explícito
 * de 48 dp, barra vertical mínima de 3 dp por categoría, icono de campana discreto y raíl temporal
 * opcional de 1 dp para la agrupación por días de `MesScreen`.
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
    showDateInSubtitle: Boolean = false,
    showBottomDivider: Boolean = true,
) {
    val palette = LocalInstrumentPalette.current
    val view = LocalView.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val thresholdPx = with(density) { 88.dp.toPx() }
    val isPaid = occurrence.status == OccurrenceStatus.PAID
    val isSkipped = occurrence.status == OccurrenceStatus.SKIPPED
    val isOverdue = Pending.isOccurrenceOverdue(occurrence, today)
    val plannedAmount = occurrence.template.amount
    val paidAmount = Finance.paidAmount(occurrence)
    val hasDifferentPaid = isPaid && abs(paidAmount - plannedAmount) >= 0.005
    val localizedCategory = Categories.label(categoryName, AppLanguage.ES)
    val effectiveRailColor = railColor ?: palette.borderHairline
    val barColor = palette.categoryToneColor(categoryTone).copy(alpha = if (isPaid) 0.45f else 1f)
    val showShiftedCharge = !isPaid && !isSkipped && occurrence.estimatedChargeDate != occurrence.dueDate

    val dragState = remember(occurrence.id, thresholdPx) {
        AnchoredDraggableState(
            initialValue = RowDragAnchor.SETTLED,
            anchors = DraggableAnchors {
                RowDragAnchor.SETTLED at 0f
                RowDragAnchor.ARMED at -thresholdPx
            },
        )
    }

    // M9: dispara solo cuando el gesto se asienta al soltar (`settledValue`), permitiendo rectificar.
    LaunchedEffect(dragState.settledValue) {
        if (dragState.settledValue == RowDragAnchor.ARMED) {
            InstrumentHaptics.done(view)
            onTogglePaid()
            dragState.snapTo(RowDragAnchor.SETTLED)
        }
    }

    LaunchedEffect(dragState.targetValue) {
        if (dragState.offset < -thresholdPx * 0.65f && dragState.targetValue == RowDragAnchor.ARMED) {
            InstrumentHaptics.threshold(view, armed = true)
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(palette.bg),
    ) {
        // Fondo revelado al deslizar hacia la izquierda (solo si no está saltado).
        if (!isSkipped) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(if (isPaid) palette.surfaceHover else palette.statusPaid.copy(alpha = 0.22f))
                    .padding(end = 24.dp),
                contentAlignment = Alignment.CenterEnd,
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = if (isPaid) Icons.Filled.Replay else Icons.Filled.Check,
                        contentDescription = null,
                        tint = if (isPaid) palette.textPrimary else palette.statusPaid,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = if (isPaid) "Pendiente" else "Pagado",
                        style = MaterialTheme.typography.labelLarge,
                        color = if (isPaid) palette.textPrimary else palette.statusPaid,
                    )
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .offset {
                    val x = if (isSkipped || dragState.offset.isNaN()) 0 else dragState.offset.roundToInt().coerceAtMost(0)
                    IntOffset(x, 0)
                }
                .background(palette.bg)
                .then(
                    if (showTimelineRail) {
                        Modifier.drawBehind {
                            val railX = 16.dp.toPx()
                            drawLine(
                                color = effectiveRailColor,
                                start = Offset(railX, 0f),
                                end = Offset(railX, size.height),
                                strokeWidth = 1.dp.toPx(),
                            )
                        }
                    } else {
                        Modifier
                    },
                )
                .then(
                    if (!isSkipped) {
                        Modifier.anchoredDraggable(dragState, Orientation.Horizontal)
                    } else {
                        Modifier
                    },
                )
                .clickable(onClick = onOpen),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 54.dp)
                    .padding(
                        start = if (showTimelineRail) 28.dp else 16.dp,
                        end = 8.dp,
                        top = 6.dp,
                        bottom = 6.dp,
                    ),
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

                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Text(
                            text = occurrence.template.name,
                            style = MaterialTheme.typography.titleSmall,
                            color = if (isPaid) palette.textSecondary else palette.textPrimary,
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
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (showDateInSubtitle) {
                            Text(
                                text = formatShortDate(occurrence.dueDate),
                                style = MonoCaptionStyle,
                                color = if (isOverdue) palette.statusWarning else palette.textMuted,
                            )
                            Text("·", style = MonoCaptionStyle, color = palette.textMuted)
                        }
                        Text(
                            text = when {
                                isOverdue -> "Atrasado"
                                isSkipped -> "Saltado"
                                isPaid -> "Pagado"
                                else -> localizedCategory
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = when {
                                isOverdue -> palette.statusWarning
                                isPaid -> palette.statusPaid
                                else -> palette.textMuted
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (showShiftedCharge) {
                            Text("·", style = MonoCaptionStyle, color = palette.textMuted)
                            Text(
                                text = "Cargo ${formatShortDate(occurrence.estimatedChargeDate)}",
                                style = MonoCaptionStyle,
                                color = palette.textMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }

                Column(
                    horizontalAlignment = Alignment.End,
                    modifier = Modifier.padding(end = 4.dp),
                ) {
                    Text(
                        text = MoneyMath.formatEur(if (isPaid) paidAmount else plannedAmount),
                        style = MonoBodyStyle,
                        color = if (isPaid) palette.textSecondary else palette.textPrimary,
                    )
                    if (hasDifferentPaid) {
                        Text(
                            text = "prev. ${MoneyMath.formatEur(plannedAmount)}",
                            style = MonoCaptionStyle,
                            color = palette.textMuted,
                        )
                    }
                }

                // Botón explícito de un toque (≥ 48 dp) para pagar/deshacer sin depender del swipe.
                if (!isSkipped) {
                    IconButton(
                        onClick = {
                            InstrumentHaptics.done(view)
                            scope.launch { dragState.snapTo(RowDragAnchor.SETTLED) }
                            onTogglePaid()
                        },
                        modifier = Modifier
                            .size(48.dp)
                            .semantics {
                                contentDescription = if (isPaid) {
                                    "Marcar ${occurrence.template.name} como pendiente"
                                } else {
                                    "Marcar ${occurrence.template.name} como pagado"
                                }
                            },
                    ) {
                        Surface(
                            modifier = Modifier.size(26.dp),
                            shape = RoundedCornerShape(palette.radiusSmall),
                            color = if (isPaid) palette.statusPaid.copy(alpha = 0.2f) else palette.surfaceVariant,
                            border = BorderStroke(
                                width = 1.dp,
                                color = if (isPaid) palette.statusPaid else palette.borderControl,
                            ),
                        ) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                                if (isPaid) {
                                    Icon(
                                        imageVector = Icons.Filled.Check,
                                        contentDescription = null,
                                        tint = palette.statusPaid,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
            if (showBottomDivider) {
                InstrumentDivider(
                    subtle = true,
                    modifier = Modifier.padding(start = if (showTimelineRail) 28.dp else 16.dp, end = 16.dp),
                )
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
