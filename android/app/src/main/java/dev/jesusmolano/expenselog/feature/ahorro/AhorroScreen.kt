package dev.jesusmolano.expenselog.feature.ahorro

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.jesusmolano.expenselog.core.domain.BudgetCycle
import dev.jesusmolano.expenselog.core.domain.BudgetCycles
import dev.jesusmolano.expenselog.core.domain.BudgetMonth
import dev.jesusmolano.expenselog.core.domain.SavingsInsights
import dev.jesusmolano.expenselog.core.model.AppLanguage
import dev.jesusmolano.expenselog.core.model.ExpenseStore
import dev.jesusmolano.expenselog.core.model.SavingsEntry
import dev.jesusmolano.expenselog.core.util.MoneyMath
import dev.jesusmolano.expenselog.ui.components.AnimatedMoneyText
import dev.jesusmolano.expenselog.ui.components.InstrumentDivider
import dev.jesusmolano.expenselog.ui.components.SavingsMeter
import dev.jesusmolano.expenselog.ui.components.formatMonthTitle
import dev.jesusmolano.expenselog.ui.components.formatShortDate
import dev.jesusmolano.expenselog.ui.theme.InstrumentHaptics
import dev.jesusmolano.expenselog.ui.theme.LocalInstrumentPalette
import dev.jesusmolano.expenselog.ui.theme.MonoBodyStyle
import dev.jesusmolano.expenselog.ui.theme.MonoCaptionStyle
import dev.jesusmolano.expenselog.ui.theme.MonoDualHeroStyle
import dev.jesusmolano.expenselog.ui.theme.MonoMediumStyle
import kotlin.math.roundToInt

/**
 * Pestaña **Ahorro** rediseñada bajo `DESIGN.md`:
 * - Hero dual «Ahorrado este mes» | «Puedes apartar» (real, sin duplicar objetivo ni ignorar atrasos/provisión).
 * - `SavingsMeter` calibrado, animado e interactivo vinculado a la lista de movimientos.
 * - `AnnualSavingsRuler` con totales YTD frente a objetivos transcurridos y tasa de ahorro.
 * - Bloque visible «Tengo ahorrado» con colchón en meses de gastos fijos y enlace a `SavingsVaultSheet`.
 */
