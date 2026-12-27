package dev.jesusmolano.expenselog.feature.ahorro

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import dev.jesusmolano.expenselog.core.domain.BalanceAccounts
import dev.jesusmolano.expenselog.core.domain.BudgetCycle
import dev.jesusmolano.expenselog.core.domain.BudgetCycles
import dev.jesusmolano.expenselog.core.domain.BudgetMonth
import dev.jesusmolano.expenselog.core.domain.Finance
import dev.jesusmolano.expenselog.core.model.AppLanguage
import dev.jesusmolano.expenselog.core.model.BalanceAccountRole
import dev.jesusmolano.expenselog.core.model.ExpenseStore
import dev.jesusmolano.expenselog.core.model.SavingsEntry
import dev.jesusmolano.expenselog.core.util.MoneyMath
import dev.jesusmolano.expenselog.ui.components.AnimatedMoneyText
import dev.jesusmolano.expenselog.ui.components.InstrumentDivider
import dev.jesusmolano.expenselog.ui.components.MoneyField
import dev.jesusmolano.expenselog.ui.components.MonthNavigatorHeader
import dev.jesusmolano.expenselog.ui.components.SavingsMeter
import dev.jesusmolano.expenselog.ui.components.formatMonthTitle
import dev.jesusmolano.expenselog.ui.components.formatShortDate
import dev.jesusmolano.expenselog.ui.theme.InstrumentMotion
import dev.jesusmolano.expenselog.ui.theme.LocalAnimationsOn
import dev.jesusmolano.expenselog.ui.theme.LocalInstrumentPalette
import dev.jesusmolano.expenselog.ui.theme.MonoBodyStyle
import dev.jesusmolano.expenselog.ui.theme.MonoCaptionStyle
import dev.jesusmolano.expenselog.ui.theme.MonoHeroStyle
import kotlin.math.roundToInt

/**
 * Pestaña **Ahorro** sin cajas anidadas: progreso real (%) frente al objetivo mensual,
 * puente de 1 toque desde el sobrante del mes, acumulado anual vs objetivo anual acumulado,
 * movimientos del mes y sección opcional de saldos manuales.
 */
