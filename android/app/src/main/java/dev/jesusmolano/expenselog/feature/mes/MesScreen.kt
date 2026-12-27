package dev.jesusmolano.expenselog.feature.mes

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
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
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.jesusmolano.expenselog.BuildConfig
import dev.jesusmolano.expenselog.core.domain.BudgetCycle
import dev.jesusmolano.expenselog.core.domain.BudgetCycles
import dev.jesusmolano.expenselog.core.domain.BudgetMonth
import dev.jesusmolano.expenselog.core.domain.Calendar
import dev.jesusmolano.expenselog.core.domain.Finance
import dev.jesusmolano.expenselog.core.domain.Pending
import dev.jesusmolano.expenselog.core.domain.ReminderSchedule
import dev.jesusmolano.expenselog.core.domain.Timeline
import dev.jesusmolano.expenselog.core.domain.TimelineSection
import dev.jesusmolano.expenselog.core.domain.TimelineSectionKind
import dev.jesusmolano.expenselog.core.model.AppLanguage
import dev.jesusmolano.expenselog.core.model.CategoryTone
import dev.jesusmolano.expenselog.core.model.ExpenseOccurrence
import dev.jesusmolano.expenselog.core.model.ExpenseStore
import dev.jesusmolano.expenselog.core.model.OccurrenceStatus
import dev.jesusmolano.expenselog.core.util.MoneyMath
import dev.jesusmolano.expenselog.ui.components.AnimatedMoneyText
import dev.jesusmolano.expenselog.ui.components.CycleRuler
import dev.jesusmolano.expenselog.ui.components.InstrumentDivider
import dev.jesusmolano.expenselog.ui.components.SegmentedControl
import dev.jesusmolano.expenselog.ui.components.SwipeableExpenseRow
import dev.jesusmolano.expenselog.ui.components.formatMonthTitle
import dev.jesusmolano.expenselog.ui.components.formatShortDate
import dev.jesusmolano.expenselog.ui.theme.InstrumentHaptics
import dev.jesusmolano.expenselog.ui.theme.LocalInstrumentPalette
import dev.jesusmolano.expenselog.ui.theme.MonoBodyStyle
import dev.jesusmolano.expenselog.ui.theme.MonoCaptionStyle
import dev.jesusmolano.expenselog.ui.theme.MonoDualHeroStyle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate
import kotlin.math.roundToInt

enum class MesFilter { PENDING, ALL, PAID }

