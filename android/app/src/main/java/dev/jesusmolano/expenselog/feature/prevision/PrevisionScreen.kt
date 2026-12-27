package dev.jesusmolano.expenselog.feature.prevision

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import dev.jesusmolano.expenselog.core.domain.BudgetCycles
import dev.jesusmolano.expenselog.core.domain.BudgetMonth
import dev.jesusmolano.expenselog.core.domain.PlanInsights
import dev.jesusmolano.expenselog.core.domain.Recurrence
import dev.jesusmolano.expenselog.core.model.AppLanguage
import dev.jesusmolano.expenselog.core.model.ExpenseStore
import dev.jesusmolano.expenselog.core.model.ExpenseTemplate
import dev.jesusmolano.expenselog.core.util.MoneyMath
import dev.jesusmolano.expenselog.ui.components.InstrumentPanel
import dev.jesusmolano.expenselog.ui.components.formatShortDate
import dev.jesusmolano.expenselog.ui.theme.InstrumentHaptics
import dev.jesusmolano.expenselog.ui.theme.LocalInstrumentPalette
import dev.jesusmolano.expenselog.ui.theme.MonoBodyStyle
import dev.jesusmolano.expenselog.ui.theme.MonoCaptionStyle
import dev.jesusmolano.expenselog.ui.theme.MonoHeroStyle

/**
 * Pestaña **Previsión**: próximos recibos grandes, cuánto apartar al mes (provisión),
 * catálogo completo «Todos los gastos» con coste anual, desglose por categorías y gráfico anual.
 */
