package dev.jesusmolano.expenselog.feature.mes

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import dev.jesusmolano.expenselog.BuildConfig
import dev.jesusmolano.expenselog.core.domain.BalanceAccounts
import dev.jesusmolano.expenselog.core.domain.BudgetCycles
import dev.jesusmolano.expenselog.core.domain.BudgetMonth
import dev.jesusmolano.expenselog.core.domain.Calendar
import dev.jesusmolano.expenselog.core.domain.Finance
import dev.jesusmolano.expenselog.core.domain.Pending
import dev.jesusmolano.expenselog.core.model.AppLanguage
import dev.jesusmolano.expenselog.core.model.ExpenseOccurrence
import dev.jesusmolano.expenselog.core.model.ExpenseStore
import dev.jesusmolano.expenselog.core.model.OccurrenceStatus
import dev.jesusmolano.expenselog.core.util.MoneyMath
import dev.jesusmolano.expenselog.ui.components.AnimatedMoneyText
import dev.jesusmolano.expenselog.ui.components.CycleRuler
import dev.jesusmolano.expenselog.ui.components.InstrumentPanel
import dev.jesusmolano.expenselog.ui.components.SegmentedControl
import dev.jesusmolano.expenselog.ui.components.SwipeableExpenseRow
import dev.jesusmolano.expenselog.ui.components.formatMonthTitle
import dev.jesusmolano.expenselog.ui.components.formatShortDate
import dev.jesusmolano.expenselog.ui.theme.LocalInstrumentPalette
import dev.jesusmolano.expenselog.ui.theme.MonoBodyStyle
import dev.jesusmolano.expenselog.ui.theme.MonoCaptionStyle
import dev.jesusmolano.expenselog.ui.theme.MonoHeroStyle

enum class MesFilter { PENDING, ALL, PAID }

/**
 * Pantalla principal **Mes**: cifra hero «Te queda por pagar» (incluyendo atrasos con desglose),
 * línea opcional de cobertura si hay saldo reciente, `CycleRuler`, próximo cobro, filtros, lista
 * con swipe y botón de 1 toque, bloque plegable «Saltados (n)» y cierre de mes.
 */