@Composable
fun AhorroScreen(
    store: ExpenseStore,
    viewMonthId: String,
    today: String,
    listState: LazyListState,
    onStepMonth: (Int) -> Unit,
    onSelectMonth: (String) -> Unit,
    onResetToActiveMonth: () -> Unit,
    onOpenAddEntry: () -> Unit,
    onOpenAddEntryPrefilled: (amount: Double, note: String) -> Unit,
    onEditEntry: (SavingsEntry) -> Unit,
    onOpenTargetSheet: () -> Unit,
    onOpenVaultSheet: () -> Unit,
) {
    val palette = LocalInstrumentPalette.current
    val density = LocalDensity.current
    val view = LocalView.current

    val cycle = remember(store.finance) { BudgetCycles.resolve(store.finance) }
    val activeMonthId =
        remember(store.finance, today, cycle) {
            BudgetMonth.resolveActiveMonth(today, store.finance.monthClosures, cycle)
        }
    val range = remember(viewMonthId, cycle) { BudgetCycles.periodRange(viewMonthId, cycle) }
    val insight =
        remember(store, viewMonthId, today, cycle, activeMonthId) {
            SavingsInsights.buildMonthInsight(store, viewMonthId, today, cycle, activeMonthId, AppLanguage.ES)
        }
    val monthEntries =
        remember(store.finance.savingsEntries, viewMonthId) {
            store.finance.savingsEntries.values
                .filter { it.deletedAt == null && it.monthId == viewMonthId }
                .sortedWith(compareByDescending<SavingsEntry> { it.date }.thenByDescending { it.updatedAt })
        }

    val viewYear = viewMonthId.take(4).toIntOrNull() ?: today.take(4).toIntOrNull() ?: 2026
    var selectedYear by remember(viewYear) { mutableIntStateOf(viewYear) }
    val annualSummary =
        remember(store, selectedYear, activeMonthId, cycle) {
            SavingsInsights.buildAnnualSummary(store, selectedYear, activeMonthId, AppLanguage.ES, cycle)
        }
    val vault =
        remember(store, activeMonthId, cycle) {
            SavingsInsights.buildVaultSummary(store, activeMonthId, cycle, AppLanguage.ES)
        }

    var selectedEntryId by remember(viewMonthId) { mutableStateOf<String?>(null) }
    val edgeGuardPx = with(density) { 24.dp.toPx() }
    val monthSwipeThresholdPx = with(density) { 64.dp.toPx() }
    val activeYear = activeMonthId.take(4).toIntOrNull() ?: viewYear

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 104.dp),
    ) {
        // Barra de mes con gesto horizontal y guardia de borde.
        item("month-nav") {
            var dragAcc by remember { mutableFloatStateOf(0f) }
            var dragAllowed by remember { mutableStateOf(false) }
            Column(
                modifier =
                Modifier
                    .fillMaxWidth()
                    .pointerInput(viewMonthId) {
                        detectHorizontalDragGestures(
                            onDragStart = { start ->
                                dragAllowed = start.x > edgeGuardPx && start.x < size.width - edgeGuardPx
                                dragAcc = 0f
                            },
                            onHorizontalDrag = { _, dragAmount ->
                                if (dragAllowed) dragAcc += dragAmount
                            },
                            onDragEnd = {
                                if (dragAllowed) {
                                    if (dragAcc <= -monthSwipeThresholdPx) {
                                        InstrumentHaptics.step(view)
                                        onStepMonth(1)
                                    } else if (dragAcc >= monthSwipeThresholdPx) {
                                        InstrumentHaptics.step(view)
                                        onStepMonth(-1)
                                    }
                                }
                                dragAllowed = false
                                dragAcc = 0f
                            },
                            onDragCancel = {
                                dragAllowed = false
                                dragAcc = 0f
                            },
                        )
                    },
            ) {
                Row(
                    modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = { onStepMonth(-1) }, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Filled.ChevronLeft, contentDescription = "Mes anterior", tint = palette.textPrimary)
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f)) {
                        Text(
                            text = formatMonthTitle(viewMonthId),
                            style = MaterialTheme.typography.titleMedium,
                            color = palette.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (cycle is BudgetCycle.Payday) {
                            Text(
                                text = "${formatShortDate(range.start)} – ${formatShortDate(range.end)}",
                                style = MonoCaptionStyle,
                                color = palette.textMuted,
                            )
                        }
                    }
                    IconButton(onClick = { onStepMonth(1) }, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Filled.ChevronRight, contentDescription = "Mes siguiente", tint = palette.textPrimary)
                    }
                }
                if (!insight.isActiveMonth) {
                    TextButton(
                        onClick = onResetToActiveMonth,
                        modifier = Modifier.align(Alignment.CenterHorizontally).heightIn(min = 48.dp),
                    ) {
                        Text(
                            text = "Volver a ${formatMonthTitle(activeMonthId).substringBefore(" ").lowercase()}",
                            style = MaterialTheme.typography.labelMedium,
                            color = palette.accentText,
                        )
                    }
                }
            }
        }

        // Hero dual + SavingsMeter calibrado + objetivo tocable.
        item("hero") {
            val stackHero = density.fontScale >= 1.3f
            val goalMet = insight.target > 0.0 && insight.netSaved >= insight.target
            val savedColor =
                when {
                    insight.netSaved < 0.0 -> palette.statusError
                    goalMet -> palette.statusPaid
                    else -> palette.textPrimary
                }
            val savedLabel =
                if (insight.isActiveMonth) {
                    "Ahorrado este mes"
                } else {
                    "Ahorrado en ${formatMonthTitle(viewMonthId).substringBefore(" ").lowercase()}"
                }
            val rightLabel =
                when {
                    !insight.isActiveMonth -> "Objetivo"
                    insight.awaitingSalary -> "Al cobrar"
                    insight.availableToSetAside > 0.0 -> "Puedes apartar"
                    else -> "Sin margen"
                }
            val rightAmount = if (insight.isActiveMonth) insight.availableToSetAside else insight.target
            val onRightClick: () -> Unit = {
                if (!insight.isActiveMonth) {
                    onOpenTargetSheet()
                } else if (insight.availableToSetAside > 0.0) {
                    val note = if (insight.remainingToTarget > 0.0) "Objetivo mensual" else "Sobrante del mes"
                    onOpenAddEntryPrefilled(insight.suggestedQuickAmount, note)
                } else {
                    onOpenAddEntry()
                }
            }

            Column(
                modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (stackHero) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Column {
                            Text(savedLabel, style = MaterialTheme.typography.bodySmall, color = palette.textSecondary)
                            AnimatedMoneyText(
                                amount = insight.netSaved,
                                style = MonoDualHeroStyle,
                                color = savedColor,
                                signed = insight.netSaved < 0.0,
                            )
                        }
                        InstrumentDivider(subtle = true)
                        Row(
                            modifier =
                            Modifier
                                .fillMaxWidth()
                                .heightIn(min = 52.dp)
                                .clickable(onClick = onRightClick),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(rightLabel, style = MaterialTheme.typography.bodySmall, color = palette.textSecondary)
                                AnimatedMoneyText(
                                    amount = rightAmount,
                                    style = MonoDualHeroStyle,
                                    color = if (rightAmount > 0.0) palette.accentText else palette.textSecondary,
                                )
                            }
                            Icon(
                                imageVector = Icons.Filled.ChevronRight,
                                contentDescription = rightLabel,
                                tint = palette.textMuted,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(
                            modifier = Modifier.weight(1f).padding(end = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = savedLabel,
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            AnimatedMoneyText(
                                amount = insight.netSaved,
                                style = MonoDualHeroStyle,
                                color = savedColor,
                                signed = insight.netSaved < 0.0,
                            )
                        }
                        Box(
                            modifier =
                            Modifier
                                .width(0.5.dp)
                                .height(42.dp)
                                .background(palette.borderHairline.copy(alpha = 0.65f)),
                        )
                        Row(
                            modifier =
                            Modifier
                                .weight(1f)
                                .heightIn(min = 52.dp)
                                .clickable(onClick = onRightClick)
                                .padding(start = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    text = rightLabel,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = palette.textSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                AnimatedMoneyText(
                                    amount = rightAmount,
                                    style = MonoDualHeroStyle,
                                    color = if (rightAmount > 0.0) palette.accentText else palette.textSecondary,
                                )
                            }
                            Icon(
                                imageVector = Icons.Filled.ChevronRight,
                                contentDescription = rightLabel,
                                tint = palette.textMuted,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }

                SavingsMeter(
                    entries = monthEntries,
                    target = insight.target,
                    availableToSetAside = insight.availableToSetAside,
                    selectedEntryId = selectedEntryId,
                    onSelectEntry = { selectedEntryId = it?.id },
                    onInspectCaptionClick = onEditEntry,
                    modifier = Modifier.padding(top = 2.dp),
                )

                // Fila tocable del objetivo mensual.
                Row(
                    modifier =
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clickable(onClick = onOpenTargetSheet),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val targetLine =
                        if (insight.target > 0.0) {
                            val pct = (insight.progressRatio * 100.0).roundToInt()
                            if (insight.remainingToTarget <= 0.0) {
                                "$pct % · objetivo de ${MoneyMath.formatEur(insight.target)} cumplido"
                            } else {
                                "$pct % de ${MoneyMath.formatEur(insight.target)} · faltan ${MoneyMath.formatEur(insight.remainingToTarget)}"
                            }
                        } else {
                            "Definir objetivo mensual"
                        }
                    Text(
                        text = targetLine,
                        style = MonoCaptionStyle,
                        color =
                        when {
                            insight.target <= 0.0 -> palette.accentText
                            goalMet -> palette.statusPaid
                            else -> palette.textMuted
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(8.dp))
                    Icon(
                        imageVector = Icons.Filled.Edit,
                        contentDescription = "Editar objetivo",
                        tint = if (insight.target <= 0.0) palette.accentText else palette.textMuted,
                        modifier = Modifier.size(15.dp),
                    )
                }

                if (insight.isActiveMonth && insight.provisionMonthly > 0.0 && insight.availableToSetAside < insight.availableBeforeProvision) {
                    Text(
                        text = "Descontada provisión de ${MoneyMath.formatEur(insight.provisionMonthly)} para recibos anuales",
                        style = MonoCaptionStyle,
                        color = palette.textMuted,
                    )
                }
            }
        }

        // Regla del año + ritmo YTD honesto y tasa de ahorro.
        item("year-ruler") {
            InstrumentDivider(modifier = Modifier.padding(top = 6.dp))
            Column(
                modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { selectedYear-- }, modifier = Modifier.size(48.dp)) {
                            Icon(Icons.Filled.ChevronLeft, contentDescription = "Año anterior", tint = palette.textPrimary)
                        }
                        val yearTitle =
                            if (selectedYear == activeYear && annualSummary.lastElapsedMonthLabel != null) {
                                "$selectedYear (hasta ${annualSummary.lastElapsedMonthLabel})"
                            } else {
                                "$selectedYear"
                            }
                        Text(
                            text = yearTitle,
                            style = MaterialTheme.typography.titleSmall,
                            color = palette.textPrimary,
                        )
                        IconButton(onClick = { selectedYear++ }, modifier = Modifier.size(48.dp)) {
                            Icon(Icons.Filled.ChevronRight, contentDescription = "Año siguiente", tint = palette.textPrimary)
                        }
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        val ytdText =
                            if (annualSummary.ytdTarget > 0.0) {
                                "${MoneyMath.formatEur(annualSummary.ytdSaved, signed = annualSummary.ytdSaved < 0.0)} / ${MoneyMath.formatEur(annualSummary.ytdTarget)}"
                            } else {
                                MoneyMath.formatEur(annualSummary.yearSaved, signed = annualSummary.yearSaved < 0.0)
                            }
                        Text(
                            text = ytdText,
                            style = MonoCaptionStyle,
                            color =
                            when {
                                annualSummary.ytdSaved < 0.0 -> palette.statusError
                                annualSummary.ytdTarget > 0.0 && annualSummary.ytdSaved >= annualSummary.ytdTarget -> palette.statusPaid
                                else -> palette.textPrimary
                            },
                        )
                        annualSummary.ytdSavingsRate?.let { rate ->
                            val pct = (rate * 100.0).roundToInt()
                            Text(
                                text = "$pct % de ingresos",
                                style = MonoCaptionStyle,
                                color = palette.textMuted,
                            )
                        }
                    }
                }
                AnnualSavingsRuler(
                    summary = annualSummary,
                    selectedMonthId = viewMonthId,
                    onSelectMonth = onSelectMonth,
                )
            }
        }

        // Movimientos del mes vinculados bidireccionalmente con SavingsMeter.
        item("entries-hdr") {
            InstrumentDivider()
            Text(
                text = "Movimientos (${monthEntries.size})",
                style = MaterialTheme.typography.labelLarge,
                color = palette.textMuted,
                modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 6.dp),
            )
        }

        if (monthEntries.isEmpty()) {
            item("empty-entries") {
                val emptyText =
                    if (insight.netSaved > 0.0) {
                        "Ahorro registrado: ${MoneyMath.formatEur(insight.netSaved)} (sin apuntes individuales)."
                    } else {
                        "Aún no hay apuntes en este mes. Usa el botón + para añadir una aportación o retirada."
                    }
                Text(
                    text = emptyText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.textMuted,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                )
            }
        } else {
            itemsIndexed(monthEntries, key = { _, it -> it.id }) { idx, entry ->
                val isWithdrawal = entry.amount < 0.0
                val isSelected = selectedEntryId == entry.id
                Column(
                    modifier =
                    Modifier
                        .fillMaxWidth()
                        .background(if (isSelected) palette.surfaceVariant else palette.bg)
                        .clickable { onEditEntry(entry) },
                ) {
                    Row(
                        modifier =
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (isSelected) {
                            Box(
                                modifier =
                                Modifier
                                    .width(3.dp)
                                    .height(40.dp)
                                    .background(palette.accent),
                            )
                        }
                        Row(
                            modifier =
                            Modifier
                                .weight(1f)
                                .padding(
                                    start = if (isSelected) 17.dp else 20.dp,
                                    end = 20.dp,
                                    top = 10.dp,
                                    bottom = 10.dp,
                                ),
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
                                color = if (isWithdrawal) palette.statusError else palette.textPrimary,
                            )
                        }
                    }
                    if (idx < monthEntries.lastIndex) {
                        InstrumentDivider(subtle = true, modifier = Modifier.padding(horizontal = 20.dp))
                    }
                }
            }
        }

        // Bloque visible «Tengo ahorrado» (total real en cuentas de ahorro + colchón + conciliación).
        item("vault-summary") {
            InstrumentDivider(modifier = Modifier.padding(top = 12.dp))
            Row(
                modifier =
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 68.dp)
                    .clickable(onClick = onOpenVaultSheet)
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Tengo ahorrado",
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.textSecondary,
                        )
                        Text(
                            text = vault.totalBalance?.let { MoneyMath.formatEur(it) } ?: "Añadir saldo",
                            style = MonoMediumStyle,
                            color = if (vault.totalBalance != null) palette.textPrimary else palette.accentText,
                        )
                    }
                    val meta =
                        buildString {
                            vault.latestDate?.let { append(formatShortDate(it)) }
                            if (vault.totalDelta != null && vault.previousReferenceDate != null) {
                                if (isNotEmpty()) append(" · ")
                                append("${MoneyMath.formatEur(vault.totalDelta!!, signed = true)} vs ${formatShortDate(vault.previousReferenceDate!!)}")
                            }
                            vault.monthsOfFixedExpensesCovered?.let { months ->
                                if (isNotEmpty()) append(" · ")
                                val mStr = String.format(java.util.Locale.forLanguageTag("es-ES"), "%.1f", months)
                                append("cubre $mStr meses de fijos")
                            }
                        }
                    Text(
                        text = meta.ifBlank { "Anota el saldo de tu cuenta de ahorro para ver tu total" },
                        style = MonoCaptionStyle,
                        color = palette.textMuted,
                    )
                    vault.reconciliationHint?.let { hint ->
                        Text(
                            text = "Diferencia de ${MoneyMath.formatEur(hint.diff, signed = true)} con apuntes · Revisar",
                            style = MonoCaptionStyle,
                            color = palette.accentText,
                        )
                    }
                }
                Spacer(Modifier.width(8.dp))
                Icon(
                    imageVector = Icons.Filled.ChevronRight,
                    contentDescription = "Abrir cuentas de ahorro",
                    tint = palette.textMuted,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}