@Composable
fun PrevisionScreen(
    store: ExpenseStore,
    viewMonthId: String,
    today: String,
    listState: LazyListState,
    onOpenSeries: (ExpenseTemplate) -> Unit,
) {
    val palette = LocalInstrumentPalette.current
    val view = LocalView.current
    val textMeasurer = rememberTextMeasurer()

    val cycle = remember(store.finance) { BudgetCycles.resolve(store.finance) }
    val activeMonthId = remember(store.finance, today, cycle) {
        BudgetMonth.resolveActiveMonth(today, store.finance.monthClosures, cycle)
    }
    val year = remember(viewMonthId) { viewMonthId.take(4).toIntOrNull() ?: 2026 }
    val largeBills = remember(store, today) {
        PlanInsights.buildLargeUpcomingBills(store, today, AppLanguage.ES)
    }
    val provision = remember(store, viewMonthId, cycle) {
        PlanInsights.buildProvisionPlan(store, viewMonthId, cycle, AppLanguage.ES)
    }
    val costs = remember(store, viewMonthId, cycle) {
        PlanInsights.buildRecurringCostInsights(store, viewMonthId, cycle, AppLanguage.ES)
    }
    val annualSeries = remember(store, year, today, activeMonthId, cycle) {
        PlanInsights.buildAnnualSeries(store, year, today, activeMonthId, cycle, AppLanguage.ES)
    }
    var selectedBarIdx by remember(year) { mutableStateOf<Int?>(null) }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 112.dp),
    ) {
        // Hero: cuánto apartar al mes para cubrir recibos anuales y periódicos.
        item("hero-provision") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text("Apartar cada mes (provisión)", style = MaterialTheme.typography.bodyMedium, color = palette.textSecondary)
                Text(
                    MoneyMath.formatEur(provision.monthlyToSetAside),
                    style = MonoHeroStyle,
                    color = palette.textPrimary,
                )
                Text(
                    text = "Coste anual recurrente ${MoneyMath.formatEur(costs.annualTotal)} · media ${MoneyMath.formatEur(costs.monthlyAverage)}/mes",
                    style = MonoCaptionStyle,
                    color = palette.textMuted,
                )
            }
        }

        // Recibos grandes próximos (90 días).
        if (largeBills.items.isNotEmpty()) {
            item("large-hdr") {
                Text(
                    "Próximos recibos grandes (${largeBills.items.size})",
                    style = MaterialTheme.typography.labelLarge,
                    color = palette.textMuted,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                )
            }
            item("large-panel") {
                InstrumentPanel(modifier = Modifier.padding(horizontal = 16.dp)) {
                    largeBills.items.forEachIndexed { idx, bill ->
                        if (idx > 0) HorizontalDivider(color = palette.borderHairline)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(bill.name, style = MaterialTheme.typography.bodyMedium, color = palette.textPrimary)
                                Text(
                                    "${formatShortDate(bill.dueDate)} · en ${bill.daysUntil} días",
                                    style = MonoCaptionStyle,
                                    color = if (bill.daysUntil <= 14) palette.statusWarning else palette.textMuted,
                                )
                            }
                            Text(MoneyMath.formatEur(bill.amount), style = MonoBodyStyle, color = palette.textPrimary)
                        }
                    }
                }
            }
        }

        // Gráfico anual interactivo (gastos vs ahorro).
        item("annual-chart") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Resumen $year", style = MaterialTheme.typography.titleSmall, color = palette.textPrimary)
                    Text("Gastos · Ahorro", style = MonoCaptionStyle, color = palette.textMuted)
                }
                InstrumentPanel {
                    val maxVal = annualSeries.maxOfOrNull { maxOf(it.expenses, it.savings) }?.coerceAtLeast(1.0) ?: 1.0
                    Canvas(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(148.dp)
                            .padding(horizontal = 12.dp, vertical = 12.dp)
                            .pointerInput(annualSeries) {
                                detectTapGestures { offset ->
                                    val idx = ((offset.x / size.width) * 12).toInt().coerceIn(0, 11)
                                    selectedBarIdx = if (selectedBarIdx == idx) null else idx
                                    InstrumentHaptics.step(view)
                                }
                            },
                    ) {
                        val slotW = size.width / 12f
                        val barW = (slotW * 0.32f).coerceAtLeast(4.dp.toPx())
                        val chartH = size.height - 20.dp.toPx()

                        annualSeries.forEachIndexed { idx, item ->
                            val cx = idx * slotW + slotW / 2f
                            val isSelected = selectedBarIdx == idx

                            val expH = ((item.expenses / maxVal).toFloat() * chartH).coerceAtLeast(if (item.expenses > 0) 2.dp.toPx() else 0f)
                            val savH = ((item.savings / maxVal).toFloat() * chartH).coerceAtLeast(if (item.savings > 0) 2.dp.toPx() else 0f)

                            if (expH > 0f) {
                                drawRoundRect(
                                    color = if (isSelected) palette.accent else palette.textSecondary.copy(alpha = 0.72f),
                                    topLeft = Offset(cx - barW - 1.dp.toPx(), chartH - expH),
                                    size = Size(barW, expH),
                                    cornerRadius = CornerRadius(1.5.dp.toPx(), 1.5.dp.toPx()),
                                )
                            }
                            if (savH > 0f) {
                                drawRoundRect(
                                    color = palette.statusPaid,
                                    topLeft = Offset(cx + 1.dp.toPx(), chartH - savH),
                                    size = Size(barW, savH),
                                    cornerRadius = CornerRadius(1.5.dp.toPx(), 1.5.dp.toPx()),
                                )
                            }

                            val layout = textMeasurer.measure(
                                text = item.label.take(1).uppercase(),
                                style = MonoCaptionStyle.copy(color = if (isSelected) palette.accentText else palette.textMuted),
                            )
                            drawText(
                                textLayoutResult = layout,
                                topLeft = Offset(cx - layout.size.width / 2f, chartH + 4.dp.toPx()),
                            )
                        }
                    }

                    selectedBarIdx?.let { idx ->
                        val item = annualSeries[idx]
                        HorizontalDivider(color = palette.borderHairline)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(item.label.replaceFirstChar { it.uppercase() }, style = MaterialTheme.typography.bodyMedium, color = palette.textPrimary)
                            Text(
                                "Gastos ${MoneyMath.formatEur(item.expenses)} · Ahorro ${MoneyMath.formatEur(item.savings)}",
                                style = MonoCaptionStyle,
                                color = palette.textSecondary,
                            )
                        }
                    }
                }
            }
        }

        // Desglose por categorías.
        if (costs.categories.isNotEmpty()) {
            item("cat-hdr") {
                Text(
                    "Por categoría (anual)",
                    style = MaterialTheme.typography.labelLarge,
                    color = palette.textMuted,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                )
            }
            item("cat-panel") {
                InstrumentPanel(modifier = Modifier.padding(horizontal = 16.dp)) {
                    costs.categories.forEachIndexed { idx, cat ->
                        if (idx > 0) HorizontalDivider(color = palette.borderHairline)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(cat.category?.name ?: "General", style = MaterialTheme.typography.bodyMedium, color = palette.textPrimary)
                                Text(
                                    "${(cat.share * 100).toInt()} % · ${MoneyMath.formatEur(cat.monthly)}/mes",
                                    style = MonoCaptionStyle,
                                    color = palette.textMuted,
                                )
                            }
                            Text(MoneyMath.formatEur(cat.annual), style = MonoBodyStyle, color = palette.textPrimary)
                        }
                    }
                }
            }
        }

        // Catálogo completo «Todos los gastos».
        item("catalog-hdr") {
            Text(
                "Todos los gastos (${store.templates.size})",
                style = MaterialTheme.typography.labelLarge,
                color = palette.textMuted,
                modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 8.dp),
            )
        }
        val annualById = costs.categories.flatMap { it.expenses }.associateBy { it.templateId }
        items(store.templates.sortedBy { it.name.lowercase() }, key = { it.id }) { tpl ->
            val annual = annualById[tpl.id]?.annual
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onOpenSeries(tpl) },
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 58.dp)
                        .padding(horizontal = 20.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(tpl.name, style = MaterialTheme.typography.bodyMedium, color = palette.textPrimary)
                        Text(
                            buildString {
                                append("Día ${tpl.dueDay} · ${tpl.recurrence.frequency.wire}")
                                if (Recurrence.isPausedOn(tpl.pauses, today)) append(" · pausado")
                                if (!tpl.endDate.isNullOrBlank()) append(" · fin ${formatShortDate(tpl.endDate!!)}")
                            },
                            style = MonoCaptionStyle,
                            color = palette.textMuted,
                        )
                    }
                    Column(horizontalAlignment = Alignment.End, modifier = Modifier.padding(end = 4.dp)) {
                        Text(MoneyMath.formatEur(tpl.amount), style = MonoBodyStyle, color = palette.textPrimary)
                        if (annual != null) {
                            Text("${MoneyMath.formatEur(annual)}/año", style = MonoCaptionStyle, color = palette.textMuted)
                        }
                    }
                    Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = palette.textMuted, modifier = Modifier.size(18.dp))
                }
                HorizontalDivider(color = palette.borderHairline, modifier = Modifier.padding(horizontal = 20.dp))
            }
        }
    }
}
