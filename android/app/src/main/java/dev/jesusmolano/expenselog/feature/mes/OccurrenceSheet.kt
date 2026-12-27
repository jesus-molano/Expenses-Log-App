package dev.jesusmolano.expenselog.feature.mes

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import dev.jesusmolano.expenselog.core.commands.ExpenseCommands
import dev.jesusmolano.expenselog.core.commands.OccurrenceEditPatch
import dev.jesusmolano.expenselog.core.domain.AmountHistory
import dev.jesusmolano.expenselog.core.domain.BudgetMonth
import dev.jesusmolano.expenselog.core.domain.Finance
import dev.jesusmolano.expenselog.core.model.ExpenseOccurrence
import dev.jesusmolano.expenselog.core.model.ExpenseStore
import dev.jesusmolano.expenselog.core.model.OccurrenceStatus
import dev.jesusmolano.expenselog.core.model.RecurrenceFrequency
import dev.jesusmolano.expenselog.core.util.MoneyMath
import dev.jesusmolano.expenselog.ui.components.InstrumentDivider
import dev.jesusmolano.expenselog.ui.components.InstrumentSheet
import dev.jesusmolano.expenselog.ui.components.MoneyField
import dev.jesusmolano.expenselog.ui.components.SegmentedControl
import dev.jesusmolano.expenselog.ui.components.SheetTitle
import dev.jesusmolano.expenselog.ui.components.formatShortDate
import dev.jesusmolano.expenselog.ui.components.formatSmartDate
import dev.jesusmolano.expenselog.ui.theme.InstrumentHaptics
import dev.jesusmolano.expenselog.ui.theme.InstrumentMotion
import dev.jesusmolano.expenselog.ui.theme.LocalAnimationsOn
import dev.jesusmolano.expenselog.ui.theme.LocalInstrumentPalette
import dev.jesusmolano.expenselog.ui.theme.MonoBodyStyle
import dev.jesusmolano.expenselog.ui.theme.MonoCaptionStyle
import dev.jesusmolano.expenselog.ui.theme.MonoHeroStyle
import dev.jesusmolano.expenselog.ui.theme.instrumentDatePickerColors
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/**
 * Ficha única del cobro sin paneles anidados: previsto y pagado explícitos, importe/fecha real,
 * atajos rápidos inline para «Mover» (+ calendario Noctalia), historial y enlace a la serie.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun OccurrenceSheet(
    occurrence: ExpenseOccurrence,
    store: ExpenseStore,
    today: String,
    onDismiss: () -> Unit,
    onTogglePaid: () -> Unit,
    onSavePaidDetails: (amountPaid: Double, paidAt: String?) -> Unit,
    onEditOccurrence: (OccurrenceEditPatch) -> Unit,
    onMoveOccurrenceSeries: (String) -> Unit,
    onSkipOrRestore: () -> Unit,
    onDismissReminder: () -> Unit,
    onOpenSeries: (String) -> Unit,
) {
    val palette = LocalInstrumentPalette.current
    val view = LocalView.current
    val animationsOn = LocalAnimationsOn.current
    val isPaid = occurrence.status == OccurrenceStatus.PAID
    val isSkipped = occurrence.status == OccurrenceStatus.SKIPPED
    val plannedAmount = occurrence.template.amount
    val paidAmount = Finance.paidAmount(occurrence)
    val active = remember(store.finance, today) { BudgetMonth.activeBudgetMonth(store.finance, today) }
    val openMonthId = maxOf(active.monthId, today.take(7))
    val moveRange = remember(openMonthId, active.cycle, today) {
        BudgetMonth.occurrenceMoveRange(openMonthId, active.cycle, today)
    }
    val moveShortcuts = remember(today, occurrence.dueDate, moveRange) {
        buildMoveShortcuts(today, occurrence.dueDate, moveRange)
    }
    val canMove = remember(occurrence, openMonthId, active.cycle, today) {
        BudgetMonth.canMoveOccurrence(occurrence, openMonthId, active.cycle, today)
    }
    val hasActiveSeries = remember(store.templates, occurrence) {
        ExpenseCommands.hasActiveTemplate(store, occurrence)
    }
    val history = remember(store, occurrence.template.id, today) {
        AmountHistory.buildChargeHistory(store, occurrence.template.id, today).take(6)
    }

    var editingAmount by remember(occurrence.id) { mutableStateOf(false) }
    var editingPlanned by remember(occurrence.id) { mutableStateOf(false) }
    var showMovePanel by remember(occurrence.id) { mutableStateOf(false) }
    var amountText by remember(occurrence.id, paidAmount, plannedAmount) {
        mutableStateOf(MoneyMath.formatInput(if (isPaid) paidAmount else plannedAmount))
    }
    var plannedText by remember(occurrence.id, plannedAmount) {
        mutableStateOf(MoneyMath.formatInput(plannedAmount))
    }
    var amountError by remember(occurrence.id) { mutableStateOf<String?>(null) }
    var plannedError by remember(occurrence.id) { mutableStateOf<String?>(null) }
    var showMovePicker by remember { mutableStateOf(false) }
    var moveSeriesScope by remember { mutableStateOf(false) }
    var showPaidDatePicker by remember { mutableStateOf(false) }
    var showHistory by remember { mutableStateOf(false) }
    val isRecurringActive = hasActiveSeries && occurrence.template.recurrence.frequency != RecurrenceFrequency.ONCE

    val applyMove: (String) -> Unit = { targetDate ->
        InstrumentHaptics.done(view)
        if (moveSeriesScope && isRecurringActive) {
            onMoveOccurrenceSeries(targetDate)
        } else {
            onEditOccurrence(OccurrenceEditPatch(dueDate = targetDate))
        }
        showMovePanel = false
        showMovePicker = false
        onDismiss()
    }

    InstrumentSheet(
        onDismiss = onDismiss,
        expanded = false,
        header = {
            SheetTitle(
                title = occurrence.template.name,
                subtitle = "Vence ${formatShortDate(occurrence.dueDate)} · Cargo est. ${formatShortDate(occurrence.estimatedChargeDate)}",
                showDivider = true,
            )
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(bottom = 24.dp),
        ) {
            // Dos datos explícitos: previsto y pagado.
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom,
            ) {
                Column {
                    Text(
                        text = if (isPaid) "Pagado" else "Previsto",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.textMuted,
                    )
                    Text(
                        text = MoneyMath.formatEur(if (isPaid) paidAmount else plannedAmount),
                        style = MonoHeroStyle,
                        color = if (isPaid) palette.statusPaid else palette.textPrimary,
                    )
                }
                if (isPaid) {
                    Column(horizontalAlignment = Alignment.End) {
                        Text("Previsto", style = MaterialTheme.typography.bodySmall, color = palette.textMuted)
                        Text(MoneyMath.formatEur(plannedAmount), style = MonoBodyStyle, color = palette.textSecondary)
                        val paidDate = (occurrence.override?.paidAt ?: occurrence.record?.paidAt)?.take(10)
                        if (paidDate != null) {
                            Text("Fecha pago ${formatShortDate(paidDate)}", style = MonoCaptionStyle, color = palette.textMuted)
                        }
                    }
                }
            }

            // Acción principal.
            Button(
                onClick = {
                    InstrumentHaptics.done(view)
                    if (isSkipped) onSkipOrRestore() else onTogglePaid()
                    onDismiss()
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .heightIn(min = 52.dp),
                shape = RoundedCornerShape(palette.radiusBase),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isPaid) palette.surfaceVariant else palette.accent,
                    contentColor = if (isPaid) palette.textPrimary else palette.onAccent,
                ),
            ) {
                Text(
                    text = when {
                        isSkipped -> "Restaurar como pendiente"
                        isPaid -> "Marcar como pendiente"
                        else -> "Marcar como pagado"
                    },
                    style = MaterialTheme.typography.labelLarge,
                )
            }

            // Acciones secundarias tonales sin bordes.
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (canMove) {
                    Button(
                        onClick = {
                            InstrumentHaptics.select(view)
                            showMovePanel = !showMovePanel
                        },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                        shape = RoundedCornerShape(palette.radiusBase),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (showMovePanel) palette.surfaceHover else palette.surfaceVariant,
                            contentColor = if (showMovePanel) palette.accentText else palette.textPrimary,
                        ),
                    ) {
                        Icon(Icons.Filled.CalendarMonth, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Mover", maxLines = 1)
                    }
                }
                Button(
                    onClick = {
                        InstrumentHaptics.select(view)
                        onSkipOrRestore()
                        onDismiss()
                    },
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                    shape = RoundedCornerShape(palette.radiusBase),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.surfaceVariant,
                        contentColor = palette.textPrimary,
                    ),
                ) {
                    Icon(Icons.Filled.SkipNext, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(if (isSkipped) "Restaurar" else "Saltar", maxLines = 1)
                }
                if (!isPaid && !isSkipped) {
                    Button(
                        onClick = {
                            InstrumentHaptics.select(view)
                            onDismissReminder()
                            onDismiss()
                        },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                        shape = RoundedCornerShape(palette.radiusBase),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = palette.surfaceVariant,
                            contentColor = palette.textPrimary,
                        ),
                    ) {
                        Icon(Icons.Filled.NotificationsOff, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Aviso", maxLines = 1)
                    }
                }
            }

            // Atajos rápidos inline para mover fecha.
            AnimatedVisibility(
                visible = showMovePanel && canMove,
                enter = InstrumentMotion.expandEnter(animationsOn),
                exit = InstrumentMotion.collapseExit(animationsOn),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (isRecurringActive) {
                        SegmentedControl(
                            options = listOf(false to "Solo este cobro", true to "Este y siguientes"),
                            selected = moveSeriesScope,
                            onSelect = { moveSeriesScope = it },
                        )
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        moveShortcuts.forEach { sc ->
                            Button(
                                onClick = { applyMove(sc.date) },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = palette.surfaceVariant,
                                    contentColor = palette.textPrimary,
                                ),
                                shape = RoundedCornerShape(palette.radiusBase),
                                modifier = Modifier.heightIn(min = 44.dp),
                            ) {
                                Text("${sc.label} · ${formatShortDate(sc.date)}", style = MonoCaptionStyle)
                            }
                        }
                        TextButton(
                            onClick = { showMovePicker = true },
                            modifier = Modifier.heightIn(min = 44.dp),
                        ) {
                            Text("Elegir fecha…", color = palette.accentText)
                        }
                    }
                }
            }

            InstrumentDivider(modifier = Modifier.padding(top = 6.dp))

            // Importe real y fecha de pago.
            if (!isSkipped) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .clickable { editingAmount = !editingAmount }
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        if (isPaid) "Corregir importe pagado" else "Pagar otro importe",
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.textPrimary,
                    )
                    Text(MoneyMath.formatEur(if (isPaid) paidAmount else plannedAmount), style = MonoBodyStyle, color = palette.accentText)
                }
                AnimatedVisibility(
                    visible = editingAmount,
                    enter = InstrumentMotion.expandEnter(animationsOn),
                    exit = InstrumentMotion.collapseExit(animationsOn),
                ) {
                    Column(
                        modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        MoneyField(
                            value = amountText,
                            onValueChange = {
                                amountText = it
                                amountError = null
                            },
                            label = "Importe real pagado",
                            isError = amountError != null,
                            supportingText = amountError,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Button(
                                onClick = { showPaidDatePicker = true },
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                                shape = RoundedCornerShape(palette.radiusBase),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = palette.surfaceVariant,
                                    contentColor = palette.textPrimary,
                                ),
                            ) {
                                Text("Fecha de pago")
                            }
                            Button(
                                onClick = {
                                    val parsed = MoneyMath.parseMoneyInput(amountText)
                                    if (parsed != null && parsed > 0.0) {
                                        InstrumentHaptics.done(view)
                                        onSavePaidDetails(parsed, null)
                                        onDismiss()
                                    } else {
                                        amountError = "Introduce un importe mayor que 0"
                                    }
                                },
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                                shape = RoundedCornerShape(palette.radiusBase),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = palette.accent,
                                    contentColor = palette.onAccent,
                                ),
                            ) {
                                Text("Guardar pago")
                            }
                        }
                    }
                }

                if (!isPaid) {
                    InstrumentDivider(subtle = true, modifier = Modifier.padding(horizontal = 20.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 50.dp)
                            .clickable { editingPlanned = !editingPlanned }
                            .padding(horizontal = 20.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Cambiar previsto (solo este cobro)", style = MaterialTheme.typography.bodyMedium, color = palette.textPrimary)
                        Text(MoneyMath.formatEur(plannedAmount), style = MonoBodyStyle, color = palette.textSecondary)
                    }
                    AnimatedVisibility(
                        visible = editingPlanned,
                        enter = InstrumentMotion.expandEnter(animationsOn),
                        exit = InstrumentMotion.collapseExit(animationsOn),
                    ) {
                        Column(
                            modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            MoneyField(
                                value = plannedText,
                                onValueChange = {
                                    plannedText = it
                                    plannedError = null
                                },
                                label = "Nuevo importe previsto",
                                isError = plannedError != null,
                                supportingText = plannedError,
                            )
                            Button(
                                onClick = {
                                    val parsed = MoneyMath.parseMoneyInput(plannedText)
                                    if (parsed != null && parsed > 0.0) {
                                        InstrumentHaptics.done(view)
                                        onEditOccurrence(OccurrenceEditPatch(amount = parsed))
                                        onDismiss()
                                    } else {
                                        plannedError = "Introduce un importe mayor que 0"
                                    }
                                },
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                                shape = RoundedCornerShape(palette.radiusBase),
                                colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = palette.onAccent),
                            ) {
                                Text("Guardar importe previsto")
                            }
                        }
                    }
                }
                InstrumentDivider(subtle = true, modifier = Modifier.padding(horizontal = 20.dp))
            }

            // Historial de cobros desplegable.
            if (history.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 50.dp)
                        .clickable { showHistory = !showHistory }
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.History, contentDescription = null, modifier = Modifier.size(18.dp), tint = palette.textMuted)
                        Text("Últimos cobros (${history.size})", style = MaterialTheme.typography.bodyMedium, color = palette.textPrimary)
                    }
                    Text(if (showHistory) "Ocultar" else "Ver", style = MaterialTheme.typography.bodySmall, color = palette.accentText)
                }
                AnimatedVisibility(
                    visible = showHistory,
                    enter = InstrumentMotion.expandEnter(animationsOn),
                    exit = InstrumentMotion.collapseExit(animationsOn),
                ) {
                    Column {
                        history.forEach { item ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 20.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(formatSmartDate(item.occurrence.dueDate, today), style = MonoCaptionStyle, color = palette.textMuted)
                                Text(MoneyMath.formatEur(item.paid ?: item.planned), style = MonoBodyStyle, color = palette.textPrimary)
                            }
                        }
                    }
                }
                InstrumentDivider(subtle = true, modifier = Modifier.padding(horizontal = 20.dp))
            }

            // Enlace a la serie si sigue activa.
            if (hasActiveSeries) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .clickable {
                            onDismiss()
                            onOpenSeries(occurrence.template.id)
                        }
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Ver gasto / serie", style = MaterialTheme.typography.bodyMedium, color = palette.textPrimary)
                        Text("Editar nombre, precio, calendario o pausar", style = MaterialTheme.typography.bodySmall, color = palette.textMuted)
                    }
                    Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = palette.textMuted)
                }
            } else {
                Text(
                    text = "Este cobro pertenece al historial de una serie eliminada.",
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.textMuted,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                )
            }
        }
    }

    if (showMovePicker) {
        val initialMillis = runCatching {
            LocalDate.parse(occurrence.dueDate).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        }.getOrDefault(System.currentTimeMillis())
        val minMillis = LocalDate.parse(moveRange.min).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        val maxMillis = LocalDate.parse(moveRange.max).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        val pickerState = rememberDatePickerState(
            initialSelectedDateMillis = initialMillis.coerceIn(minMillis, maxMillis),
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long): Boolean = utcTimeMillis in minMillis..maxMillis
            },
        )
        DatePickerDialog(
            onDismissRequest = { showMovePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        pickerState.selectedDateMillis?.let { millis ->
                            val targetDate = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate().toString()
                            applyMove(targetDate)
                        }
                    },
                ) { Text("Mover", color = palette.accentText) }
            },
            dismissButton = {
                TextButton(onClick = { showMovePicker = false }) { Text("Cancelar", color = palette.textSecondary) }
            },
        ) {
            Column {
                if (isRecurringActive) {
                    SegmentedControl(
                        options = listOf(false to "Solo este cobro", true to "Este y siguientes"),
                        selected = moveSeriesScope,
                        onSelect = { moveSeriesScope = it },
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                    )
                }
                DatePicker(state = pickerState, colors = instrumentDatePickerColors())
            }
        }
    }

    if (showPaidDatePicker) {
        val initialMillis = runCatching {
            val base = (occurrence.override?.paidAt ?: occurrence.record?.paidAt)?.take(10) ?: today
            LocalDate.parse(base).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        }.getOrDefault(System.currentTimeMillis())
        val pickerState = rememberDatePickerState(initialSelectedDateMillis = initialMillis)
        DatePickerDialog(
            onDismissRequest = { showPaidDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        pickerState.selectedDateMillis?.let { millis ->
                            val date = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate().toString()
                            val amt = MoneyMath.parseMoneyInput(amountText) ?: if (isPaid) paidAmount else plannedAmount
                            onSavePaidDetails(amt, date)
                            showPaidDatePicker = false
                            onDismiss()
                        }
                    },
                ) { Text("Guardar fecha", color = palette.accentText) }
            },
            dismissButton = {
                TextButton(onClick = { showPaidDatePicker = false }) { Text("Cancelar", color = palette.textSecondary) }
            },
        ) {
            DatePicker(state = pickerState, colors = instrumentDatePickerColors())
        }
    }
}