@Composable
fun MesScreen(
    store: ExpenseStore,
    viewMonthId: String,
    today: String,
    listState: LazyListState,
    dismissedCloseMonth: String?,
    dismissedSalaryPrompt: String?,
    onStepMonth: (Int) -> Unit,
    onOpenOccurrence: (ExpenseOccurrence) -> Unit,
    onTogglePaid: (ExpenseOccurrence) -> Unit,
    onRestoreSkipped: (ExpenseOccurrence) -> Unit,
    onOpenBalanceSheet: () -> Unit,
    onOpenCloseSheet: () -> Unit,
    onDismissCloseBanner: (String) -> Unit,
    onConfirmSalary: (monthId: String, amount: Double, receivedOn: String) -> Unit,
    onDismissSalaryPrompt: (String) -> Unit,
    onAddFirstExpense: () -> Unit,
) {
    val palette = LocalInstrumentPalette.current
    var filter by remember { mutableStateOf(MesFilter.PENDING) }
    var showSkipped by remember { mutableStateOf(false) }

    val cycle = remember(store.finance) { BudgetCycles.resolve(store.finance) }
    val activeMonthId = remember(store.finance, today, cycle) {
        BudgetMonth.resolveActiveMonth(today, store.finance.monthClosures, cycle)
    }
    val range = remember(viewMonthId, cycle) { BudgetCycles.periodRange(viewMonthId, cycle) }
    val monthOccs = remember(store, range) {
        Finance.occurrencesDueBetween(store, range.start, range.end, AppLanguage.ES)
    }
    val carryOver = remember(store, today, viewMonthId, cycle, activeMonthId) {
        if (viewMonthId == activeMonthId) {
            BudgetMonth.selectCarryOverOccurrences(
                store = store,
                today = today,
                language = AppLanguage.ES,
                monthId = viewMonthId,
                cycle = cycle,
                allOpenMonths = true,
            )
        } else {
            emptyList()
        }
    }
    val pendingSummary = remember(carryOver, monthOccs, viewMonthId, range) {
        Pending.monthPendingSummary(
            occurrences = carryOver + monthOccs,
            monthId = viewMonthId,
            range = range,
            includeCarryOver = true,
        )
    }
    val skipped = remember(monthOccs) { monthOccs.filter { it.status == OccurrenceStatus.SKIPPED } }
    val categoriesById = remember(store.categories) { store.categories.associate { it.id to it.name } }
    val plan = remember(store, viewMonthId, today, cycle, activeMonthId) {
        BudgetMonth.buildMonthPlan(store, viewMonthId, today, cycle, activeMonthId, AppLanguage.ES)
    }
    val closeStatus = remember(monthOccs, viewMonthId, cycle) {
        BudgetMonth.monthCloseStatus(monthOccs, viewMonthId, cycle)
    }
    val salaryPrompt = remember(store.finance, today, viewMonthId, activeMonthId, dismissedSalaryPrompt) {
        val p = BudgetMonth.salaryPromptFor(store.finance, today)
        if (p != null && p.monthId != dismissedSalaryPrompt && (viewMonthId == activeMonthId || viewMonthId == p.monthId)) p else null
    }
    val latestBalance = remember(store.finance.balanceCheckins) {
        store.finance.balanceCheckins.entries
            .filter { it.value.deletedAt == null }
            .maxByOrNull { it.key }
    }

    val carryOverIds = remember(carryOver) { carryOver.map { it.id }.toSet() }
    val visibleRows = remember(filter, carryOver, monthOccs) {
        when (filter) {
            MesFilter.PENDING -> (carryOver + monthOccs).filter { it.status == OccurrenceStatus.DUE }
            MesFilter.PAID -> monthOccs.filter { it.status == OccurrenceStatus.PAID }
            MesFilter.ALL -> (carryOver + monthOccs).filter { it.status != OccurrenceStatus.SKIPPED }
        }
    }
    val groupedOverdue = remember(visibleRows, carryOverIds) {
        visibleRows.filter { it.id in carryOverIds && it.status == OccurrenceStatus.DUE }
    }
    val groupedMonth = remember(visibleRows, carryOverIds) {
        visibleRows.filterNot { it.id in carryOverIds && it.status == OccurrenceStatus.DUE }
    }

    val suggestClose = viewMonthId == activeMonthId &&
        dismissedCloseMonth != viewMonthId &&
        !BudgetMonth.isMonthClosed(store.finance.monthClosures, viewMonthId) &&
        (
            BudgetMonth.shouldSuggestAdvance(closeStatus, today, BudgetCycles.configuredPayday(store.finance, viewMonthId), cycle) ||
                BudgetMonth.shouldSuggestCloseWithLeftovers(closeStatus, today, BudgetCycles.configuredPayday(store.finance, viewMonthId), cycle)
            )

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 112.dp),
    ) {
        // Selector de mes.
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
                Text(
                    text = formatMonthTitle(viewMonthId),
                    style = MaterialTheme.typography.titleMedium,
                    color = palette.textPrimary,
                )
                IconButton(onClick = { onStepMonth(1) }, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Filled.ChevronRight, contentDescription = "Mes siguiente", tint = palette.textPrimary)
                }
            }
        }

        // Hero «Te queda por pagar» + desglose de atrasos.
        item("hero") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = if (pendingSummary.count == 0) "Todo pagado este mes" else "Te queda por pagar",
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.textSecondary,
                )
                AnimatedMoneyText(
                    amount = pendingSummary.total,
                    style = MonoHeroStyle,
                    color = if (pendingSummary.total > 0.0) palette.textPrimary else palette.statusPaid,
                )
                if (pendingSummary.overdueCarryOverCount > 0) {
                    Text(
                        text = "${MoneyMath.formatEur(pendingSummary.monthTotal)} del mes · ${MoneyMath.formatEur(pendingSummary.overdueCarryOverTotal)} atrasado (${pendingSummary.overdueCarryOverCount})",
                        style = MonoCaptionStyle,
                        color = palette.statusWarning,
                    )
                } else {
                    Text(
                        text = "${plan.paidExpenseCount} de ${plan.plannedExpenseCount} cobros pagados · ${MoneyMath.formatEur(plan.paidExpensesTotal)} pagado",
                        style = MonoCaptionStyle,
                        color = palette.textMuted,
                    )
                }

                // M16: muestra cobertura solo en el mes activo y con saldo de los últimos 14 días.
                if (viewMonthId == activeMonthId) {
                    latestBalance?.let { (balDate, checkin) ->
                        val ageDays = Calendar.daysBetween(balDate, today)
                        if (ageDays in 0..14) {
                            val diff = MoneyMath.roundCents(checkin.amount - pendingSummary.total)
                            val covers = diff >= 0.0
                            Text(
                                text = if (covers) {
                                    "Saldo del ${formatShortDate(balDate)} (${MoneyMath.formatEur(checkin.amount)}) cubre pendientes (+${MoneyMath.formatEur(diff)})"
                                } else {
                                    "Saldo del ${formatShortDate(balDate)} (${MoneyMath.formatEur(checkin.amount)}) · faltan ${MoneyMath.formatEur(-diff)}"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = if (covers) palette.statusPaid else palette.statusError,
                            )
                        }
                    }
                }
            }
        }

        // Pieza firma: Regla del ciclo.
        item("ruler") {
            CycleRuler(
                range = range,
                occurrences = monthOccs,
                today = today,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
            )
        }

        // Enlace a «Libre según el plan» (con signo si hay déficit).
        item("plan-link") {
            val isDeficit = plan.rawFreeAccordingToPlan < 0.0
            InstrumentPanel(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .clickable(onClick = onOpenBalanceSheet)
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val upcomingNext = remember(monthOccs, today) {
                        monthOccs.filter { it.status == OccurrenceStatus.DUE && it.dueDate >= today }.minByOrNull { it.dueDate }
                    }
                    val overdueNext = remember(carryOver, monthOccs, today) {
                        (carryOver + monthOccs).filter { it.status == OccurrenceStatus.DUE && it.dueDate < today }.minByOrNull { it.dueDate }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Libre según el plan", style = MaterialTheme.typography.bodyMedium, color = palette.textPrimary)
                        when {
                            upcomingNext != null -> Text(
                                "Próximo: ${upcomingNext.template.name} (${formatShortDate(upcomingNext.dueDate)})",
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.textMuted,
                            )

                            overdueNext != null -> Text(
                                "Atrasado: ${overdueNext.template.name} (${formatShortDate(overdueNext.dueDate)})",
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.statusWarning,
                            )
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = MoneyMath.formatEur(plan.rawFreeAccordingToPlan, signed = isDeficit),
                            style = MonoBodyStyle,
                            color = if (isDeficit) palette.statusError else palette.textPrimary,
                        )
                        Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = palette.textMuted, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }

        // Aviso de nómina cuando llega el día de cobro.
        if (salaryPrompt != null) {
            item("salary-prompt") {
                InstrumentPanel(
                    elevated = true,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            "¿Has cobrado la nómina?",
                            style = MaterialTheme.typography.titleSmall,
                            color = palette.textPrimary,
                        )
                        Text(
                            "Previsto: ${MoneyMath.formatEur(salaryPrompt.expectedAmount)}",
                            style = MonoCaptionStyle,
                            color = palette.textSecondary,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = {
                                    onConfirmSalary(salaryPrompt.monthId, salaryPrompt.expectedAmount, today)
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = palette.accent,
                                    contentColor = palette.onAccent,
                                ),
                                shape = RoundedCornerShape(palette.radiusBase),
                                modifier = Modifier.heightIn(min = 48.dp),
                            ) {
                                Text("Sí, cobrada")
                            }
                            TextButton(
                                onClick = { onDismissSalaryPrompt(salaryPrompt.monthId) },
                                modifier = Modifier.heightIn(min = 48.dp),
                            ) {
                                Text("Ahora no", color = palette.textMuted)
                            }
                        }
                    }
                }
            }
        }

        // Banner de cierre de mes sugerido.
        if (suggestClose) {
            item("close-banner") {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    shape = RoundedCornerShape(palette.radiusBase),
                    color = palette.surfaceVariant,
                    border = BorderStroke(1.dp, palette.borderControl),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Cerrar ${formatMonthTitle(viewMonthId)}", style = MaterialTheme.typography.titleSmall, color = palette.textPrimary)
                            Text(
                                if (closeStatus.pendingCount == 0) "Todo al día · Apunta el ahorro" else "${closeStatus.pendingCount} recibos por resolver",
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.textSecondary,
                            )
                        }
                        TextButton(onClick = { onDismissCloseBanner(viewMonthId) }) {
                            Text("Luego", color = palette.textMuted)
                        }
                        TextButton(onClick = onOpenCloseSheet) {
                            Text("Revisar", color = palette.accentText)
                        }
                    }
                }
            }
        }

        // Filtros.
        item("filters") {
            SegmentedControl(
                options = listOf(
                    MesFilter.PENDING to "Pendientes",
                    MesFilter.ALL to "Todos",
                    MesFilter.PAID to "Pagados",
                ),
                selected = filter,
                onSelect = { filter = it },
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            )
        }

        // Estado vacío sin gastos.
        if (store.templates.isEmpty() && carryOver.isEmpty() && monthOccs.isEmpty()) {
            item("empty") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text("Aún no hay gastos registrados", style = MaterialTheme.typography.titleMedium, color = palette.textPrimary)
                    Text(
                        text = if (BuildConfig.DEBUG) {
                            "Añade tu primer recibo o carga los datos de ejemplo desde Ajustes → Datos."
                        } else {
                            "Añade tu primer recibo o importa una copia desde Ajustes → Datos."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.textMuted,
                    )
                    Button(
                        onClick = onAddFirstExpense,
                        colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = palette.onAccent),
                        shape = RoundedCornerShape(palette.radiusBase),
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Text("Añadir primer gasto")
                    }
                }
            }
        } else {
            if (groupedOverdue.isNotEmpty()) {
                item("hdr-overdue") {
                    Text(
                        text = "Atrasados (${groupedOverdue.size})",
                        style = MaterialTheme.typography.labelLarge,
                        color = palette.statusWarning,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                    )
                }
                items(groupedOverdue, key = { "ovr-${it.id}" }) { occ ->
                    SwipeableExpenseRow(
                        occurrence = occ,
                        categoryName = categoriesById[occ.template.categoryId] ?: "General",
                        today = today,
                        onOpen = { onOpenOccurrence(occ) },
                        onTogglePaid = { onTogglePaid(occ) },
                    )
                }
            }

            if (groupedMonth.isNotEmpty()) {
                item("hdr-month") {
                    Text(
                        text = when (filter) {
                            MesFilter.PENDING -> "Pendientes del mes (${groupedMonth.size})"
                            MesFilter.PAID -> "Pagados (${groupedMonth.size})"
                            MesFilter.ALL -> "Del mes (${groupedMonth.size})"
                        },
                        style = MaterialTheme.typography.labelLarge,
                        color = palette.textMuted,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                    )
                }
                items(groupedMonth, key = { it.id }) { occ ->
                    SwipeableExpenseRow(
                        occurrence = occ,
                        categoryName = categoriesById[occ.template.categoryId] ?: "General",
                        today = today,
                        onOpen = { onOpenOccurrence(occ) },
                        onTogglePaid = { onTogglePaid(occ) },
                    )
                }
            }

            if (visibleRows.isEmpty()) {
                item("empty-filter") {
                    Text(
                        text = when (filter) {
                            MesFilter.PENDING -> "No quedan recibos pendientes."
                            MesFilter.PAID -> "Todavía no hay recibos pagados este mes."
                            MesFilter.ALL -> "Sin recibos en este periodo."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.textMuted,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 20.dp),
                    )
                }
            }

            // Bloque plegable «Saltados (n)» con restauración en un toque.
            if (skipped.isNotEmpty()) {
                item("skipped-section") {
                    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                        InstrumentPanel {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .clickable { showSkipped = !showSkipped }
                                    .padding(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text("Saltados (${skipped.size})", style = MaterialTheme.typography.bodyMedium, color = palette.textSecondary)
                                Icon(
                                    imageVector = if (showSkipped) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                                    contentDescription = null,
                                    tint = palette.textMuted,
                                )
                            }
                            AnimatedVisibility(visible = showSkipped) {
                                Column {
                                    skipped.forEach { occ ->
                                        HorizontalDivider(color = palette.borderHairline)
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 16.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(occ.template.name, style = MaterialTheme.typography.bodyMedium, color = palette.textPrimary)
                                                Text(
                                                    "${formatShortDate(occ.dueDate)} · ${MoneyMath.formatEur(occ.template.amount)}",
                                                    style = MonoCaptionStyle,
                                                    color = palette.textMuted,
                                                )
                                            }
                                            TextButton(
                                                onClick = { onRestoreSkipped(occ) },
                                                modifier = Modifier.heightIn(min = 48.dp),
                                            ) {
                                                Text("Restaurar", color = palette.accentText)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Enlace manual para cerrar el mes aunque no haya saltado el banner automático.
            if (viewMonthId == activeMonthId && !BudgetMonth.isMonthClosed(store.finance.monthClosures, viewMonthId)) {
                item("manual-close") {
                    Spacer(Modifier.height(6.dp))
                    TextButton(
                        onClick = onOpenCloseSheet,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .heightIn(min = 48.dp),
                    ) {
                        Text("Cerrar ${formatMonthTitle(viewMonthId)}", color = palette.textMuted)
                    }
                }
            }
        }
    }
}
