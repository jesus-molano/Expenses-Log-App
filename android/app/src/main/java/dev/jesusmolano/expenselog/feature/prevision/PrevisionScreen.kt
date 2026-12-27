package dev.jesusmolano.expenselog.feature.prevision

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.snap
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import dev.jesusmolano.expenselog.core.domain.Categories
import dev.jesusmolano.expenselog.core.domain.ExpenseCatalog
import dev.jesusmolano.expenselog.core.domain.MonthSummaryChangeKind
import dev.jesusmolano.expenselog.core.domain.PlanInsights
import dev.jesusmolano.expenselog.core.model.AppLanguage
import dev.jesusmolano.expenselog.core.model.CategoryTone
import dev.jesusmolano.expenselog.core.model.ExpenseStore
import dev.jesusmolano.expenselog.core.model.ExpenseTemplate
import dev.jesusmolano.expenselog.core.model.PlanPhase
import dev.jesusmolano.expenselog.core.util.MoneyMath
import dev.jesusmolano.expenselog.ui.components.CategoryIcons
import dev.jesusmolano.expenselog.ui.components.InstrumentDivider
import dev.jesusmolano.expenselog.ui.components.formatSmartDate
import dev.jesusmolano.expenselog.ui.theme.InstrumentHaptics
import dev.jesusmolano.expenselog.ui.theme.InstrumentMotion
import dev.jesusmolano.expenselog.ui.theme.LocalAnimationsOn
import dev.jesusmolano.expenselog.ui.theme.LocalInstrumentPalette
import dev.jesusmolano.expenselog.ui.theme.MonoBodyStyle
import dev.jesusmolano.expenselog.ui.theme.MonoCaptionStyle
import dev.jesusmolano.expenselog.ui.theme.MonoHeroStyle
import dev.jesusmolano.expenselog.ui.theme.MonoMediumStyle
import kotlin.math.roundToInt

/**
 * Pestaña **Previsión** sin cajas anidadas:
 * - Provisión mensual + cuadrícula 2×2 de indicadores de control (`salaryShare`, media, coste anual, hucha anual).
 * - Fila-resumen de catálogo «Todos los gastos» (abre `CatalogSheet`).
 * - Mapa interactivo de los 12 meses del año (`buildAnnualSeries`) con salto directo «Abrir [mes]».
 * - Resumen y cambios frente al mes anterior (`buildMonthSummary`, sin puntuales).
 * - Desglose de la hucha/provisión (`provision.items`), próximos recibos grandes y categorías que abren el catálogo filtrado.
 */
