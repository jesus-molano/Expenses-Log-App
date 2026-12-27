package dev.jesusmolano.expenselog.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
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
import dev.jesusmolano.expenselog.ui.theme.LocalInstrumentPalette
import dev.jesusmolano.expenselog.ui.theme.MonoBodyStyle
import dev.jesusmolano.expenselog.ui.theme.MonoCaptionStyle
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

private enum class RowDragAnchor { SETTLED, ARMED }

/**
 * Tarjeta mate de cobro con deslizamiento izquierdo `AnchoredDraggable` (`settledValue`), botón
 * explícito de 48 dp, barra vertical mínima de 3 dp por categoría, icono de campana discreto y
 * raíl temporal fijo (desacoplado del swipe) para la agrupación por días de `MesScreen`.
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
    val showShiftedCharge =
        !isPaid && !isSkipped && occurrence.estimatedChargeDate != occurrence.dueDate && showShiftedChargeInRow
    val cardShape = RoundedCornerShape(palette.radiusBase)
    val cardBg =
        if (isPaid) {
            if (palette.isLight) palette.surface.copy(alpha = 0.65f).compositeOver(palette.bg) else palette.surface
        } else {
            if (palette.isLight) palette.surface else palette.surfaceVariant
        }
    val cardBorder =
        when {
            isPaid -> palette.borderHairline.copy(alpha = 0.30f)
            isOverdue -> palette.statusWarning.copy(alpha = 0.55f)
            else -> palette.borderHairline.copy(alpha = 0.55f)
        }
    val subtitleText =
        when {
            isOverdue && showDateInSubtitle -> localizedCategory
            isOverdue -> "Atrasado · $localizedCategory"
            isSkipped -> "Saltado · $localizedCategory"
            else -> localizedCategory
        }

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
                .clip(cardShape),
        ) {
            // Fondo revelado al deslizar hacia la izquierda (solo cuando se está deslizando).
            val isSwiping by remember(dragState) {
                derivedStateOf { !dragState.offset.isNaN() && dragState.offset < -1f }
            }
            if (!isSkipped && isSwiping) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(if (isPaid) palette.surfaceHover else palette.statusPaid.copy(alpha = 0.22f))
                        .padding(end = 20.dp),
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
                    .clip(cardShape)
                    .background(cardBg)
                    .border(0.5.dp, cardBorder, cardShape)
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
                            color = if (isOverdue) palette.statusWarning else palette.textMuted,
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
                                modifier = Modifier.size(24.dp),
                                shape = RoundedCornerShape(palette.radiusSmall),
                                color = if (isPaid) palette.statusPaid.copy(alpha = 0.2f) else palette.bg.copy(alpha = 0.35f),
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
                                            modifier = Modifier.size(15.dp),
                                        )
                                    }
                                }
                            }
                        }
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
