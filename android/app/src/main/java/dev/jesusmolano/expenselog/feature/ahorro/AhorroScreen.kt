package dev.jesusmolano.expenselog.feature.ahorro

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.jesusmolano.expenselog.core.domain.BalanceAccounts
import dev.jesusmolano.expenselog.core.domain.Finance
import dev.jesusmolano.expenselog.core.model.BalanceAccountRole
import dev.jesusmolano.expenselog.core.model.ExpenseStore
import dev.jesusmolano.expenselog.core.model.SavingsEntry
import dev.jesusmolano.expenselog.core.util.MoneyMath
import dev.jesusmolano.expenselog.ui.components.AnimatedMoneyText
import dev.jesusmolano.expenselog.ui.components.InstrumentPanel
import dev.jesusmolano.expenselog.ui.components.MoneyField
import dev.jesusmolano.expenselog.ui.components.SavingsMeter
import dev.jesusmolano.expenselog.ui.components.formatMonthTitle
import dev.jesusmolano.expenselog.ui.components.formatShortDate
import dev.jesusmolano.expenselog.ui.theme.LocalInstrumentPalette
import dev.jesusmolano.expenselog.ui.theme.MonoBodyStyle
import dev.jesusmolano.expenselog.ui.theme.MonoCaptionStyle
import dev.jesusmolano.expenselog.ui.theme.MonoHeroStyle

/**
 * Pestaña **Ahorro**: progreso mensual frente al objetivo, `SavingsMeter` segmentado, apuntes
 * incrementales (aportación / retirada), acumulado anual y sección opcional desplegable de saldos.
 */