@Composable
fun AhorroScreen(
    store: ExpenseStore,
    viewMonthId: String,
    today: String,
    listState: LazyListState,
    onStepMonth: (Int) -> Unit,
    onResetToActiveMonth: () -> Unit,
    onOpenAddEntry: () -> Unit,
    onOpenAddEntryPrefilled: (amount: Double, note: String) -> Unit,
    onEditEntry: (SavingsEntry) -> Unit,
    onRecordPrimaryBalance: (date: String, amount: Double) -> Unit,
    onRecordAccountBalance: (accountId: String, date: String, amount: Double) -> Unit,
    onAddAccount: (name: String, role: BalanceAccountRole) -> Unit,
) {
    val palette = LocalInstrumentPalette.current
    val animationsOn = LocalAnimationsOn.current
    var showBalances by remember { mutableStateOf(false) }
    var editingAccountId by remember { mutableStateOf<String?>(null) }
    var showNewAccount by remember { mutableStateOf(false) }

    val cycle = remember(store.finance) { BudgetCycles.resolve(store.finance) }
    val activeMonthId = remember(store.finance, today, cycle) {
        BudgetMonth.resolveActiveMonth(today, store.finance.monthClosures, cycle)
    }
    val range = remember(viewMonthId, cycle) { BudgetCycles.periodRange(viewMonthId, cycle) }
    val monthPlan = remember(store, viewMonthId, today, cycle, activeMonthId) {
        BudgetMonth.buildMonthPlan(store, viewMonthId, today, cycle, activeMonthId, AppLanguage.ES)
    }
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
    val yearTarget = remember(store.finance, year) {
        MoneyMath.roundCents(
            (1..12).sumOf { m -> Finance.getMonthlySavingsTarget(store.finance, "$year-${m.toString().padStart(2, '0')}") },
        )
    }
    val accounts = remember(store.finance) { BalanceAccounts.listAccounts(store.finance) }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 104.dp),
    ) {
        item("month-nav") {
            MonthNavigatorHeader(
                monthId = viewMonthId,
                rangeLabel = if (cycle is BudgetCycle.Payday) {
                    "${formatShortDate(range.start)} – ${formatShortDate(range.end)}"
                } else {
                    null
                },
                onStepMonth = onStepMonth,
                statusAction = {
                    if (viewMonthId != activeMonthId) {
                        TextButton(
                            onClick = onResetToActiveMonth,
                            modifier = Modifier.align(Alignment.CenterHorizontally).heightIn(min = 34.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                        ) {
                            Text(
                                "Volver a ${formatMonthTitle(activeMonthId).substringBefore(" ").lowercase()}",
                                style = MaterialTheme.typography.labelMedium,
                                color = palette.accentText,
                            )
                        }
                    }
                },
            )
        }

        item("hero") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 6.dp),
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
                        val pct = ((monthTotal / target) * 100.0).coerceAtLeast(0.0).roundToInt()
                        val remaining = MoneyMath.roundCents(target - monthTotal)
                        if (remaining <= 0.0) {
                            "$pct % del objetivo (${MoneyMath.formatEur(target)}) cumplido"
                        } else {
                            "$pct % de ${MoneyMath.formatEur(target)} · faltan ${MoneyMath.formatEur(remaining)}"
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
                    modifier = Modifier.padding(top = 2.dp),
                )
                Spacer(Modifier.height(2.dp))
                Button(
                    onClick = onOpenAddEntry,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp),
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

        // Puente directo desde el sobrante del mes actual hacia ahorros.
        if (monthPlan.rawFreeAccordingToPlan > 0.0) {
            item("surplus-bridge") {
                InstrumentDivider(subtle = true, modifier = Modifier.padding(top = 12.dp, start = 20.dp, end = 20.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Disponible para ahorrar", style = MaterialTheme.typography.bodyMedium, color = palette.textPrimary)
                        Text(
                            "Te sobran ${MoneyMath.formatEur(monthPlan.rawFreeAccordingToPlan)} este mes",
                            style = MonoCaptionStyle,
                            color = palette.statusPaid,
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Button(
                        onClick = { onOpenAddEntryPrefilled(monthPlan.rawFreeAccordingToPlan, "Sobrante del mes") },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = palette.surfaceVariant,
                            contentColor = palette.textPrimary,
                        ),
                        shape = RoundedCornerShape(palette.radiusBase),
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Text("Meter sobrante")
                    }
                }
            }
        }

        // Resumen acumulado anual frente al objetivo anual acumulado.
        item("year-summary") {
            InstrumentDivider(subtle = true, modifier = Modifier.padding(horizontal = 20.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Acumulado en $year", style = MaterialTheme.typography.bodyMedium, color = palette.textSecondary)
                    Text(
                        MoneyMath.formatEur(yearTotal, signed = yearTotal < 0.0),
                        style = MonoBodyStyle,
                        color = if (yearTotal >= 0.0) palette.statusPaid else palette.statusError,
                    )
                }
                if (yearTarget > 0.0) {
                    val ratio = (yearTotal / yearTarget).toFloat().coerceIn(0f, 1f)
                    val animatedRatio by animateFloatAsState(
                        targetValue = ratio,
                        animationSpec = InstrumentMotion.maybeSnap(animationsOn, InstrumentMotion.springGentle()),
                        label = "yearSavingsRatio",
                    )
                    val pct = ((yearTotal / yearTarget) * 100.0).coerceAtLeast(0.0).roundToInt()
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(palette.surfaceVariant),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(animatedRatio.coerceIn(0f, 1f))
                                .fillMaxHeight()
                                .background(palette.statusPaid),
                        )
                    }
                    Text(
                        "$pct % del objetivo anual (${MoneyMath.formatEur(yearTarget)})",
                        style = MonoCaptionStyle,
                        color = palette.textMuted,
                    )
                }
            }
        }

        item("entries-hdr") {
            Text(
                text = "Movimientos del mes (${monthEntries.size})",
                style = MaterialTheme.typography.labelLarge,
                color = palette.textMuted,
                modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 6.dp),
            )
        }

        if (monthEntries.isEmpty()) {
            item("empty-entries") {
                Text(
                    text = "Aún no hay apuntes en este mes. Cada aportación o retirada se suma automáticamente.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.textMuted,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
                )
            }
        } else {
            itemsIndexed(monthEntries, key = { _, it -> it.id }) { idx, entry ->
                val isWithdrawal = entry.amount < 0.0
                Column(
                    modifier = Modifier
                        .animateItem(
                            fadeInSpec = InstrumentMotion.itemFadeIn(animationsOn),
                            placementSpec = InstrumentMotion.itemPlacement(animationsOn),
                            fadeOutSpec = InstrumentMotion.itemFadeOut(animationsOn),
                        )
                        .fillMaxWidth()
                        .clickable { onEditEntry(entry) },
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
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
                    if (idx < monthEntries.lastIndex) {
                        InstrumentDivider(subtle = true, modifier = Modifier.padding(horizontal = 20.dp))
                    }
                }
            }
        }

        // Saldos manuales opcionales planos con separadores finos.
        item("balances-toggle") {
            val balancesChevron by animateFloatAsState(
                targetValue = if (showBalances) 180f else 0f,
                animationSpec = InstrumentMotion.maybeSnap(animationsOn, InstrumentMotion.springSnappy()),
                label = "balancesChevron",
            )
            Column(modifier = Modifier.padding(top = 16.dp)) {
                InstrumentDivider(subtle = true, modifier = Modifier.padding(horizontal = 20.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 54.dp)
                        .clickable { showBalances = !showBalances }
                        .padding(horizontal = 20.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Saldos manuales (opcional)", style = MaterialTheme.typography.bodyMedium, color = palette.textPrimary)
                        Text("Sirve para comprobar si cubres pendientes", style = MaterialTheme.typography.bodySmall, color = palette.textMuted)
                    }
                    Icon(
                        imageVector = Icons.Filled.ExpandMore,
                        contentDescription = null,
                        tint = palette.textMuted,
                        modifier = Modifier.graphicsLayer { rotationZ = balancesChevron },
                    )
                }
                AnimatedVisibility(
                    visible = showBalances,
                    enter = InstrumentMotion.expandEnter(animationsOn),
                    exit = InstrumentMotion.collapseExit(animationsOn),
                ) {
                    Column(
                        modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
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
                            InstrumentDivider(subtle = true)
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
                        Button(
                            onClick = { showNewAccount = true },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            shape = RoundedCornerShape(palette.radiusBase),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = palette.surfaceVariant,
                                contentColor = palette.textPrimary,
                            ),
                        ) {
                            Text("Añadir cuenta")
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
                ) { Text("Guardar", color = palette.accentText) }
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
                ) { Text("Crear", color = palette.accentText) }
            },
            dismissButton = {
                TextButton(onClick = { showNewAccount = false }) { Text("Cancelar", color = palette.textMuted) }
            },
        )
    }
}
