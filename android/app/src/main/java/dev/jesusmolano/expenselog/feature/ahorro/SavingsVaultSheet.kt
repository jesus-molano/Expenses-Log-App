package dev.jesusmolano.expenselog.feature.ahorro

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import dev.jesusmolano.expenselog.core.domain.BalanceAccounts
import dev.jesusmolano.expenselog.core.domain.SavingsAccountRow
import dev.jesusmolano.expenselog.core.domain.SavingsVaultSummary
import dev.jesusmolano.expenselog.core.model.BalanceAccountRole
import dev.jesusmolano.expenselog.core.util.MoneyMath
import dev.jesusmolano.expenselog.ui.components.InstrumentDivider
import dev.jesusmolano.expenselog.ui.components.InstrumentSheet
import dev.jesusmolano.expenselog.ui.components.MoneyField
import dev.jesusmolano.expenselog.ui.components.SheetTitle
import dev.jesusmolano.expenselog.ui.components.formatShortDate
import dev.jesusmolano.expenselog.ui.theme.InstrumentHaptics
import dev.jesusmolano.expenselog.ui.theme.LocalInstrumentPalette
import dev.jesusmolano.expenselog.ui.theme.MonoBodyStyle
import dev.jesusmolano.expenselog.ui.theme.MonoCaptionStyle
import dev.jesusmolano.expenselog.ui.theme.MonoMediumStyle
import dev.jesusmolano.expenselog.ui.theme.instrumentDatePickerColors
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/**
 * Hoja de cuentas y saldos: cuentas de ahorro (que alimentan «Tengo ahorrado» y la conciliación)
 * y sección separada «Otras cuentas» (incluida la cuenta principal de recibos usada en Mes).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SavingsVaultSheet(
    vault: SavingsVaultSummary,
    today: String,
    monthLabel: String,
    onDismiss: () -> Unit,
    onRecordBalance: (accountId: String, date: String, amount: Double) -> Unit,
    onDeleteBalance: (accountId: String, date: String) -> Unit,
    onAddAccount: (name: String, role: BalanceAccountRole) -> Unit,
    onUpdateAccount: (accountId: String, name: String) -> Unit,
    onDeleteAccount: (accountId: String) -> Unit,
    onApplyReconciliation: (date: String, amount: Double) -> Unit,
) {
    val palette = LocalInstrumentPalette.current
    val view = LocalView.current

    var balanceAccountId by remember { mutableStateOf<String?>(null) }
    var balanceText by remember { mutableStateOf("") }
    var balanceDate by remember { mutableStateOf(today) }
    var balanceError by remember { mutableStateOf<String?>(null) }
    var showDatePicker by remember { mutableStateOf(false) }

    var expandedHistoryId by remember { mutableStateOf<String?>(null) }
    var editingAccount by remember { mutableStateOf<SavingsAccountRow?>(null) }
    var editName by remember { mutableStateOf("") }
    var confirmDeleteAccount by remember { mutableStateOf<SavingsAccountRow?>(null) }

    var showNewAccount by remember { mutableStateOf(false) }
    var newAccountName by remember { mutableStateOf("") }

    val totalBalance = vault.totalBalance
    val subtitle =
        buildString {
            if (totalBalance != null) {
                append(MoneyMath.formatEur(totalBalance))
                vault.monthsOfFixedExpensesCovered?.let { months ->
                    append(" · cubre ${formatOneDecimal(months)} meses de fijos")
                }
            } else {
                append("Anota el saldo real de tus cuentas de ahorro")
            }
        }

    fun toggleBalanceEditor(row: SavingsAccountRow) {
        if (balanceAccountId == row.account.id) {
            balanceAccountId = null
        } else {
            balanceAccountId = row.account.id
            balanceText = row.trend?.latest?.let { MoneyMath.formatInput(it.amount) }.orEmpty()
            balanceDate = today
            balanceError = null
        }
    }

    InstrumentSheet(
        onDismiss = onDismiss,
        expanded = true,
        header = {
            SheetTitle(
                title = "Cuentas de ahorro",
                subtitle = subtitle,
                showDivider = true,
            )
        },
    ) {
        Column(
            modifier =
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(bottom = 28.dp),
        ) {
            vault.reconciliationHint?.let { hint ->
                Row(
                    modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier =
                        Modifier
                            .width(3.dp)
                            .heightIn(min = 56.dp)
                            .background(palette.accent),
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = "Diferencia en $monthLabel",
                            style = MaterialTheme.typography.titleSmall,
                            color = palette.textPrimary,
                        )
                        Text(
                            text = "Tu saldo cambió ${MoneyMath.formatEur(hint.accountDelta, signed = true)} y apuntaste ${MoneyMath.formatEur(hint.loggedNet, signed = true)}.",
                            style = MonoCaptionStyle,
                            color = palette.textSecondary,
                        )
                        Button(
                            onClick = {
                                InstrumentHaptics.done(view)
                                onApplyReconciliation(hint.windowEnd, hint.diff)
                            },
                            modifier = Modifier.heightIn(min = 48.dp),
                            shape = RoundedCornerShape(palette.radiusBase),
                            colors =
                            ButtonDefaults.buttonColors(
                                containerColor = palette.surfaceVariant,
                                contentColor = palette.textPrimary,
                            ),
                        ) {
                            Text("Crear ajuste (${MoneyMath.formatEur(hint.diff, signed = true)})")
                        }
                    }
                }
                InstrumentDivider()
            }

            if (vault.accounts.isEmpty()) {
                Text(
                    text = "Aún no tienes ninguna cuenta de ahorro registrada.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.textMuted,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
                )
            } else {
                vault.accounts.forEachIndexed { idx, row ->
                    AccountVaultRow(
                        row = row,
                        showRoleHint = false,
                        isEditingBalance = balanceAccountId == row.account.id,
                        historyOpen = expandedHistoryId == row.account.id,
                        balanceText = balanceText,
                        balanceDate = balanceDate,
                        balanceError = balanceError,
                        onBalanceTextChange = {
                            balanceText = it
                            balanceError = null
                        },
                        onPickDate = { showDatePicker = true },
                        onToggleBalanceEditor = { toggleBalanceEditor(row) },
                        onSaveBalance = {
                            val parsed = MoneyMath.parseSignedMoneyInput(balanceText)
                            if (parsed == null) {
                                balanceError = "Introduce un importe válido"
                            } else {
                                InstrumentHaptics.done(view)
                                onRecordBalance(row.account.id, balanceDate, parsed)
                                balanceAccountId = null
                                balanceError = null
                            }
                        },
                        onToggleHistory = {
                            expandedHistoryId = if (expandedHistoryId == row.account.id) null else row.account.id
                        },
                        onDeleteBalance = { date -> onDeleteBalance(row.account.id, date) },
                        onEditAccount = {
                            editingAccount = row
                            editName = row.account.name
                        },
                    )
                    if (idx < vault.accounts.lastIndex) {
                        InstrumentDivider(subtle = true, modifier = Modifier.padding(horizontal = 20.dp))
                    }
                }
            }

            Button(
                onClick = {
                    newAccountName = ""
                    showNewAccount = true
                },
                modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp)
                    .heightIn(min = 48.dp),
                shape = RoundedCornerShape(palette.radiusBase),
                colors =
                ButtonDefaults.buttonColors(
                    containerColor = palette.surfaceVariant,
                    contentColor = palette.textPrimary,
                ),
            ) {
                Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Añadir cuenta de ahorro")
            }

            if (vault.otherAccounts.isNotEmpty()) {
                InstrumentDivider(modifier = Modifier.padding(top = 8.dp))
                Column(
                    modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = "Otras cuentas",
                        style = MaterialTheme.typography.titleSmall,
                        color = palette.textPrimary,
                    )
                    Text(
                        text = "No se suman al total de ahorro; sirven para cobertura de recibos en Mes.",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.textMuted,
                    )
                }
                vault.otherAccounts.forEachIndexed { idx, row ->
                    AccountVaultRow(
                        row = row,
                        showRoleHint = true,
                        isEditingBalance = balanceAccountId == row.account.id,
                        historyOpen = expandedHistoryId == row.account.id,
                        balanceText = balanceText,
                        balanceDate = balanceDate,
                        balanceError = balanceError,
                        onBalanceTextChange = {
                            balanceText = it
                            balanceError = null
                        },
                        onPickDate = { showDatePicker = true },
                        onToggleBalanceEditor = { toggleBalanceEditor(row) },
                        onSaveBalance = {
                            val parsed = MoneyMath.parseSignedMoneyInput(balanceText)
                            if (parsed == null) {
                                balanceError = "Introduce un importe válido"
                            } else {
                                InstrumentHaptics.done(view)
                                onRecordBalance(row.account.id, balanceDate, parsed)
                                balanceAccountId = null
                                balanceError = null
                            }
                        },
                        onToggleHistory = {
                            expandedHistoryId = if (expandedHistoryId == row.account.id) null else row.account.id
                        },
                        onDeleteBalance = { date -> onDeleteBalance(row.account.id, date) },
                        onEditAccount = {
                            editingAccount = row
                            editName = row.account.name
                        },
                    )
                    if (idx < vault.otherAccounts.lastIndex) {
                        InstrumentDivider(subtle = true, modifier = Modifier.padding(horizontal = 20.dp))
                    }
                }
            }
        }
    }

    if (showDatePicker) {
        val initialMillis =
            runCatching {
                LocalDate
                    .parse(balanceDate)
                    .atStartOfDay(ZoneOffset.UTC)
                    .toInstant()
                    .toEpochMilli()
            }.getOrDefault(System.currentTimeMillis())
        val pickerState = rememberDatePickerState(initialSelectedDateMillis = initialMillis)
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        pickerState.selectedDateMillis?.let { millis ->
                            balanceDate =
                                Instant
                                    .ofEpochMilli(millis)
                                    .atZone(ZoneOffset.UTC)
                                    .toLocalDate()
                                    .toString()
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

    editingAccount?.let { row ->
        AlertDialog(
            onDismissRequest = { editingAccount = null },
            containerColor = palette.surfaceVariant,
            title = { Text("Editar cuenta", color = palette.textPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        value = editName,
                        onValueChange = { if (it.length <= BalanceAccounts.ACCOUNT_NAME_MAX_LENGTH) editName = it },
                        label = { Text("Nombre (vacío = por defecto)") },
                        singleLine = true,
                        shape = RoundedCornerShape(palette.radiusBase),
                    )
                    InstrumentDivider(subtle = true)
                    TextButton(
                        onClick = {
                            editingAccount = null
                            confirmDeleteAccount = row
                        },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    ) {
                        Text("Eliminar cuenta", color = palette.statusError)
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onUpdateAccount(row.account.id, editName.trim())
                        editingAccount = null
                    },
                ) { Text("Guardar", color = palette.accentText) }
            },
            dismissButton = {
                TextButton(onClick = { editingAccount = null }) { Text("Cancelar", color = palette.textMuted) }
            },
        )
    }

    confirmDeleteAccount?.let { row ->
        AlertDialog(
            onDismissRequest = { confirmDeleteAccount = null },
            containerColor = palette.surfaceVariant,
            title = { Text("¿Eliminar ${row.displayName}?", color = palette.textPrimary) },
            text = {
                Text(
                    "Se borrarán también sus saldos anotados y no volverá a aparecer al sincronizar.",
                    color = palette.textSecondary,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteAccount(row.account.id)
                        confirmDeleteAccount = null
                    },
                ) { Text("Eliminar", color = palette.statusError) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDeleteAccount = null }) { Text("Cancelar", color = palette.textPrimary) }
            },
        )
    }

    if (showNewAccount) {
        AlertDialog(
            onDismissRequest = { showNewAccount = false },
            containerColor = palette.surfaceVariant,
            title = { Text("Nueva cuenta de ahorro", color = palette.textPrimary) },
            text = {
                OutlinedTextField(
                    value = newAccountName,
                    onValueChange = { if (it.length <= BalanceAccounts.ACCOUNT_NAME_MAX_LENGTH) newAccountName = it },
                    label = { Text("Nombre (opcional)") },
                    placeholder = { Text("Ej.: Cuenta remunerada") },
                    singleLine = true,
                    shape = RoundedCornerShape(palette.radiusBase),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        InstrumentHaptics.done(view)
                        onAddAccount(newAccountName.trim(), BalanceAccountRole.SAVINGS)
                        showNewAccount = false
                    },
                ) { Text("Crear", color = palette.accentText) }
            },
            dismissButton = {
                TextButton(onClick = { showNewAccount = false }) { Text("Cancelar", color = palette.textMuted) }
            },
        )
    }
}

@Composable
private fun AccountVaultRow(
    row: SavingsAccountRow,
    showRoleHint: Boolean,
    isEditingBalance: Boolean,
    historyOpen: Boolean,
    balanceText: String,
    balanceDate: String,
    balanceError: String?,
    onBalanceTextChange: (String) -> Unit,
    onPickDate: () -> Unit,
    onToggleBalanceEditor: () -> Unit,
    onSaveBalance: () -> Unit,
    onToggleHistory: () -> Unit,
    onDeleteBalance: (String) -> Unit,
    onEditAccount: () -> Unit,
) {
    val palette = LocalInstrumentPalette.current
    val trend = row.trend
    val latest = trend?.latest
    val prev = trend?.previous

    Column(
        modifier =
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (showRoleHint) "${row.displayName} · ${BalanceAccounts.roleLabel(row.account.role)}" else row.displayName,
                    style = MaterialTheme.typography.titleSmall,
                    color = palette.textPrimary,
                )
                if (trend != null && latest != null) {
                    Text(
                        text = MoneyMath.formatEur(latest.amount),
                        style = MonoMediumStyle,
                        color = palette.textPrimary,
                    )
                    val meta =
                        if (prev != null) {
                            "${formatShortDate(latest.date)} · ${MoneyMath.formatEur(trend.delta, signed = true)} vs ${formatShortDate(prev.date)}"
                        } else {
                            "Último saldo: ${formatShortDate(latest.date)}"
                        }
                    Text(
                        text = meta,
                        style = MonoCaptionStyle,
                        color =
                        when {
                            prev == null -> palette.textMuted
                            trend.delta >= 0.0 -> palette.statusPaid
                            else -> palette.statusError
                        },
                    )
                } else {
                    Text(
                        text = "Sin saldo anotado",
                        style = MonoCaptionStyle,
                        color = palette.textMuted,
                    )
                }
            }
            IconButton(
                onClick = onEditAccount,
                modifier = Modifier.size(48.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.Edit,
                    contentDescription = "Editar ${row.displayName}",
                    tint = palette.textSecondary,
                    modifier = Modifier.size(18.dp),
                )
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = onToggleBalanceEditor,
                modifier = Modifier.heightIn(min = 48.dp),
                shape = RoundedCornerShape(palette.radiusBase),
                colors =
                ButtonDefaults.buttonColors(
                    containerColor = palette.surfaceVariant,
                    contentColor = palette.textPrimary,
                ),
            ) {
                Text(if (isEditingBalance) "Cancelar" else "Actualizar saldo")
            }
            if (row.entries.isNotEmpty()) {
                TextButton(
                    onClick = onToggleHistory,
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text("Historial (${row.entries.size})", color = palette.textSecondary)
                    Icon(
                        imageVector = if (historyOpen) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                        contentDescription = null,
                        tint = palette.textSecondary,
                    )
                }
            }
        }

        AnimatedVisibility(visible = isEditingBalance) {
            Column(
                modifier = Modifier.padding(top = 6.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                MoneyField(
                    value = balanceText,
                    onValueChange = onBalanceTextChange,
                    label = "Saldo actual",
                    allowSigned = true,
                    isError = balanceError != null,
                    supportingText = balanceError,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = onPickDate,
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                        shape = RoundedCornerShape(palette.radiusBase),
                        colors =
                        ButtonDefaults.buttonColors(
                            containerColor = palette.surfaceVariant,
                            contentColor = palette.textPrimary,
                        ),
                    ) {
                        Text(formatShortDate(balanceDate))
                    }
                    Button(
                        onClick = onSaveBalance,
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                        shape = RoundedCornerShape(palette.radiusBase),
                        colors =
                        ButtonDefaults.buttonColors(
                            containerColor = palette.accent,
                            contentColor = palette.onAccent,
                        ),
                    ) {
                        Text("Guardar")
                    }
                }
            }
        }

        AnimatedVisibility(visible = historyOpen) {
            Column(modifier = Modifier.padding(top = 4.dp)) {
                row.entries.takeLast(5).reversed().forEachIndexed { hIdx, entry ->
                    if (hIdx > 0) InstrumentDivider(subtle = true)
                    Row(
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = formatShortDate(entry.date),
                            style = MonoCaptionStyle,
                            color = palette.textMuted,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = MoneyMath.formatEur(entry.amount),
                            style = MonoBodyStyle,
                            color = palette.textPrimary,
                        )
                        IconButton(
                            onClick = { onDeleteBalance(entry.date) },
                            modifier = Modifier.size(48.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.DeleteOutline,
                                contentDescription = "Eliminar saldo del ${formatShortDate(entry.date)}",
                                tint = palette.textMuted,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun formatOneDecimal(value: Double): String = String.format(java.util.Locale.forLanguageTag("es-ES"), "%.1f", value)
