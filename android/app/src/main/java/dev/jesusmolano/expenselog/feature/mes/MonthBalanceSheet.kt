package dev.jesusmolano.expenselog.feature.mes

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Savings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import dev.jesusmolano.expenselog.core.domain.BudgetCycles
import dev.jesusmolano.expenselog.core.domain.BudgetMonth
import dev.jesusmolano.expenselog.core.domain.SavingsInsights
import dev.jesusmolano.expenselog.core.model.AppLanguage
import dev.jesusmolano.expenselog.core.model.ExpenseStore
import dev.jesusmolano.expenselog.core.model.IncomeEvent
import dev.jesusmolano.expenselog.core.model.MonthlyMoneyPlan
import dev.jesusmolano.expenselog.core.util.MoneyMath
import dev.jesusmolano.expenselog.ui.components.InstrumentDivider
import dev.jesusmolano.expenselog.ui.components.InstrumentSheet
import dev.jesusmolano.expenselog.ui.components.MoneyField
import dev.jesusmolano.expenselog.ui.components.SheetTitle
import dev.jesusmolano.expenselog.ui.components.formatMonthTitle
import dev.jesusmolano.expenselog.ui.components.formatShortDate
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
 * Ecuación completa de «Te sobra / Libre según el plan» sin paneles anidados:
 * - Botón directo «Meter sobrante en ahorros» (cierra el ciclo sobra → ahorro en 1 toque).
 * - Previsión `PaydayOutlook` («Hasta la próxima nómina»).
 * - CRUD completo de ingresos extra del mes.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MonthBalanceSheet(
    store: ExpenseStore,
    plan: MonthlyMoneyPlan,
    today: String,
    onDismiss: () -> Unit,
    onTransferSurplusToSavings: (Double) -> Unit,
    onAddIncome: (name: String, amount: Double, receivedAt: String, note: String?) -> Unit,
    onUpdateIncome: (eventId: String, name: String, amount: Double, receivedAt: String, note: String?) -> Unit,
    onDeleteIncome: (eventId: String) -> Unit,
) {
    val palette = LocalInstrumentPalette.current
    val view = LocalView.current
    val animationsOn = LocalAnimationsOn.current
    val isDeficit = plan.rawFreeAccordingToPlan < 0.0
    val cycle = remember(store.finance) { BudgetCycles.resolve(store.finance) }
    val activeMonthId =
        remember(store.finance, today, cycle) {
            BudgetMonth.resolveActiveMonth(today, store.finance.monthClosures, cycle)
        }
    val savingsInsight =
        remember(store, plan.month, today, cycle, activeMonthId) {
            SavingsInsights.buildMonthInsight(store, plan.month, today, cycle, activeMonthId, AppLanguage.ES)
        }
    val range = remember(plan.month, cycle) { BudgetCycles.periodRange(plan.month, cycle) }
    val defaultDate = remember(plan.month, today, cycle) { BudgetMonth.defaultDateInMonth(plan.month, today, cycle) }
    val monthIncomes = remember(store.finance.incomeEvents, range) {
        store.finance.incomeEvents
            .filter { it.receivedAt in range.start..range.end }
            .sortedByDescending { it.receivedAt }
    }
    val paydayOutlook = remember(store, today) {
        BudgetMonth.buildPaydayOutlook(store, today, AppLanguage.ES, allOpenCarryOver = true)
    }

    var editingIncome by remember { mutableStateOf<IncomeEvent?>(null) }
    var showIncomeForm by remember { mutableStateOf(false) }
    var incName by remember { mutableStateOf("") }
    var incAmount by remember { mutableStateOf("") }
    var incDate by remember { mutableStateOf(defaultDate) }
    var incNote by remember { mutableStateOf("") }
    var incError by remember { mutableStateOf<String?>(null) }
    var showDatePicker by remember { mutableStateOf(false) }

    val openNewIncome = {
        editingIncome = null
        incName = ""
        incAmount = ""
        incDate = defaultDate
        incNote = ""
        incError = null
        showIncomeForm = true
    }

    val openEditIncome: (IncomeEvent) -> Unit = { event ->
        editingIncome = event
        incName = event.name
        incAmount = MoneyMath.formatInput(event.amount)
        incDate = event.receivedAt
        incNote = event.note.orEmpty()
        incError = null
        showIncomeForm = true
    }

    InstrumentSheet(
        onDismiss = onDismiss,
        expanded = true,
        header = {
            SheetTitle(
                title = if (isDeficit) "Déficit del mes" else "Te sobra este mes",
                subtitle = formatMonthTitle(plan.month),
                showDivider = true,
            )
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(bottom = 28.dp),
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    if (isDeficit) "Falta para cubrir gastos y objetivo" else "Disponible tras gastos y ahorro",
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.textMuted,
                )
                Text(
                    text = MoneyMath.formatEur(plan.rawFreeAccordingToPlan, signed = isDeficit),
                    style = MonoHeroStyle,
                    color = if (isDeficit) palette.statusError else palette.statusPaid,
                )
                if (savingsInsight.isActiveMonth && savingsInsight.availableToSetAside > 0.0) {
                    if (savingsInsight.remainingToTarget > 0.0) {
                        Text(
                            text = "Incluye ${MoneyMath.formatEur(savingsInsight.remainingToTarget)} pendientes de tu objetivo mensual.",
                            style = MonoCaptionStyle,
                            color = palette.textSecondary,
                        )
                    }
                    Button(
                        onClick = {
                            InstrumentHaptics.done(view)
                            onDismiss()
                            onTransferSurplusToSavings(savingsInsight.availableToSetAside)
                        },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        shape = RoundedCornerShape(palette.radiusBase),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = palette.accent,
                            contentColor = palette.onAccent,
                        ),
                    ) {
                        Icon(Icons.Filled.Savings, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "Apartar ${MoneyMath.formatEur(savingsInsight.availableToSetAside)} en ahorros",
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                }
                if (savingsInsight.isActiveMonth && savingsInsight.provisionMonthly > 0.0) {
                    Text(
                        text = "Apartable descontando provisión anual de ${MoneyMath.formatEur(savingsInsight.provisionMonthly)}.",
                        style = MonoCaptionStyle,
                        color = palette.textMuted,
                    )
                }
            }

            InstrumentDivider()

            // Ecuación contable plana: único divisor sutil encima del resultado.
            BalanceRow("Ingresos previstos", plan.incomeTotal, palette.textPrimary)
            BalanceRow("Nómina", plan.salaryIncomeTotal, palette.textSecondary, indent = true)
            if (plan.extraIncomeTotal > 0.0) {
                BalanceRow("Ingresos extra", plan.extraIncomeTotal, palette.statusPaid, indent = true)
            }
            BalanceRow("Gastos pagados", -plan.paidExpensesTotal, palette.textSecondary)
            BalanceRow("Gastos pendientes", -plan.pendingExpensesTotal, palette.accentText)
            BalanceRow("Ahorro reservado", -plan.savingsReserved, palette.statusInfo)
            InstrumentDivider(subtle = true, modifier = Modifier.padding(horizontal = 20.dp))
            BalanceRow(
                "Resultado",
                plan.rawFreeAccordingToPlan,
                if (isDeficit) palette.statusError else palette.statusPaid,
            )

            if (plan.billsShortfall > 0.0) {
                Text(
                    text = "Los recibos superan los ingresos en ${MoneyMath.formatEur(plan.billsShortfall)}.",
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.statusError,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                )
            } else if (plan.savingsGoalShortfall > 0.0) {
                Text(
                    text = "Faltan ${MoneyMath.formatEur(plan.savingsGoalShortfall)} para cubrir el objetivo de ahorro este mes.",
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.statusWarning,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                )
            }

            // Previsión hasta la próxima nómina (PaydayOutlook).
            if (paydayOutlook != null) {
                InstrumentDivider(modifier = Modifier.padding(top = 8.dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Hasta la próxima nómina", style = MaterialTheme.typography.titleSmall, color = palette.textPrimary)
                            Text(
                                "${formatShortDate(paydayOutlook.payday)} · ${if (paydayOutlook.daysUntil == 1) "en 1 día" else "en ${paydayOutlook.daysUntil} días"}",
                                style = MonoCaptionStyle,
                                color = palette.textMuted,
                            )
                        }
                        Text(MoneyMath.formatEur(paydayOutlook.total), style = MonoBodyStyle, color = palette.accentText)
                    }
                    paydayOutlook.items.take(3).forEach { occ ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                "${occ.template.name} · ${formatShortDate(occ.estimatedChargeDate)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.textSecondary,
                            )
                            Text(MoneyMath.formatEur(occ.template.amount), style = MonoCaptionStyle, color = palette.textSecondary)
                        }
                    }
                }
            }

            // Ingresos extra del mes (CRUD completo).
            InstrumentDivider(modifier = Modifier.padding(top = 8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 8.dp, top = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Ingresos extra del mes (${monthIncomes.size})", style = MaterialTheme.typography.titleSmall, color = palette.textPrimary)
                TextButton(onClick = openNewIncome, modifier = Modifier.heightIn(min = 48.dp)) {
                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp), tint = palette.accentText)
                    Spacer(Modifier.width(4.dp))
                    Text("Añadir", color = palette.accentText)
                }
            }

            AnimatedVisibility(
                visible = showIncomeForm,
                enter = InstrumentMotion.expandEnter(animationsOn),
                exit = InstrumentMotion.collapseExit(animationsOn),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedTextField(
                        value = incName,
                        onValueChange = {
                            incName = it
                            incError = null
                        },
                        label = { Text("Concepto") },
                        placeholder = { Text("Ej.: Venta Wallapop, extra") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(palette.radiusBase),
                    )
                    MoneyField(
                        value = incAmount,
                        onValueChange = {
                            incAmount = it
                            incError = null
                        },
                        label = "Importe",
                        isError = incError != null,
                        supportingText = incError,
                    )
                    Button(
                        onClick = { showDatePicker = true },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        shape = RoundedCornerShape(palette.radiusBase),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = palette.surfaceVariant,
                            contentColor = palette.textPrimary,
                        ),
                    ) {
                        Text("Fecha: ${formatShortDate(incDate)}")
                    }
                    OutlinedTextField(
                        value = incNote,
                        onValueChange = { incNote = it },
                        label = { Text("Nota opcional") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(palette.radiusBase),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(
                            onClick = { showIncomeForm = false },
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                        ) {
                            Text("Cancelar", color = palette.textSecondary)
                        }
                        Button(
                            onClick = {
                                val amt = MoneyMath.parseMoneyInput(incAmount)
                                val cleanName = incName.trim()
                                if (cleanName.isEmpty() || amt == null || amt <= 0.0) {
                                    incError = "Introduce concepto e importe > 0"
                                } else {
                                    InstrumentHaptics.done(view)
                                    val cleanNote = incNote.trim().takeIf { it.isNotEmpty() }
                                    val existing = editingIncome
                                    if (existing == null) {
                                        onAddIncome(cleanName, amt, incDate, cleanNote)
                                    } else {
                                        onUpdateIncome(existing.id, cleanName, amt, incDate, cleanNote)
                                    }
                                    showIncomeForm = false
                                }
                            },
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                            shape = RoundedCornerShape(palette.radiusBase),
                            colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = palette.onAccent),
                        ) {
                            Text(if (editingIncome == null) "Guardar" else "Actualizar")
                        }
                    }
                }
            }

            if (monthIncomes.isEmpty() && !showIncomeForm) {
                Text(
                    "Sin ingresos extra en este periodo.",
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.textMuted,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
                )
            } else {
                monthIncomes.forEachIndexed { idx, ev ->
                    if (idx > 0) InstrumentDivider(subtle = true, modifier = Modifier.padding(horizontal = 20.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { openEditIncome(ev) }
                            .padding(start = 20.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(ev.name, style = MaterialTheme.typography.bodyMedium, color = palette.textPrimary)
                            Text(
                                listOfNotNull(formatShortDate(ev.receivedAt), ev.note).joinToString(" · "),
                                style = MonoCaptionStyle,
                                color = palette.textMuted,
                            )
                        }
                        Text(MoneyMath.formatEur(ev.amount, signed = true), style = MonoBodyStyle, color = palette.statusPaid)
                        IconButton(onClick = { onDeleteIncome(ev.id) }, modifier = Modifier.size(48.dp)) {
                            Icon(Icons.Filled.DeleteOutline, contentDescription = "Eliminar ingreso", tint = palette.textMuted, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }
    }

    if (showDatePicker) {
        val initialMillis = runCatching {
            LocalDate.parse(incDate).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        }.getOrDefault(System.currentTimeMillis())
        val pickerState = rememberDatePickerState(initialSelectedDateMillis = initialMillis)
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        pickerState.selectedDateMillis?.let { millis ->
                            incDate = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate().toString()
                        }
                        showDatePicker = false
                    },
                ) { Text("Elegir", color = palette.accentText) }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) { Text("Cancelar", color = palette.textSecondary) }
            },
        ) {
            DatePicker(state = pickerState, colors = instrumentDatePickerColors())
        }
    }
}

@Composable
private fun BalanceRow(
    label: String,
    amount: Double,
    valueColor: Color,
    indent: Boolean = false,
) {
    val palette = LocalInstrumentPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = if (indent) 32.dp else 20.dp, end = 20.dp, top = 11.dp, bottom = 11.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium,
            color = if (indent) palette.textSecondary else palette.textPrimary,
        )
        Text(
            MoneyMath.formatEur(amount, signed = amount < 0.0),
            style = MonoBodyStyle,
            color = valueColor,
        )
    }
}