@Composable
fun AhorroScreen(
    store: ExpenseStore,
    viewMonthId: String,
    today: String,
    listState: LazyListState,
    onStepMonth: (Int) -> Unit,
    onOpenAddEntry: () -> Unit,
    onEditEntry: (SavingsEntry) -> Unit,
    onRecordPrimaryBalance: (date: String, amount: Double) -> Unit,
    onRecordAccountBalance: (accountId: String, date: String, amount: Double) -> Unit,
    onAddAccount: (name: String, role: BalanceAccountRole) -> Unit,
) {
    val palette = LocalInstrumentPalette.current
    var showBalances by remember { mutableStateOf(false) }
    var editingAccountId by remember { mutableStateOf<String?>(null) }
    var showNewAccount by remember { mutableStateOf(false) }

    val monthEntries = remember(store.finance.savingsEntries, viewMonthId) {
        store.finance.savingsEntries.values
            .filter { it.deletedAt == null && it.monthId == viewMonthId }
            .sortedWith(compareByDescending<SavingsEntry> { it.date }.thenByDescending { it.updatedAt })
    }
    val monthTotal = remember(store.finance, viewMonthId) {
        Finance.getMonthlySavingsAmount(store.finance, viewMonthId)
    }
    val target = remember(store.finance, viewMonthId) {
        Finance.getMonthlySavingsTarget(store.finance, viewMonthId)
    }
    val year = viewMonthId.take(4)
    val yearTotal = remember(store.finance, year) {
        MoneyMath.roundCents(
            (1..12).sumOf { m -> Finance.getMonthlySavingsAmount(store.finance, "$year-${m.toString().padStart(2, '0')}") },
        )
    }
    val accounts = remember(store.finance) { BalanceAccounts.listAccounts(store.finance) }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 112.dp),
    ) {
        item("month-nav") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = { onStepMonth(-1) }, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Filled.ChevronLeft, contentDescription = "Mes anterior", tint = palette.textPrimary)
                }
                Text(formatMonthTitle(viewMonthId), style = MaterialTheme.typography.titleMedium, color = palette.textPrimary)
                IconButton(onClick = { onStepMonth(1) }, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Filled.ChevronRight, contentDescription = "Mes siguiente", tint = palette.textPrimary)
                }
            }
        }

        item("hero") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("Ahorrado este mes", style = MaterialTheme.typography.bodyMedium, color = palette.textSecondary)
                AnimatedMoneyText(
                    amount = monthTotal,
                    style = MonoHeroStyle,
                    color = when {
                        monthTotal < 0.0 -> palette.statusError
                        target > 0.0 && monthTotal >= target -> palette.statusPaid
                        else -> palette.textPrimary
                    },
                    signed = monthTotal < 0.0,
                )
                Text(
                    text = if (target > 0.0) {
                        val remaining = MoneyMath.roundCents(target - monthTotal)
                        if (remaining <= 0.0) {
                            "Objetivo de ${MoneyMath.formatEur(target)} cumplido"
                        } else {
                            "Objetivo ${MoneyMath.formatEur(target)} · faltan ${MoneyMath.formatEur(remaining)}"
                        }
                    } else {
                        "Sin objetivo definido (configúralo en Ajustes → Plan)"
                    },
                    style = MonoCaptionStyle,
                    color = palette.textMuted,
                )
                SavingsMeter(
                    entries = monthEntries,
                    target = target,
                    modifier = Modifier.padding(top = 4.dp),
                )
                Spacer(Modifier.height(4.dp))
                Button(
                    onClick = onOpenAddEntry,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                    shape = RoundedCornerShape(palette.radiusBase),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.accent,
                        contentColor = palette.onAccent,
                    ),
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text("  Apuntar ahorro", style = MaterialTheme.typography.labelLarge)
                }
            }
        }

        item("year-summary") {
            InstrumentPanel(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Total acumulado en $year", style = MaterialTheme.typography.bodyMedium, color = palette.textSecondary)
                    Text(
                        MoneyMath.formatEur(yearTotal, signed = yearTotal < 0.0),
                        style = MonoBodyStyle,
                        color = if (yearTotal >= 0.0) palette.statusPaid else palette.statusError,
                    )
                }
            }
        }

        item("entries-hdr") {
            Text(
                text = "Movimientos del mes (${monthEntries.size})",
                style = MaterialTheme.typography.labelLarge,
                color = palette.textMuted,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
            )
        }

        if (monthEntries.isEmpty()) {
            item("empty-entries") {
                Text(
                    text = "Aún no hay apuntes en este mes. Cada aportación o retirada se suma automáticamente.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.textMuted,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
                )
            }
        } else {
            items(monthEntries, key = { it.id }) { entry ->
                val isWithdrawal = entry.amount < 0.0
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onEditEntry(entry) },
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 58.dp)
                            .padding(horizontal = 20.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = entry.note ?: if (isWithdrawal) "Retirada" else "Aportación",
                                style = MaterialTheme.typography.bodyMedium,
                                color = palette.textPrimary,
                            )
                            Text(formatShortDate(entry.date), style = MonoCaptionStyle, color = palette.textMuted)
                        }
                        Text(
                            text = MoneyMath.formatEur(entry.amount, signed = true),
                            style = MonoBodyStyle,
                            color = if (isWithdrawal) palette.statusError else palette.statusPaid,
                        )
                    }
                    HorizontalDivider(color = palette.borderHairline, modifier = Modifier.padding(horizontal = 20.dp))
                }
            }
        }

        // Sección opcional de saldos manuales (sustituye la pestaña Cuentas retirada).
        item("balances-toggle") {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 18.dp)) {
                InstrumentPanel {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .clickable { showBalances = !showBalances }
                            .padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column {
                            Text("Saldos manuales (opcional)", style = MaterialTheme.typography.bodyMedium, color = palette.textPrimary)
                            Text("Sirve para comprobar si cubres pendientes", style = MaterialTheme.typography.bodySmall, color = palette.textMuted)
                        }
                        Icon(
                            imageVector = if (showBalances) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                            contentDescription = null,
                            tint = palette.textMuted,
                        )
                    }
                    AnimatedVisibility(visible = showBalances) {
                        Column(
                            modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            HorizontalDivider(color = palette.borderHairline)
                            val primaryLatest = BalanceAccounts.activeEntries(store.finance, BalanceAccounts.PRIMARY_ACCOUNT_ID).lastOrNull()
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .clickable { editingAccountId = BalanceAccounts.PRIMARY_ACCOUNT_ID },
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text("Cuenta principal", style = MaterialTheme.typography.bodyMedium, color = palette.textPrimary)
                                Text(
                                    primaryLatest?.let { MoneyMath.formatEur(it.amount) } ?: "Añadir",
                                    style = MonoBodyStyle,
                                    color = if (primaryLatest != null) palette.textPrimary else palette.accentText,
                                )
                            }
                            accounts.filter { it.id != BalanceAccounts.PRIMARY_ACCOUNT_ID }.forEach { acc ->
                                val latest = BalanceAccounts.activeEntries(store.finance, acc.id).lastOrNull()
                                HorizontalDivider(color = palette.borderHairline)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .clickable { editingAccountId = acc.id },
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(acc.name, style = MaterialTheme.typography.bodyMedium, color = palette.textPrimary)
                                    Text(
                                        latest?.let { MoneyMath.formatEur(it.amount) } ?: "Añadir",
                                        style = MonoBodyStyle,
                                        color = if (latest != null) palette.textPrimary else palette.accentText,
                                    )
                                }
                            }
                            OutlinedButton(
                                onClick = { showNewAccount = true },
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                                shape = RoundedCornerShape(palette.radiusBase),
                                border = BorderStroke(1.dp, palette.borderControl),
                            ) {
                                Text("Añadir cuenta", color = palette.textPrimary)
                            }
                        }
                    }
                }
            }
        }
    }

    editingAccountId?.let { accId ->
        var amountText by remember(accId) { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { editingAccountId = null },
            containerColor = palette.surfaceVariant,
            title = { Text("Actualizar saldo", color = palette.textPrimary) },
            text = {
                MoneyField(
                    value = amountText,
                    onValueChange = { amountText = it },
                    label = "Saldo actual",
                    allowSigned = true,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        MoneyMath.parseSignedMoneyInput(amountText)?.let { amt ->
                            if (accId == BalanceAccounts.PRIMARY_ACCOUNT_ID) {
                                onRecordPrimaryBalance(today, amt)
                            } else {
                                onRecordAccountBalance(accId, today, amt)
                            }
                        }
                        editingAccountId = null
                    },
                ) {
                    Text("Guardar", color = palette.accentText)
                }
            },
            dismissButton = {
                TextButton(onClick = { editingAccountId = null }) { Text("Cancelar", color = palette.textMuted) }
            },
        )
    }

    if (showNewAccount) {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showNewAccount = false },
            containerColor = palette.surfaceVariant,
            title = { Text("Nueva cuenta de ahorro", color = palette.textPrimary) },
            text = {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Nombre") },
                    singleLine = true,
                    shape = RoundedCornerShape(palette.radiusBase),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (name.trim().isNotEmpty()) {
                            onAddAccount(name.trim(), BalanceAccountRole.SAVINGS)
                        }
                        showNewAccount = false
                    },
                ) {
                    Text("Crear", color = palette.accentText)
                }
            },
            dismissButton = {
                TextButton(onClick = { showNewAccount = false }) { Text("Cancelar", color = palette.textMuted) }
            },
        )
    }
}
