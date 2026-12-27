package dev.jesusmolano.expenselog.feature.mes

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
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
import dev.jesusmolano.expenselog.ui.components.InstrumentPanel
import dev.jesusmolano.expenselog.ui.components.InstrumentSheet
import dev.jesusmolano.expenselog.ui.components.MoneyField
import dev.jesusmolano.expenselog.ui.components.SegmentedControl
import dev.jesusmolano.expenselog.ui.components.SheetTitle
import dev.jesusmolano.expenselog.ui.components.formatShortDate
import dev.jesusmolano.expenselog.ui.theme.InstrumentHaptics
import dev.jesusmolano.expenselog.ui.theme.LocalInstrumentPalette
import dev.jesusmolano.expenselog.ui.theme.MonoBodyStyle
import dev.jesusmolano.expenselog.ui.theme.MonoCaptionStyle
import dev.jesusmolano.expenselog.ui.theme.MonoHeroStyle
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/**
 * Ficha única del cobro (`DESIGN.md`): muestra previsto y pagado por separado, permite editar
 * importe/fecha real incluso ya pagado, mover con parche parcial dentro de `occurrenceMoveRange`,
 * saltar/restaurar, consultar historial y abrir la serie si sigue activa.
 */
@OptIn(ExperimentalMaterial3Api::class)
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
    val isPaid = occurrence.status == OccurrenceStatus.PAID
    val isSkipped = occurrence.status == OccurrenceStatus.SKIPPED
    val plannedAmount = occurrence.template.amount
    val paidAmount = Finance.paidAmount(occurrence)
    val active = remember(store.finance, today) { BudgetMonth.activeBudgetMonth(store.finance, today) }
    val openMonthId = maxOf(active.monthId, today.take(7))
    val moveRange = remember(openMonthId, active.cycle, today) {
        BudgetMonth.occurrenceMoveRange(openMonthId, active.cycle, today)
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

    InstrumentSheet(
        onDismiss = onDismiss,
        expanded = false,
        header = {
            SheetTitle(
                title = occurrence.template.name,
                subtitle = "Vence ${formatShortDate(occurrence.dueDate)} · Cargo est. ${formatShortDate(occurrence.estimatedChargeDate)}",
            )
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // Dos datos explícitos: previsto y pagado.
            Row(
                modifier = Modifier.fillMaxWidth(),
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
                            Text(
                                "Fecha pago ${formatShortDate(paidDate)}",
                                style = MonoCaptionStyle,
                                color = palette.textMuted,
                            )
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
                    .heightIn(min = 52.dp),
                shape = RoundedCornerShape(palette.radiusBase),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isPaid) palette.surfaceVariant else palette.accent,
                    contentColor = if (isPaid) palette.textPrimary else palette.onAccent,
                ),
                border = if (isPaid) BorderStroke(1.dp, palette.borderControl) else null,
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

            // Importe real y fecha de pago (disponible incluso en cobros ya pagados).
            if (!isSkipped) {
                InstrumentPanel {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .clickable { editingAmount = !editingAmount }
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            if (isPaid) "Corregir importe pagado" else "Pagar otro importe",
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.textPrimary,
                        )
                        Text(
                            MoneyMath.formatEur(if (isPaid) paidAmount else plannedAmount),
                            style = MonoBodyStyle,
                            color = palette.accentText,
                        )
                    }
                    if (editingAmount) {
                        Column(
                            modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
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
                                OutlinedButton(
                                    onClick = { showPaidDatePicker = true },
                                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                                    shape = RoundedCornerShape(palette.radiusBase),
                                    border = BorderStroke(1.dp, palette.borderControl),
                                ) {
                                    Text("Fecha de pago", color = palette.textPrimary)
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
                    // M12: permite ajustar el importe previsto solo de este cobro sin marcarlo pagado.
                    if (!isPaid) {
                        HorizontalDivider(color = palette.borderHairline)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clickable { editingPlanned = !editingPlanned }
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("Cambiar previsto (solo este cobro)", style = MaterialTheme.typography.bodyMedium, color = palette.textPrimary)
                            Text(MoneyMath.formatEur(plannedAmount), style = MonoBodyStyle, color = palette.textSecondary)
                        }
                        if (editingPlanned) {
                            Column(
                                modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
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
                }
            }

            // Acciones secundarias: Mover, Saltar, Aviso.
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (canMove) {
                    OutlinedButton(
                        onClick = { showMovePicker = true },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                        shape = RoundedCornerShape(palette.radiusBase),
                        border = BorderStroke(1.dp, palette.borderControl),
                    ) {
                        Icon(Icons.Filled.CalendarMonth, contentDescription = null, modifier = Modifier.size(16.dp), tint = palette.textPrimary)
                        Spacer(Modifier.width(4.dp))
                        Text("Mover", color = palette.textPrimary, maxLines = 1)
                    }
                }
                OutlinedButton(
                    onClick = {
                        InstrumentHaptics.select(view)
                        onSkipOrRestore()
                        onDismiss()
                    },
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                    shape = RoundedCornerShape(palette.radiusBase),
                    border = BorderStroke(1.dp, palette.borderControl),
                ) {
                    Icon(Icons.Filled.SkipNext, contentDescription = null, modifier = Modifier.size(16.dp), tint = palette.textPrimary)
                    Spacer(Modifier.width(4.dp))
                    Text(if (isSkipped) "Restaurar" else "Saltar", color = palette.textPrimary, maxLines = 1)
                }
                if (!isPaid && !isSkipped) {
                    OutlinedButton(
                        onClick = {
                            InstrumentHaptics.select(view)
                            onDismissReminder()
                            onDismiss()
                        },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                        shape = RoundedCornerShape(palette.radiusBase),
                        border = BorderStroke(1.dp, palette.borderControl),
                    ) {
                        Icon(Icons.Filled.NotificationsOff, contentDescription = null, modifier = Modifier.size(16.dp), tint = palette.textPrimary)
                        Spacer(Modifier.width(4.dp))
                        Text("Aviso", color = palette.textPrimary, maxLines = 1)
                    }
                }
            }

            // Historial de cobros desplegable.
            if (history.isNotEmpty()) {
                InstrumentPanel {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clickable { showHistory = !showHistory }
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.History, contentDescription = null, modifier = Modifier.size(18.dp), tint = palette.textMuted)
                            Text("Últimos cobros (${history.size})", style = MaterialTheme.typography.bodyMedium, color = palette.textPrimary)
                        }
                        Text(if (showHistory) "Ocultar" else "Ver", style = MaterialTheme.typography.bodySmall, color = palette.accentText)
                    }
                    if (showHistory) {
                        HorizontalDivider(color = palette.borderHairline)
                        history.forEach { item ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(formatShortDate(item.occurrence.dueDate), style = MonoCaptionStyle, color = palette.textMuted)
                                Text(
                                    MoneyMath.formatEur(item.paid ?: item.planned),
                                    style = MonoBodyStyle,
                                    color = palette.textPrimary,
                                )
                            }
                        }
                    }
                }
            }

            // Enlace a la serie solo si sigue activa (evita el callejón «Gasto no encontrado»).
            if (hasActiveSeries) {
                InstrumentPanel {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .clickable {
                                onDismiss()
                                onOpenSeries(occurrence.template.id)
                            }
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column {
                            Text("Ver gasto / serie", style = MaterialTheme.typography.bodyMedium, color = palette.textPrimary)
                            Text(
                                "Editar nombre, precio, calendario o pausar",
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.textMuted,
                            )
                        }
                        Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = palette.textMuted)
                    }
                }
            } else {
                Text(
                    text = "Este cobro pertenece al historial de una serie eliminada.",
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.textMuted,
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
            initialSelectedDateMillis = initialMillis,
            selectableDates = object : androidx.compose.material3.SelectableDates {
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
                            if (moveSeriesScope && isRecurringActive) {
                                onMoveOccurrenceSeries(targetDate)
                            } else {
                                onEditOccurrence(OccurrenceEditPatch(dueDate = targetDate))
                            }
                            showMovePicker = false
                            onDismiss()
                        }
                    },
                ) {
                    Text("Mover", color = palette.accentText)
                }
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
                DatePicker(state = pickerState)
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
                ) {
                    Text("Guardar fecha", color = palette.accentText)
                }
            },
            dismissButton = {
                TextButton(onClick = { showPaidDatePicker = false }) { Text("Cancelar", color = palette.textSecondary) }
            },
        ) {
            DatePicker(state = pickerState)
        }
    }
}