@Composable
fun PrevisionScreen(
    store: ExpenseStore,
    catalog: ExpenseCatalog,
    today: String,
    listState: LazyListState,
    onOpenSeries: (ExpenseTemplate) -> Unit,
    onOpenOccurrenceKey: (String) -> Unit,
    onOpenCatalog: (categoryId: String?) -> Unit,
    onOpenMonth: (String) -> Unit,
) {
    val palette = LocalInstrumentPalette.current
    val view = LocalView.current
    val animationsOn = LocalAnimationsOn.current
    val textMeasurer = rememberTextMeasurer()

    val cycle = remember(store.finance) { BudgetCycles.resolve(store.finance) }
    val activeMonthId = remember(store.finance, today, cycle) {
        BudgetMonth.resolveActiveMonth(today, store.finance.monthClosures, cycle)
    }
    var selectedYear by remember(activeMonthId) { mutableIntStateOf(activeMonthId.take(4).toIntOrNull() ?: 2026) }
    val largeBills = remember(store, today) {
        PlanInsights.buildLargeUpcomingBills(store, today, AppLanguage.ES)
    }
    val provision = remember(store, activeMonthId, cycle) {
        PlanInsights.buildProvisionPlan(store, activeMonthId, cycle, AppLanguage.ES)
    }
    val costs = remember(store, activeMonthId, cycle) {
        PlanInsights.buildRecurringCostInsights(store, activeMonthId, cycle, AppLanguage.ES)
    }
    val monthSummary = remember(store, activeMonthId, today, cycle) {
        PlanInsights.buildMonthSummary(
            store = store,
            monthId = activeMonthId,
            today = today,
            cycle = cycle,
            language = AppLanguage.ES,
            excludeOneOffChanges = true,
        )
    }
    val templatesById = remember(store.templates) { store.templates.associateBy { it.id } }
    val annualSeries = remember(store, selectedYear, today, activeMonthId, cycle) {
        PlanInsights.buildAnnualSeries(store, selectedYear, today, activeMonthId, cycle, AppLanguage.ES)
    }
    var selectedBarIdx by remember(selectedYear, activeMonthId) {
        val matchIdx = annualSeries.indexOfFirst { it.monthId == activeMonthId }.takeIf { it >= 0 }
        mutableStateOf(matchIdx)
    }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 104.dp),
    ) {
        // Hero: provisión mensual + cuadrícula 2×2 plana de indicadores de control.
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
            }
            InstrumentDivider()
            Row(modifier = Modifier.fillMaxWidth()) {
                val shareLabel = costs.salaryShare?.let { "${(it * 100.0).roundToInt()} %" } ?: "—"
                KpiCell(
                    label = "Ingresos comprometidos",
                    value = shareLabel,
                    modifier = Modifier.weight(1f),
                )
                Box(modifier = Modifier.width(0.5.dp).height(64.dp).background(palette.borderHairline.copy(alpha = 0.72f)))
                KpiCell(
                    label = "Media mensual",
                    value = MoneyMath.formatEur(costs.monthlyAverage),
                    modifier = Modifier.weight(1f),
                )
            }
            InstrumentDivider()
            Row(modifier = Modifier.fillMaxWidth()) {
                KpiCell(
                    label = "Coste anual",
                    value = MoneyMath.formatEur(costs.annualTotal),
                    modifier = Modifier.weight(1f),
                )
                Box(modifier = Modifier.width(0.5.dp).height(64.dp).background(palette.borderHairline.copy(alpha = 0.72f)))
                KpiCell(
                    label = "Hucha anual",
                    value = MoneyMath.formatEur(provision.annualTotal),
                    modifier = Modifier.weight(1f),
                )
            }
            InstrumentDivider()
        }

        // Fila-resumen de catálogo completo «Todos los gastos».
        item("catalog-entry") {
            val summary = catalog.summary
            val countsText =
                buildList {
                    if (summary.fixedTotalCount > 0) {
                        add(if (summary.fixedTotalCount == 1) "1 fijo" else "${summary.fixedTotalCount} fijos")
                    }
                    if (summary.fixedPausedCount > 0) {
                        add("${summary.fixedPausedCount} en pausa")
                    }
                    if (summary.oneOffCount > 0) {
                        add(if (summary.oneOffCount == 1) "1 puntual" else "${summary.oneOffCount} puntuales")
                    }
                    if (isEmpty() && summary.finishedCount > 0) {
                        add(if (summary.finishedCount == 1) "1 terminado" else "${summary.finishedCount} terminados")
                    }
                }.joinToString(" · ").ifEmpty { "Sin gastos registrados" }
            val endingHint =
                when (summary.endingCommitmentsCount) {
                    0 -> null
                    1 -> "1 permanencia acaba pronto"
                    else -> "${summary.endingCommitmentsCount} permanencias acaban pronto"
                }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 58.dp)
                    .clickable {
                        InstrumentHaptics.select(view)
                        onOpenCatalog(null)
                    }
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("Todos los gastos", style = MaterialTheme.typography.bodyMedium, color = palette.textPrimary)
                    Text(countsText, style = MonoCaptionStyle, color = palette.textMuted)
                    if (endingHint != null) {
                        Text(endingHint, style = MonoCaptionStyle, color = palette.statusWarning)
                    }
                }
                Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = palette.textMuted, modifier = Modifier.size(18.dp))
            }
            InstrumentDivider()
        }

        // Mapa interactivo de los 12 meses del año con salto directo a Mes.
        item("annual-chart") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = { selectedYear-- }, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Filled.ChevronLeft, contentDescription = "Año anterior", tint = palette.textPrimary)
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("Mapa $selectedYear", style = MaterialTheme.typography.titleSmall, color = palette.textPrimary)
                        Text("Gastos · Ahorro (toca un mes)", style = MonoCaptionStyle, color = palette.textMuted)
                    }
                    IconButton(onClick = { selectedYear++ }, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Filled.ChevronRight, contentDescription = "Año siguiente", tint = palette.textPrimary)
                    }
                }
                val maxVal = annualSeries.maxOfOrNull { maxOf(it.expenses, it.savings) }?.coerceAtLeast(1.0) ?: 1.0
                var lastAnimatedYear by rememberSaveable { mutableStateOf<Int?>(null) }
                val chartReveal = remember(selectedYear) {
                    Animatable(if (animationsOn && lastAnimatedYear != selectedYear) 0.15f else 1f)
                }
                LaunchedEffect(selectedYear, animationsOn) {
                    if (!animationsOn) {
                        lastAnimatedYear = selectedYear
                        chartReveal.snapTo(1f)
                    } else if (lastAnimatedYear != selectedYear) {
                        lastAnimatedYear = selectedYear
                        chartReveal.animateTo(1f, InstrumentMotion.springGentle())
                    }
                }
                val reveal = if (animationsOn) chartReveal.value.coerceIn(0f, 1.05f) else 1f
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(140.dp)
                        .padding(horizontal = 20.dp, vertical = 8.dp)
                        .pointerInput(annualSeries) {
                            detectTapGestures { offset ->
                                val idx = ((offset.x / size.width) * 12).toInt().coerceIn(0, 11)
                                selectedBarIdx = idx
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
                        val expH = (((item.expenses / maxVal).toFloat() * chartH) * reveal).coerceAtLeast(if (item.expenses > 0) 2.dp.toPx() else 0f)
                        val savH = (((item.savings / maxVal).toFloat() * chartH) * reveal).coerceAtLeast(if (item.savings > 0) 2.dp.toPx() else 0f)

                        if (expH > 0f) {
                            drawRoundRect(
                                color = if (isSelected) palette.accent else palette.textSecondary.copy(alpha = 0.65f),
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
                        drawText(textLayoutResult = layout, topLeft = Offset(cx - layout.size.width / 2f, chartH + 4.dp.toPx()))
                    }
                }
                AnimatedContent(
                    targetState = selectedBarIdx?.let { annualSeries.getOrNull(it) },
                    modifier = Modifier.fillMaxWidth(),
                    transitionSpec = {
                        if (!animationsOn) {
                            fadeIn(snap()) togetherWith fadeOut(snap())
                        } else {
                            fadeIn(InstrumentMotion.fast()) togetherWith fadeOut(InstrumentMotion.exit())
                        }
                    },
                    label = "annualMonthDetail",
                ) { item ->
                    if (item != null) {
                        val phaseLabel = when (item.phase) {
                            PlanPhase.REGISTERED -> "Registrado"
                            PlanPhase.CURRENT -> "Actual"
                            PlanPhase.PROJECTED -> "Previsto"
                        }
                        Column(modifier = Modifier.fillMaxWidth()) {
                            InstrumentDivider(subtle = true, modifier = Modifier.padding(horizontal = 20.dp))
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 20.dp, vertical = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        "${item.label.replaceFirstChar { it.uppercase() }} $selectedYear · $phaseLabel",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = palette.textPrimary,
                                    )
                                    Text(
                                        "Sobra ${MoneyMath.formatEur(item.remaining)}",
                                        style = MonoBodyStyle,
                                        color = if (item.remaining > 0.0) palette.statusPaid else palette.textSecondary,
                                    )
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text("Gastos ${MoneyMath.formatEur(item.expenses)}", style = MonoCaptionStyle, color = palette.textSecondary)
                                    Text("Ahorro ${MoneyMath.formatEur(item.savings)}", style = MonoCaptionStyle, color = palette.statusPaid)
                                }
                                Button(
                                    onClick = { onOpenMonth(item.monthId) },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = palette.surfaceVariant,
                                        contentColor = palette.textPrimary,
                                    ),
                                    shape = RoundedCornerShape(palette.radiusBase),
                                    modifier = Modifier.heightIn(min = 48.dp),
                                ) {
                                    Text("Abrir ${item.label}")
                                    Spacer(Modifier.width(6.dp))
                                    Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                    }
                }
                InstrumentDivider()
            }
        }

        // Resumen y cambios frente al mes anterior (`buildMonthSummary`).
        item("month-summary") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("Cambios frente al mes anterior", style = MaterialTheme.typography.labelLarge, color = palette.textMuted)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("Gastos previstos", style = MaterialTheme.typography.bodyMedium, color = palette.textPrimary)
                    Text(
                        MoneyMath.formatEur(monthSummary.plannedDelta, signed = true),
                        style = MonoBodyStyle,
                        color = when {
                            monthSummary.plannedDelta > 0.0 -> palette.statusWarning
                            monthSummary.plannedDelta < 0.0 -> palette.statusPaid
                            else -> palette.textSecondary
                        },
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("Ahorro del mes", style = MaterialTheme.typography.bodyMedium, color = palette.textPrimary)
                    Text(
                        MoneyMath.formatEur(monthSummary.savingsDelta, signed = true),
                        style = MonoBodyStyle,
                        color = when {
                            monthSummary.savingsDelta > 0.0 -> palette.statusPaid
                            monthSummary.savingsDelta < 0.0 -> palette.statusError
                            else -> palette.textSecondary
                        },
                    )
                }
                monthSummary.changes.forEach { change ->
                    val tag = when (change.kind) {
                        MonthSummaryChangeKind.NEW -> "NUEVO"
                        MonthSummaryChangeKind.GONE -> "FIN"
                        MonthSummaryChangeKind.UP -> "SUBE"
                        MonthSummaryChangeKind.DOWN -> "BAJA"
                    }
                    val tagColor = when (change.kind) {
                        MonthSummaryChangeKind.NEW, MonthSummaryChangeKind.UP -> palette.statusWarning
                        MonthSummaryChangeKind.GONE, MonthSummaryChangeKind.DOWN -> palette.statusPaid
                    }
                    val tpl = templatesById[change.templateId]
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .then(
                                if (tpl != null) {
                                    Modifier.clickable {
                                        InstrumentHaptics.select(view)
                                        onOpenSeries(tpl)
                                    }
                                } else {
                                    Modifier
                                },
                            )
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(tag, style = MonoCaptionStyle, color = tagColor, modifier = Modifier.width(52.dp))
                        Text(change.name, style = MaterialTheme.typography.bodySmall, color = palette.textPrimary, modifier = Modifier.weight(1f))
                        Text(MoneyMath.formatEur(change.delta, signed = true), style = MonoCaptionStyle, color = tagColor)
                        if (tpl != null) {
                            Spacer(Modifier.width(4.dp))
                            Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = palette.textMuted, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }
            InstrumentDivider()
        }

        // Desglose de la hucha / provisión (`provision.items`).
        if (provision.items.isNotEmpty()) {
            item("provision-hdr") {
                Text(
                    "Desglose de la hucha (${provision.items.size})",
                    style = MaterialTheme.typography.labelLarge,
                    color = palette.textMuted,
                    modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 6.dp),
                )
            }
            itemsIndexed(provision.items, key = { _, it -> "prov-${it.template.id}" }) { idx, item ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpenSeries(item.template) },
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(item.template.name, style = MaterialTheme.typography.bodyMedium, color = palette.textPrimary)
                            val next = item.next
                            Text(
                                if (next != null) {
                                    val monthsTxt = if (next.monthsUntil == 1) "En 1 mes" else "En ${next.monthsUntil} meses"
                                    "$monthsTxt (${formatSmartDate(next.dueDate, today)}) · ${MoneyMath.formatEur(item.annual)}/año"
                                } else {
                                    "${MoneyMath.formatEur(item.annual)}/año"
                                },
                                style = MonoCaptionStyle,
                                color = palette.textMuted,
                            )
                        }
                        Text(
                            "${MoneyMath.formatEur(item.next?.perMonthUntilDue ?: item.monthly)}/mes",
                            style = MonoBodyStyle,
                            color = palette.accentText,
                        )
                    }
                    if (idx < provision.items.lastIndex) {
                        InstrumentDivider(subtle = true, modifier = Modifier.padding(horizontal = 20.dp))
                    }
                }
            }
        }

        // Próximos recibos grandes (90 días).
        if (largeBills.items.isNotEmpty()) {
            item("large-hdr") {
                Text(
                    "Próximos recibos grandes (${largeBills.items.size})",
                    style = MaterialTheme.typography.labelLarge,
                    color = palette.textMuted,
                    modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 6.dp),
                )
            }
            itemsIndexed(largeBills.items, key = { _, it -> "large-${it.occurrenceId}" }) { idx, bill ->
                val canOpen = bill.templateId.isNotEmpty() && bill.occurrenceDate.isNotEmpty()
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(
                            if (canOpen) {
                                Modifier.clickable {
                                    InstrumentHaptics.select(view)
                                    onOpenOccurrenceKey("${bill.templateId}|${bill.occurrenceDate}")
                                }
                            } else {
                                Modifier
                            },
                        ),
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
                            Text(bill.name, style = MaterialTheme.typography.bodyMedium, color = palette.textPrimary)
                            Text(
                                "${formatSmartDate(bill.dueDate, today)} · ${if (bill.daysUntil == 1) "en 1 día" else "en ${bill.daysUntil} días"}",
                                style = MonoCaptionStyle,
                                color = if (bill.daysUntil <= 14) palette.statusWarning else palette.textMuted,
                            )
                        }
                        Text(MoneyMath.formatEur(bill.amount), style = MonoBodyStyle, color = palette.textPrimary)
                        if (canOpen) {
                            Spacer(Modifier.width(4.dp))
                            Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = palette.textMuted, modifier = Modifier.size(18.dp))
                        }
                    }
                    if (idx < largeBills.items.lastIndex) {
                        InstrumentDivider(subtle = true, modifier = Modifier.padding(horizontal = 20.dp))
                    }
                }
            }
        }

        // Desglose por categorías con nombre localizado («Vehículo») y barra de acento de 3 dp.
        if (costs.categories.isNotEmpty()) {
            item("cat-hdr") {
                Text(
                    "Por categoría (anual)",
                    style = MaterialTheme.typography.labelLarge,
                    color = palette.textMuted,
                    modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 6.dp),
                )
            }
            itemsIndexed(costs.categories, key = { _, it -> "cat-${it.categoryId}" }) { idx, cat ->
                val tone = cat.category?.tone ?: CategoryTone.SLATE
                val displayName = Categories.label(cat.category?.name ?: "General", AppLanguage.ES)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            InstrumentHaptics.select(view)
                            onOpenCatalog(cat.categoryId)
                        },
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .padding(horizontal = 20.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .width(3.dp)
                                .height(26.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(palette.categoryToneColor(tone)),
                        )
                        Spacer(Modifier.width(8.dp))
                        Icon(
                            imageVector = CategoryIcons.resolve(cat.category?.icon, cat.category?.name),
                            contentDescription = null,
                            tint = palette.categoryToneColor(tone),
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(displayName, style = MaterialTheme.typography.bodyMedium, color = palette.textPrimary)
                            Text(
                                "${(cat.share * 100).roundToInt()} % · ${MoneyMath.formatEur(cat.monthly)}/mes",
                                style = MonoCaptionStyle,
                                color = palette.textMuted,
                            )
                        }
                        Text(MoneyMath.formatEur(cat.annual), style = MonoBodyStyle, color = palette.textPrimary)
                        Spacer(Modifier.width(4.dp))
                        Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = palette.textMuted, modifier = Modifier.size(18.dp))
                    }
                    if (idx < costs.categories.lastIndex) {
                        InstrumentDivider(subtle = true, modifier = Modifier.padding(horizontal = 20.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun KpiCell(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    val palette = LocalInstrumentPalette.current
    Column(
        modifier = modifier.padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = palette.textMuted, maxLines = 1)
        Text(value, style = MonoMediumStyle, color = palette.textPrimary, maxLines = 1)
    }
}