/**
 * Pantalla principal **Mes** sin cajas anidadas:
 * - Cabecera compacta (~280–315 dp) con barra de mes (gesto horizontal con guardia de borde),
 *   bloque dual «Te queda por pagar» | «Te sobra», barra de progreso, línea de cobertura/nómina
 *   y `CycleRuler` interactivo conectado a la lista.
 * - Eje temporal cronológico por días con raíl de 1 dp, marcador físico «Hoy», subtotales diarios,
 *   notas de cargo desplazado, sección «Saltados (n)» y `NextMonthPreview`.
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
    onResetToActiveMonth: () -> Unit,
    onReopenMonth: (String) -> Unit,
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
    val density = LocalDensity.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()

    var filter by remember { mutableStateOf(MesFilter.PENDING) }
    var showSkipped by remember { mutableStateOf(false) }
    var highlightedDayDate by remember { mutableStateOf<String?>(null) }
    var pendingScrollDate by remember { mutableStateOf<String?>(null) }
    var didAutoScrollTodayFor by remember { mutableStateOf<String?>(null) }

    val cycle = remember(store.finance) { BudgetCycles.resolve(store.finance) }
    val calendarMonthId = remember(today, cycle) { BudgetCycles.periodIdOf(today, cycle) }
    val activeMonthId = remember(store.finance, today, cycle) {
        BudgetMonth.resolveActiveMonth(today, store.finance.monthClosures, cycle)
    }
    val nextMonthId = remember(viewMonthId) { BudgetCycles.addMonthId(viewMonthId, 1) }
    val range = remember(viewMonthId, cycle) { BudgetCycles.periodRange(viewMonthId, cycle) }
    val nextRange = remember(nextMonthId, cycle) { BudgetCycles.periodRange(nextMonthId, cycle) }
    val monthOccs = remember(store, range) {
        Finance.occurrencesDueBetween(store, range.start, range.end, AppLanguage.ES)
    }
    val nextMonthOccs = remember(store, nextRange, viewMonthId, activeMonthId) {
        if (viewMonthId == activeMonthId) {
            val allNext = Finance.occurrencesDueBetween(store, nextRange.start, nextRange.end, AppLanguage.ES)
                .filter { it.status == OccurrenceStatus.DUE }
            val sevenDaysEnd = runCatching { LocalDate.parse(nextRange.start).plusDays(6).toString() }.getOrDefault(nextRange.end)
            val early = allNext.filter { it.dueDate <= sevenDaysEnd }
            early.ifEmpty { allNext.take(3) }
        } else {
            emptyList()
        }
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
    val categoriesById = remember(store.categories) { store.categories.associateBy { it.id } }
    val globalRemindersEnabled = remember(store.preferences.reminders) {
        (store.preferences.reminders ?: ReminderSchedule.DEFAULT_PREFERENCES).defaultEnabled
    }
    val plan = remember(store, viewMonthId, today, cycle, activeMonthId) {
        BudgetMonth.buildMonthPlan(store, viewMonthId, today, cycle, activeMonthId, AppLanguage.ES)
    }
    val paydayOutlook = remember(store, today, viewMonthId, activeMonthId) {
        if (viewMonthId == activeMonthId) {
            BudgetMonth.buildPaydayOutlook(store, today, AppLanguage.ES, allOpenCarryOver = true)
        } else {
            null
        }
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

    val filteredOccurrences = remember(filter, carryOver, monthOccs) {
        when (filter) {
            MesFilter.PENDING -> (carryOver + monthOccs).filter { it.status == OccurrenceStatus.DUE }
            MesFilter.PAID -> monthOccs.filter { it.status == OccurrenceStatus.PAID }
            MesFilter.ALL -> (carryOver + monthOccs).filter { it.status != OccurrenceStatus.SKIPPED }
        }
    }
    val sections = remember(filteredOccurrences, today, viewMonthId, cycle, filter) {
        Timeline.buildSections(
            occurrences = filteredOccurrences,
            today = today,
            monthId = viewMonthId,
            cycle = cycle,
            includeTodayPlaceholder = filter != MesFilter.PAID,
            language = AppLanguage.ES,
        )
    }

    val suggestClose = viewMonthId == activeMonthId &&
        dismissedCloseMonth != viewMonthId &&
        !BudgetMonth.isMonthClosed(store.finance.monthClosures, viewMonthId) &&
        (
            BudgetMonth.shouldSuggestAdvance(closeStatus, today, BudgetCycles.configuredPayday(store.finance, viewMonthId), cycle) ||
                BudgetMonth.shouldSuggestCloseWithLeftovers(closeStatus, today, BudgetCycles.configuredPayday(store.finance, viewMonthId), cycle)
            )

    // Calcula índices exactos de cabecera por día para saltos suaves desde CycleRuler y auto-scroll a Hoy.
    val sectionIndexByDate = remember(sections, salaryPrompt, suggestClose) {
        var idx = 0
        idx += 1 // month-nav
        idx += 1 // hero
        idx += 1 // ruler
        if (salaryPrompt != null) idx += 1
        if (suggestClose) idx += 1
        idx += 1 // filters
        val map = LinkedHashMap<String, Int>()
        for (section in sections) {
            if (section.kind != TimelineSectionKind.CARRY_OVER) {
                map.putIfAbsent(section.anchorDate, idx)
            }
            map.putIfAbsent(section.id, idx)
            idx += 1 + section.items.size
        }
        map
    }

    val scrollToDate: (String) -> Unit = { targetDate ->
        val visibleInCurrent = sections.any { it.kind != TimelineSectionKind.CARRY_OVER && it.anchorDate == targetDate }
        if (!visibleInCurrent && filter != MesFilter.ALL) {
            filter = MesFilter.ALL
            pendingScrollDate = targetDate
        } else {
            val targetIdx = sectionIndexByDate[targetDate] ?: sectionIndexByDate["day-$targetDate"]
            if (targetIdx != null) {
                highlightedDayDate = targetDate
                scope.launch { listState.animateScrollToItem(targetIdx) }
            }
        }
    }

    LaunchedEffect(pendingScrollDate, sections) {
        val targetDate = pendingScrollDate ?: return@LaunchedEffect
        val targetIdx = sectionIndexByDate[targetDate] ?: sectionIndexByDate["day-$targetDate"]
        if (targetIdx != null) {
            pendingScrollDate = null
            highlightedDayDate = targetDate
            listState.animateScrollToItem(targetIdx)
        }
    }

    LaunchedEffect(highlightedDayDate) {
        if (highlightedDayDate != null) {
            delay(1_400L)
            highlightedDayDate = null
        }
    }

    // Auto-scroll suave a «Hoy» una sola vez si no hay avisos superiores y aún no está visible.
    LaunchedEffect(viewMonthId, activeMonthId, salaryPrompt, suggestClose, sections) {
        if (viewMonthId == activeMonthId &&
            salaryPrompt == null &&
            !suggestClose &&
            didAutoScrollTodayFor != viewMonthId &&
            sections.isNotEmpty()
        ) {
            val todayIdx = sectionIndexByDate["day-$today"] ?: return@LaunchedEffect
            val alreadyVisible = listState.layoutInfo.visibleItemsInfo.any { it.index == todayIdx }
            didAutoScrollTodayFor = viewMonthId
            if (!alreadyVisible) {
                listState.animateScrollToItem(todayIdx)
            }
        }
    }

    val paidRatio = remember(plan) {
        if (plan.plannedExpensesTotal > 0.0) {
            (plan.paidExpensesTotal / plan.plannedExpensesTotal).toFloat().coerceIn(0f, 1f)
        } else if (plan.plannedExpenseCount > 0) {
            (plan.paidExpenseCount.toFloat() / plan.plannedExpenseCount.toFloat()).coerceIn(0f, 1f)
        } else {
            1f
        }
    }
    val edgeGuardPx = with(density) { 24.dp.toPx() }
    val monthSwipeThresholdPx = with(density) { 64.dp.toPx() }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 104.dp),
    ) {
        // Barra de mes con gesto horizontal (solo en cabecera superior, respetando el borde de Predictive Back).
        item("month-nav") {
            var dragAcc by remember { mutableFloatStateOf(0f) }
            var dragAllowed by remember { mutableStateOf(false) }
            Column(
                modifier = Modifier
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
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = { onStepMonth(-1) }, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Filled.ChevronLeft, contentDescription = "Mes anterior", tint = palette.textPrimary)
                    }
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.weight(1f),
                    ) {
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
                if (viewMonthId != activeMonthId) {
                    TextButton(
                        onClick = onResetToActiveMonth,
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .heightIn(min = 34.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                    ) {
                        Text(
                            "Volver a ${formatMonthTitle(activeMonthId).substringBefore(" ").lowercase()}",
                            style = MaterialTheme.typography.labelMedium,
                            color = palette.accentText,
                        )
                    }
                } else if (activeMonthId != calendarMonthId) {
                    TextButton(
                        onClick = { onReopenMonth(calendarMonthId) },
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .heightIn(min = 34.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                    ) {
                        Text(
                            "Reabrir ${formatMonthTitle(calendarMonthId).substringBefore(" ").lowercase()}",
                            style = MaterialTheme.typography.labelMedium,
                            color = palette.textSecondary,
                        )
                    }
                }
            }
        }

        // Bloque dual compacto: «Te queda por pagar» | «Te sobra este mes» (sin caja exterior).
        item("hero") {
            val isDeficit = plan.rawFreeAccordingToPlan < 0.0
            val stackHero = density.fontScale >= 1.3f
            var dragAcc by remember { mutableFloatStateOf(0f) }
            var dragAllowed by remember { mutableStateOf(false) }

            Column(
                modifier = Modifier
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
                    }
                    .padding(horizontal = 20.dp, vertical = 2.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (stackHero) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Column {
                            Text(
                                text = if (pendingSummary.count == 0) "Todo pagado este mes" else "Te queda por pagar",
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.textSecondary,
                            )
                            AnimatedMoneyText(
                                amount = pendingSummary.total,
                                style = MonoDualHeroStyle,
                                color = if (pendingSummary.total > 0.0) palette.textPrimary else palette.statusPaid,
                            )
                        }
                        InstrumentDivider(subtle = true)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clickable(onClick = onOpenBalanceSheet),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (isDeficit) "Déficit del mes" else "Te sobra este mes",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = palette.textSecondary,
                                )
                                AnimatedMoneyText(
                                    amount = plan.rawFreeAccordingToPlan,
                                    style = MonoDualHeroStyle,
                                    color = if (isDeficit) palette.statusError else palette.statusPaid,
                                    signed = isDeficit,
                                )
                            }
                            Icon(Icons.Filled.ChevronRight, contentDescription = "Ver balance", tint = palette.textMuted, modifier = Modifier.size(18.dp))
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = if (pendingSummary.count == 0) "Todo pagado" else "Te queda por pagar",
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            AnimatedMoneyText(
                                amount = pendingSummary.total,
                                style = MonoDualHeroStyle,
                                color = if (pendingSummary.total > 0.0) palette.textPrimary else palette.statusPaid,
                            )
                        }

                        Box(
                            modifier = Modifier
                                .width(0.5.dp)
                                .height(42.dp)
                                .background(palette.borderHairline.copy(alpha = 0.65f)),
                        )

                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 52.dp)
                                .clickable(onClick = onOpenBalanceSheet)
                                .padding(start = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    text = if (isDeficit) "Déficit" else "Te sobra",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = palette.textSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                AnimatedMoneyText(
                                    amount = plan.rawFreeAccordingToPlan,
                                    style = MonoDualHeroStyle,
                                    color = if (isDeficit) palette.statusError else palette.statusPaid,
                                    signed = isDeficit,
                                )
                            }
                            Icon(
                                Icons.Filled.ChevronRight,
                                contentDescription = "Ver detalle del balance",
                                tint = palette.textMuted,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }

                // Barra de avance del mes (3 dp, mate).
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(palette.surfaceVariant),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(paidRatio)
                            .fillMaxHeight()
                            .background(if (paidRatio >= 1f) palette.statusPaid else palette.accent),
                    )
                }

                val pct = (paidRatio * 100f).roundToInt()
                val telemetry =
                    if (pendingSummary.overdueCarryOverCount > 0) {
                        "${MoneyMath.formatEur(pendingSummary.monthTotal)} mes · ${MoneyMath.formatEur(pendingSummary.overdueCarryOverTotal)} atrasado (${pendingSummary.overdueCarryOverCount})"
                    } else {
                        "$pct % pagado · ${plan.paidExpenseCount}/${plan.plannedExpenseCount} (${MoneyMath.formatEur(plan.paidExpensesTotal)})"
                    }
                Text(
                    text = telemetry,
                    style = MonoCaptionStyle,
                    color = if (pendingSummary.overdueCarryOverCount > 0) palette.statusWarning else palette.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )

                // Una sola línea contextual: cobertura si el saldo es reciente (≤ 14 días) o previsión hasta nómina.
                val freshBalance =
                    if (viewMonthId == activeMonthId) {
                        latestBalance?.takeIf { (balDate, _) -> Calendar.daysBetween(balDate, today) in 0..14 }
                    } else {
                        null
                    }
                if (freshBalance != null) {
                    val (balDate, checkin) = freshBalance
                    val diff = MoneyMath.roundCents(checkin.amount - pendingSummary.total)
                    val covers = diff >= 0.0
                    Text(
                        text = if (covers) {
                            "Saldo ${formatShortDate(balDate)} (${MoneyMath.formatEur(checkin.amount)}) cubre (+${MoneyMath.formatEur(diff)})"
                        } else {
                            "Saldo ${formatShortDate(balDate)} (${MoneyMath.formatEur(checkin.amount)}) · faltan ${MoneyMath.formatEur(-diff)}"
                        },
                        style = MonoCaptionStyle,
                        color = if (covers) palette.statusPaid else palette.statusError,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                } else if (paydayOutlook != null) {
                    Text(
                        text = "Hasta nómina (${formatShortDate(paydayOutlook.payday)}): ${MoneyMath.formatEur(paydayOutlook.total)}",
                        style = MonoCaptionStyle,
                        color = palette.textMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        // Pieza firma interactiva: Regla del ciclo conectada con la lista.
        item("ruler") {
            CycleRuler(
                range = range,
                occurrences = monthOccs,
                today = today,
                onSelectDay = { date, _ -> scrollToDate(date) },
                onInspectCaptionClick = { date, items ->
                    if (items.size == 1) onOpenOccurrence(items.first()) else scrollToDate(date)
                },
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
            )
        }

        // Aviso de nómina (banda plana con acento lateral de 3 dp, sin caja con borde).
        if (salaryPrompt != null) {
            item("salary-prompt") {
                CalloutBand(
                    accentColor = palette.accent,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("¿Has cobrado la nómina?", style = MaterialTheme.typography.titleSmall, color = palette.textPrimary)
                        Text("Previsto: ${MoneyMath.formatEur(salaryPrompt.expectedAmount)}", style = MonoCaptionStyle, color = palette.textSecondary)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = { onConfirmSalary(salaryPrompt.monthId, salaryPrompt.expectedAmount, today) },
                                colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = palette.onAccent),
                                shape = RoundedCornerShape(palette.radiusBase),
                                modifier = Modifier.heightIn(min = 44.dp),
                            ) { Text("Sí, cobrada") }
                            TextButton(
                                onClick = { onDismissSalaryPrompt(salaryPrompt.monthId) },
                                modifier = Modifier.heightIn(min = 44.dp),
                            ) { Text("Ahora no", color = palette.textMuted) }
                        }
                    }
                }
            }
        }

        // Banner de cierre de mes (banda plana con acento lateral).
        if (suggestClose) {
            item("close-banner") {
                CalloutBand(
                    accentColor = palette.statusWarning,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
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

        // Selector de filtros compacto y sin bordes.
        item("filters") {
            SegmentedControl(
                options = listOf(
                    MesFilter.PENDING to "Pendientes",
                    MesFilter.ALL to "Todos",
                    MesFilter.PAID to "Pagados",
                ),
                selected = filter,
                onSelect = { filter = it },
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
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
            val useRail = true
            sections.forEach { section ->
                val isHighlighted = highlightedDayDate != null && highlightedDayDate == section.anchorDate && section.kind != TimelineSectionKind.CARRY_OVER
                item(key = "hdr-${section.id}") {
                    TimelineDayHeader(
                        section = section,
                        highlighted = isHighlighted,
                        showRail = useRail,
                    )
                }
                itemsIndexed(section.items, key = { _, it -> "${section.id}-${it.id}" }) { idx, occ ->
                    val cat = categoriesById[occ.template.categoryId]
                    val reminderOn = occ.template.reminder?.enabled ?: globalRemindersEnabled
                    val railColor = when (section.kind) {
                        TimelineSectionKind.CARRY_OVER, TimelineSectionKind.OVERDUE -> palette.statusWarning.copy(alpha = 0.55f)
                        TimelineSectionKind.TODAY -> palette.accent.copy(alpha = 0.65f)
                        TimelineSectionKind.PAID -> palette.statusPaid.copy(alpha = 0.45f)
                        TimelineSectionKind.FUTURE -> palette.borderHairline
                    }
                    SwipeableExpenseRow(
                        occurrence = occ,
                        categoryName = cat?.name ?: "General",
                        categoryTone = cat?.tone ?: CategoryTone.SLATE,
                        categoryIcon = cat?.icon,
                        hasActiveReminder = reminderOn,
                        showTimelineRail = useRail,
                        railColor = railColor,
                        showDateInSubtitle = section.kind == TimelineSectionKind.CARRY_OVER,
                        showBottomDivider = idx < section.items.lastIndex,
                        today = today,
                        onOpen = { onOpenOccurrence(occ) },
                        onTogglePaid = { onTogglePaid(occ) },
                    )
                }
            }

            if (filteredOccurrences.isEmpty()) {
                item("empty-filter") {
                    Text(
                        text = when (filter) {
                            MesFilter.PENDING -> "No quedan recibos pendientes."
                            MesFilter.PAID -> "Todavía no hay recibos pagados este mes."
                            MesFilter.ALL -> "Sin recibos en este periodo."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.textMuted,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
                    )
                }
            }

            // Bloque plegable «Saltados (n)»: un único filete sutil arriba para cerrar el eje temporal.
            if (skipped.isNotEmpty()) {
                item("skipped-section") {
                    Column(modifier = Modifier.padding(top = 16.dp)) {
                        InstrumentDivider(subtle = true, modifier = Modifier.padding(horizontal = 20.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clickable { showSkipped = !showSkipped }
                                .padding(horizontal = 20.dp),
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
                                skipped.forEachIndexed { idx, occ ->
                                    if (idx > 0) {
                                        InstrumentDivider(subtle = true, modifier = Modifier.padding(horizontal = 20.dp))
                                    }
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 20.dp, vertical = 8.dp),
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
                                        ) { Text("Restaurar", color = palette.accentText) }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Vista previa del mes siguiente (NextMonthPreview): bloque tonal plano sin bordes ni divisores.
            if (nextMonthOccs.isNotEmpty()) {
                item("next-month-preview") {
                    val nextTotal = remember(nextMonthOccs) { MoneyMath.roundCents(nextMonthOccs.sumOf { it.template.amount }) }
                    val nextMonthName = formatMonthTitle(nextMonthId).substringBefore(" ").lowercase()
                    val names = nextMonthOccs.take(3).joinToString(", ") { it.template.name }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp)
                            .clip(RoundedCornerShape(palette.radiusBase))
                            .background(palette.surfaceVariant)
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "Llega en $nextMonthName (${nextMonthOccs.size})",
                                style = MaterialTheme.typography.labelLarge,
                                color = palette.textSecondary,
                            )
                            Text(
                                text = MoneyMath.formatEur(nextTotal),
                                style = MonoBodyStyle,
                                color = palette.textPrimary,
                            )
                        }
                        Text(
                            text = names,
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.textMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Button(
                            onClick = { onStepMonth(1) },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (palette.isLight) palette.surface else palette.surfaceHover,
                                contentColor = palette.textPrimary,
                            ),
                            shape = RoundedCornerShape(palette.radiusBase),
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Text("Ver $nextMonthName")
                            Spacer(Modifier.width(6.dp))
                            Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }

            // Enlace manual para cerrar el mes, respirando sobre el fondo sin divisor.
            if (viewMonthId == activeMonthId && !BudgetMonth.isMonthClosed(store.finance.monthClosures, viewMonthId)) {
                item("manual-close") {
                    Spacer(Modifier.height(4.dp))
                    TextButton(
                        onClick = onOpenCloseSheet,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp)
                            .heightIn(min = 48.dp),
                    ) {
                        Text("Cerrar ${formatMonthTitle(viewMonthId)}", color = palette.textMuted)
                    }
                }
            }
        }
    }
}

@Composable
private fun TimelineDayHeader(
    section: TimelineSection,
    highlighted: Boolean,
    showRail: Boolean,
) {
    val palette = LocalInstrumentPalette.current
    val bgColor by animateColorAsState(
        targetValue = if (highlighted) palette.surfaceVariant else Color.Transparent,
        label = "timelineHighlight",
    )
    val dotColor = when (section.kind) {
        TimelineSectionKind.CARRY_OVER, TimelineSectionKind.OVERDUE -> palette.statusWarning
        TimelineSectionKind.TODAY -> palette.accent
        TimelineSectionKind.PAID -> palette.statusPaid
        TimelineSectionKind.FUTURE -> palette.borderControl
    }
    val titleColor = when (section.kind) {
        TimelineSectionKind.CARRY_OVER, TimelineSectionKind.OVERDUE -> palette.statusWarning
        TimelineSectionKind.TODAY -> palette.accentText
        TimelineSectionKind.PAID -> palette.statusPaid
        TimelineSectionKind.FUTURE -> palette.textSecondary
    }
    val railColor = when (section.kind) {
        TimelineSectionKind.CARRY_OVER, TimelineSectionKind.OVERDUE -> palette.statusWarning.copy(alpha = 0.55f)
        TimelineSectionKind.TODAY -> palette.accent.copy(alpha = 0.65f)
        TimelineSectionKind.PAID -> palette.statusPaid.copy(alpha = 0.45f)
        TimelineSectionKind.FUTURE -> palette.borderHairline
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(bgColor)
            .then(
                if (showRail) {
                    Modifier.drawBehind {
                        val railX = 16.dp.toPx()
                        if (section.items.isNotEmpty() || section.isTodayAnchor) {
                            drawLine(
                                color = railColor,
                                start = Offset(railX, if (section.kind == TimelineSectionKind.CARRY_OVER) size.height / 2f else 0f),
                                end = Offset(railX, size.height),
                                strokeWidth = 1.dp.toPx(),
                            )
                        }
                    }
                } else {
                    Modifier
                },
            )
            .padding(start = 12.dp, end = 16.dp, top = 14.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(if (section.isTodayAnchor) 9.dp else 7.dp)
                .clip(CircleShape)
                .background(dotColor),
        )
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = section.title,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = if (section.isTodayAnchor) FontWeight.SemiBold else FontWeight.Medium,
                    color = titleColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (section.isTodayAnchor && section.items.isEmpty()) {
                    HorizontalDivider(
                        thickness = 0.5.dp,
                        color = palette.accent.copy(alpha = 0.45f),
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            if (!section.subtitle.isNullOrBlank()) {
                Text(
                    text = section.subtitle!!,
                    style = MonoCaptionStyle,
                    color = palette.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (section.showSubtotal) {
            Spacer(Modifier.width(8.dp))
            Text(
                text = MoneyMath.formatEur(section.total),
                style = MonoCaptionStyle,
                color = if (section.kind == TimelineSectionKind.CARRY_OVER || section.kind == TimelineSectionKind.OVERDUE) {
                    palette.statusWarning
                } else {
                    palette.textSecondary
                },
            )
        }
    }
}

@Composable
private fun CalloutBand(
    accentColor: Color,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val palette = LocalInstrumentPalette.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(palette.radiusSmall))
            .background(palette.surfaceVariant),
    ) {
        Box(
            modifier = Modifier
                .width(3.dp)
                .heightIn(min = 56.dp)
                .background(accentColor),
        )
        Box(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            content()
        }
    }
}
