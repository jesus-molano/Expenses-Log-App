package dev.jesusmolano.expenselog.feature.mes

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Settings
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.jesusmolano.expenselog.BuildConfig
import dev.jesusmolano.expenselog.core.domain.BudgetCycle
import dev.jesusmolano.expenselog.core.domain.BudgetCycles
import dev.jesusmolano.expenselog.core.domain.BudgetMonth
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
import dev.jesusmolano.expenselog.ui.components.InstrumentDivider
import dev.jesusmolano.expenselog.ui.components.MonthNavigatorHeader
import dev.jesusmolano.expenselog.ui.components.SegmentedControl
import dev.jesusmolano.expenselog.ui.components.SwipeableExpenseRow
import dev.jesusmolano.expenselog.ui.components.formatMonthTitle
import dev.jesusmolano.expenselog.ui.components.formatShortDate
import dev.jesusmolano.expenselog.ui.theme.InstrumentHaptics
import dev.jesusmolano.expenselog.ui.theme.InstrumentMotion
import dev.jesusmolano.expenselog.ui.theme.InstrumentPalette
import dev.jesusmolano.expenselog.ui.theme.LocalAnimationsOn
import dev.jesusmolano.expenselog.ui.theme.LocalInstrumentPalette
import dev.jesusmolano.expenselog.ui.theme.MonoBodyStyle
import dev.jesusmolano.expenselog.ui.theme.MonoCaptionStyle
import dev.jesusmolano.expenselog.ui.theme.MonoDualHeroStyle
import dev.jesusmolano.expenselog.ui.theme.MonoMediumStyle
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.util.Locale

enum class MesFilter { PENDING, ALL, PAID }

internal fun buildMesSettlingSections(
    filter: MesFilter,
    carryOver: List<ExpenseOccurrence>,
    monthOccs: List<ExpenseOccurrence>,
    settlingPriorStatus: Map<String, OccurrenceStatus>,
    today: String,
    monthId: String,
    cycle: BudgetCycle,
): Pair<List<ExpenseOccurrence>, List<TimelineSection>> {
    val filtered = when (filter) {
        MesFilter.PENDING -> (carryOver + monthOccs).filter {
            it.status == OccurrenceStatus.DUE || (it.status == OccurrenceStatus.PAID && it.id in settlingPriorStatus)
        }

        MesFilter.PAID -> monthOccs.filter {
            it.status == OccurrenceStatus.PAID || (it.status == OccurrenceStatus.DUE && it.id in settlingPriorStatus)
        }

        MesFilter.ALL -> (carryOver + monthOccs).filter { it.status != OccurrenceStatus.SKIPPED }
    }.distinctBy { it.id }

    // Mantiene las filas en su sección previa durante los 360 ms de asentamiento (p. ej. atrasados).
    val groupedOccurrences = if (settlingPriorStatus.isEmpty()) {
        filtered
    } else {
        filtered.map { occ ->
            val prior = settlingPriorStatus[occ.id]
            if (prior != null && prior != occ.status) occ.copy(status = prior) else occ
        }
    }

    val sections = Timeline.buildSections(
        occurrences = groupedOccurrences,
        today = today,
        monthId = monthId,
        cycle = cycle,
        includeTodayPlaceholder = filter != MesFilter.PAID,
        language = AppLanguage.ES,
    )
    return filtered to sections
}

private val ES_LOCALE: Locale = Locale.forLanguageTag("es-ES")

/**
 * Pantalla principal **Mes** centrada en el eje temporal cronológico:
 * - Cabecera flotante compacta que se oculta al bajar y reaparece al subir (`FloatingChromeState`),
 *   con «Pendiente · <mes>», «Te sobra», alerta opcional de atrasos y acceso a Ajustes.
 * - Navegador de mes, avisos contextuales y selector `Pendientes | Todos | Pagados` sin gráficos intermedios.
 * - Timeline con espina continua fija, marcador «Hoy» inequívoco, tarjetas mate y `NextMonthPreview`.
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
    onOpenSettings: () -> Unit,
    onAddFirstExpense: () -> Unit,
) {
    val palette = LocalInstrumentPalette.current
    val density = LocalDensity.current
    val view = LocalView.current
    val animationsOn = LocalAnimationsOn.current
    val scope = rememberCoroutineScope()

    var filterName by rememberSaveable { mutableStateOf(MesFilter.PENDING.name) }
    val filter = remember(filterName) {
        MesFilter.entries.firstOrNull { it.name == filterName } ?: MesFilter.PENDING
    }
    var showSkipped by remember { mutableStateOf(false) }
    var didAutoScrollTodayFor by rememberSaveable { mutableStateOf<String?>(null) }
    var lastScrolledMonthId by rememberSaveable { mutableStateOf(viewMonthId) }
    val settlingPriorStatus = remember { mutableStateMapOf<String, OccurrenceStatus>() }
    val settleJobs = remember { mutableMapOf<String, Job>() }

    DisposableEffect(Unit) {
        onDispose {
            settleJobs.values.forEach { it.cancel() }
            settleJobs.clear()
        }
    }

    LaunchedEffect(filter) {
        settleJobs.values.forEach { it.cancel() }
        settleJobs.clear()
        settlingPriorStatus.clear()
    }

    val handleTogglePaid: (ExpenseOccurrence) -> Unit = { occ ->
        if (filter != MesFilter.ALL && animationsOn) {
            if (occ.id in settlingPriorStatus) {
                settleJobs.remove(occ.id)?.cancel()
                settlingPriorStatus.remove(occ.id)
                onTogglePaid(occ)
            } else {
                settlingPriorStatus[occ.id] = occ.status
                // Persiste de inmediato y deja 360 ms para ver dibujarse el check y asentarse la fila.
                onTogglePaid(occ)
                settleJobs[occ.id] = scope.launch {
                    delay(360L)
                    settlingPriorStatus.remove(occ.id)
                    settleJobs.remove(occ.id)
                }
            }
        } else {
            onTogglePaid(occ)
        }
    }

    val statusBarTopPx = with(density) { WindowInsets.statusBars.asPaddingValues().calculateTopPadding().roundToPx() }
    val defaultHeaderHeightPx = with(density) { 86.dp.roundToPx() } + statusBarTopPx
    var headerHeightPx by remember { mutableIntStateOf(defaultHeaderHeightPx) }
    val headerHeightDp = with(density) { headerHeightPx.toDp() }
    val topPinPx = with(density) { 16.dp.toPx() }
    val hideThresholdPx = with(density) { 32.dp.toPx() }
    val showThresholdPx = with(density) { 14.dp.toPx() }
    val edgeGuardPx = with(density) { 24.dp.toPx() }
    val monthSwipeThresholdPx = with(density) { 64.dp.toPx() }

    val isAtTop by remember(listState, topPinPx) {
        derivedStateOf {
            listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset <= topPinPx
        }
    }
    var chromeState by remember { mutableStateOf(FloatingChromeState()) }

    LaunchedEffect(isAtTop) {
        if (isAtTop) chromeState = chromeState.show()
    }
    LaunchedEffect(viewMonthId) {
        chromeState = chromeState.show()
        if (lastScrolledMonthId != viewMonthId) {
            lastScrolledMonthId = viewMonthId
            listState.scrollToItem(0)
        }
    }

    val chromeNestedScroll = remember(hideThresholdPx, showThresholdPx) {
        object : NestedScrollConnection {
            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                // Solo reacciona al gesto del usuario para ignorar el auto-scroll inicial a «Hoy».
                if (source == NestedScrollSource.UserInput && consumed.y != 0f) {
                    chromeState = reduceFloatingChrome(
                        state = chromeState,
                        scrollDownDeltaPx = -consumed.y,
                        atTop = isAtTop,
                        hideThresholdPx = hideThresholdPx,
                        showThresholdPx = showThresholdPx,
                    )
                }
                return Offset.Zero
            }
        }
    }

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
    val closeStatus = remember(monthOccs, viewMonthId, cycle) {
        BudgetMonth.monthCloseStatus(monthOccs, viewMonthId, cycle)
    }
    val salaryPrompt = remember(store.finance, today, viewMonthId, activeMonthId, dismissedSalaryPrompt) {
        val p = BudgetMonth.salaryPromptFor(store.finance, today)
        if (p != null && p.monthId != dismissedSalaryPrompt && (viewMonthId == activeMonthId || viewMonthId == p.monthId)) p else null
    }

    val settlingSnapshot = settlingPriorStatus.toMap()
    val realOccurrenceById = remember(carryOver, monthOccs) {
        (carryOver + monthOccs).associateBy { it.id }
    }
    val (filteredOccurrences, sections) = remember(filter, carryOver, monthOccs, settlingSnapshot, today, viewMonthId, cycle) {
        buildMesSettlingSections(
            filter = filter,
            carryOver = carryOver,
            monthOccs = monthOccs,
            settlingPriorStatus = settlingSnapshot,
            today = today,
            monthId = viewMonthId,
            cycle = cycle,
        )
    }

    val suggestClose = viewMonthId == activeMonthId &&
        dismissedCloseMonth != viewMonthId &&
        !BudgetMonth.isMonthClosed(store.finance.monthClosures, viewMonthId) &&
        (
            BudgetMonth.shouldSuggestAdvance(closeStatus, today, BudgetCycles.configuredPayday(store.finance, viewMonthId), cycle) ||
                BudgetMonth.shouldSuggestCloseWithLeftovers(closeStatus, today, BudgetCycles.configuredPayday(store.finance, viewMonthId), cycle)
            )

    val todaySectionIndex = remember(sections, salaryPrompt, suggestClose) {
        var idx = 0
        idx += 1 // month-nav
        if (salaryPrompt != null) idx += 1
        if (suggestClose) idx += 1
        idx += 1 // filters
        for (section in sections) {
            if (section.isTodayAnchor) return@remember idx
            idx += 1 + section.items.size
        }
        null
    }

    // Auto-scroll suave a «Hoy» una sola vez si no hay avisos superiores y aún no está visible.
    LaunchedEffect(viewMonthId, activeMonthId, salaryPrompt, suggestClose, todaySectionIndex) {
        if (viewMonthId == activeMonthId &&
            salaryPrompt == null &&
            !suggestClose &&
            didAutoScrollTodayFor != viewMonthId &&
            todaySectionIndex != null
        ) {
            val alreadyVisible = listState.layoutInfo.visibleItemsInfo.any { it.index == todaySectionIndex }
            didAutoScrollTodayFor = viewMonthId
            if (!alreadyVisible) {
                listState.animateScrollToItem(todaySectionIndex)
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .semantics {
                    isTraversalGroup = true
                    traversalIndex = 0f
                }
                .nestedScroll(chromeNestedScroll),
            contentPadding = PaddingValues(top = headerHeightDp + 4.dp, bottom = 104.dp),
        ) {
            // Navegador de mes con seguimiento 1:1 del dedo y guardia de borde sobre el `down` inicial.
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
                                modifier = Modifier
                                    .align(Alignment.CenterHorizontally)
                                    .heightIn(min = 34.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                            ) {
                                Text(
                                    "Volver a ${formatMonthTitle(activeMonthId).substringBefore(" ").lowercase(ES_LOCALE)}",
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
                                    "Reabrir ${formatMonthTitle(calendarMonthId).substringBefore(" ").lowercase(ES_LOCALE)}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = palette.textSecondary,
                                )
                            }
                        }
                    },
                )
            }

            // Aviso de nómina (banda plana con acento lateral de 3 dp, sin caja con borde).
            if (salaryPrompt != null) {
                item("salary-prompt") {
                    CalloutBand(
                        accentColor = palette.accent,
                        modifier = Modifier
                            .animateItem(
                                fadeInSpec = InstrumentMotion.itemFadeIn(animationsOn),
                                placementSpec = InstrumentMotion.itemPlacement(animationsOn),
                                fadeOutSpec = InstrumentMotion.itemFadeOut(animationsOn),
                            )
                            .padding(horizontal = 16.dp, vertical = 4.dp),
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
                        modifier = Modifier
                            .animateItem(
                                fadeInSpec = InstrumentMotion.itemFadeIn(animationsOn),
                                placementSpec = InstrumentMotion.itemPlacement(animationsOn),
                                fadeOutSpec = InstrumentMotion.itemFadeOut(animationsOn),
                            )
                            .padding(horizontal = 16.dp, vertical = 4.dp),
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

            // Selector de filtros compacto inmediatamente encima del timeline.
            item("filters") {
                SegmentedControl(
                    options = listOf(
                        MesFilter.PENDING to "Pendientes",
                        MesFilter.ALL to "Todos",
                        MesFilter.PAID to "Pagados",
                    ),
                    selected = filter,
                    onSelect = { filterName = it.name },
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 6.dp),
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
                sections.forEachIndexed { sectionIdx, section ->
                    val isFirstSection = sectionIdx == 0
                    val isLastSection = sectionIdx == sections.lastIndex
                    val sectionShiftedDate = section.items
                        .firstOrNull { it.status == OccurrenceStatus.DUE && it.estimatedChargeDate != it.dueDate }
                        ?.estimatedChargeDate
                    val railColor = section.kind.railColor(palette)

                    item(key = "hdr-${section.id}") {
                        TimelineDayHeader(
                            section = section,
                            isFirstSection = isFirstSection,
                            isLastSection = isLastSection,
                            modifier = Modifier.animateItem(
                                fadeInSpec = InstrumentMotion.itemFadeIn(animationsOn),
                                placementSpec = InstrumentMotion.itemPlacement(animationsOn),
                                fadeOutSpec = InstrumentMotion.itemFadeOut(animationsOn),
                            ),
                        )
                    }
                    itemsIndexed(section.items, key = { _, it -> "${section.id}-${it.id}" }) { idx, occ ->
                        val displayOcc = realOccurrenceById[occ.id] ?: occ
                        val cat = categoriesById[displayOcc.template.categoryId]
                        val reminderOn = displayOcc.template.reminder?.enabled ?: globalRemindersEnabled
                        val isLastInSection = idx == section.items.lastIndex
                        SwipeableExpenseRow(
                            occurrence = displayOcc,
                            categoryName = cat?.name ?: "General",
                            categoryTone = cat?.tone ?: CategoryTone.SLATE,
                            categoryIcon = cat?.icon,
                            hasActiveReminder = reminderOn,
                            showTimelineRail = true,
                            railColor = railColor,
                            connectBottomRail = !(isLastSection && isLastInSection),
                            isLastInSection = isLastInSection,
                            showDateInSubtitle = section.kind == TimelineSectionKind.CARRY_OVER,
                            showShiftedChargeInRow =
                            section.kind != TimelineSectionKind.CARRY_OVER && displayOcc.estimatedChargeDate != sectionShiftedDate,
                            today = today,
                            onOpen = { onOpenOccurrence(displayOcc) },
                            onTogglePaid = { handleTogglePaid(displayOcc) },
                            modifier = Modifier.animateItem(
                                fadeInSpec = InstrumentMotion.itemFadeIn(animationsOn),
                                placementSpec = InstrumentMotion.itemPlacement(animationsOn),
                                fadeOutSpec = InstrumentMotion.itemFadeOut(animationsOn),
                            ),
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
                        val chevronRotation by animateFloatAsState(
                            targetValue = if (showSkipped) 180f else 0f,
                            animationSpec = InstrumentMotion.maybeSnap(animationsOn, InstrumentMotion.springSnappy()),
                            label = "skippedChevron",
                        )
                        Column(
                            modifier = Modifier
                                .animateItem(
                                    fadeInSpec = InstrumentMotion.itemFadeIn(animationsOn),
                                    placementSpec = InstrumentMotion.itemPlacement(animationsOn),
                                    fadeOutSpec = InstrumentMotion.itemFadeOut(animationsOn),
                                )
                                .padding(top = 16.dp),
                        ) {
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
                                    imageVector = Icons.Filled.ExpandMore,
                                    contentDescription = null,
                                    tint = palette.textMuted,
                                    modifier = Modifier.graphicsLayer { rotationZ = chevronRotation },
                                )
                            }
                            AnimatedVisibility(
                                visible = showSkipped,
                                enter = InstrumentMotion.expandEnter(animationsOn),
                                exit = InstrumentMotion.collapseExit(animationsOn),
                            ) {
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
                        val nextMonthName = formatMonthTitle(nextMonthId).substringBefore(" ").lowercase(ES_LOCALE)
                        val names = nextMonthOccs.take(3).joinToString(", ") { it.template.name }
                        Column(
                            modifier = Modifier
                                .animateItem(
                                    fadeInSpec = InstrumentMotion.itemFadeIn(animationsOn),
                                    placementSpec = InstrumentMotion.itemPlacement(animationsOn),
                                    fadeOutSpec = InstrumentMotion.itemFadeOut(animationsOn),
                                )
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

        // Franja opaca tras la barra de estado y degradado inferior para evitar texto asomando al hacer scroll.
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth(),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(palette.bg)
                    .statusBarsPadding(),
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(14.dp)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(palette.bg, Color.Transparent),
                        ),
                    ),
            )
        }

        AnimatedVisibility(
            visible = chromeState.visible,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .semantics {
                    isTraversalGroup = true
                    traversalIndex = -1f
                },
            enter = if (animationsOn) {
                slideInVertically(InstrumentMotion.springSpatial()) { -it } + fadeIn(InstrumentMotion.fast())
            } else {
                EnterTransition.None
            },
            exit = if (animationsOn) {
                slideOutVertically(InstrumentMotion.springSpatial()) { -it } + fadeOut(InstrumentMotion.exit())
            } else {
                ExitTransition.None
            },
        ) {
            MesFloatingHeader(
                viewMonthId = viewMonthId,
                pendingCount = pendingSummary.count,
                pendingTotal = pendingSummary.total,
                overdueCarryOverCount = pendingSummary.overdueCarryOverCount,
                overdueCarryOverTotal = pendingSummary.overdueCarryOverTotal,
                freeAmount = plan.rawFreeAccordingToPlan,
                edgeGuardPx = edgeGuardPx,
                monthSwipeThresholdPx = monthSwipeThresholdPx,
                onStepMonth = onStepMonth,
                onVerticalDrag = { delta -> listState.dispatchRawDelta(-delta) },
                onOpenBalanceSheet = onOpenBalanceSheet,
                onOpenSettings = onOpenSettings,
                onHeightMeasured = { measuredPx ->
                    if (measuredPx > 0) headerHeightPx = measuredPx
                },
            )
        }
    }
}

@Composable
private fun MesFloatingHeader(
    viewMonthId: String,
    pendingCount: Int,
    pendingTotal: Double,
    overdueCarryOverCount: Int,
    overdueCarryOverTotal: Double,
    freeAmount: Double,
    edgeGuardPx: Float,
    monthSwipeThresholdPx: Float,
    onStepMonth: (Int) -> Unit,
    onVerticalDrag: (Float) -> Unit,
    onOpenBalanceSheet: () -> Unit,
    onOpenSettings: () -> Unit,
    onHeightMeasured: (Int) -> Unit,
) {
    val palette = LocalInstrumentPalette.current
    val density = LocalDensity.current
    val view = LocalView.current
    val isDeficit = freeAmount < 0.0
    val monthName = formatMonthTitle(viewMonthId).substringBefore(" ")
    val pendingLabel = if (pendingCount == 0) "Todo pagado · $monthName" else "Pendiente · $monthName"
    val totalChars = MoneyMath.formatEur(pendingTotal).length + MoneyMath.formatEur(freeAmount, signed = isDeficit).length
    val minSideBySideWidth = (totalChars * 11 + 140).dp * density.fontScale

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .onSizeChanged { onHeightMeasured(it.height) }
            .background(
                Brush.verticalGradient(
                    0f to palette.bg,
                    0.78f to palette.bg.copy(alpha = 0.94f),
                    1f to Color.Transparent,
                ),
            )
            .statusBarsPadding()
            .padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                // Reenvía el arrastre vertical a la LazyColumn para que hacer scroll sobre la cabecera no se bloquee.
                .draggable(
                    orientation = Orientation.Vertical,
                    state = rememberDraggableState { onVerticalDrag(it) },
                )
                .pointerInput(viewMonthId) {
                    detectMonthSwipe(edgeGuardPx, monthSwipeThresholdPx) { delta ->
                        InstrumentHaptics.step(view)
                        onStepMonth(delta)
                    }
                },
            shape = RoundedCornerShape(palette.radiusBase + 4.dp),
            color = if (palette.isLight) palette.surface else palette.surfaceVariant,
            border = BorderStroke(0.75.dp, palette.borderHairline.copy(alpha = 0.85f)),
            shadowElevation = if (palette.isLight) 3.dp else 6.dp,
        ) {
            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val stackHero = maxWidth < minSideBySideWidth || density.fontScale >= 1.2f
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 14.dp, end = 2.dp, top = 8.dp, bottom = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (stackHero) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = pendingLabel,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = palette.textSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                AnimatedMoneyText(
                                    amount = pendingTotal,
                                    style = MonoDualHeroStyle.copy(
                                        fontSize = 22.sp,
                                        lineHeight = 26.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    ),
                                    color = if (pendingTotal > 0.0) palette.textPrimary else palette.statusPaid,
                                )
                            }
                            IconButton(onClick = onOpenSettings, modifier = Modifier.size(48.dp)) {
                                Icon(
                                    imageVector = Icons.Filled.Settings,
                                    contentDescription = "Ajustes",
                                    tint = palette.textSecondary,
                                )
                            }
                        }
                        InstrumentDivider(subtle = true, modifier = Modifier.padding(end = 12.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clickable(onClick = onOpenBalanceSheet)
                                .padding(end = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (isDeficit) "Déficit del mes" else "Te sobra este mes",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = palette.textMuted,
                                )
                                AnimatedMoneyText(
                                    amount = freeAmount,
                                    style = MonoMediumStyle,
                                    color = if (isDeficit) palette.statusError else palette.statusPaid,
                                    signed = isDeficit,
                                )
                            }
                            Icon(
                                imageVector = Icons.Filled.ChevronRight,
                                contentDescription = "Ver detalle del balance",
                                tint = palette.textMuted,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(
                                modifier = Modifier
                                    .weight(1.12f)
                                    .padding(end = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(1.dp),
                            ) {
                                Text(
                                    text = pendingLabel,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = palette.textSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                AnimatedMoneyText(
                                    amount = pendingTotal,
                                    style = MonoDualHeroStyle.copy(
                                        fontSize = 22.sp,
                                        lineHeight = 26.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    ),
                                    color = if (pendingTotal > 0.0) palette.textPrimary else palette.statusPaid,
                                )
                            }

                            Box(
                                modifier = Modifier
                                    .width(0.5.dp)
                                    .height(34.dp)
                                    .background(palette.borderHairline.copy(alpha = 0.7f)),
                            )

                            Row(
                                modifier = Modifier
                                    .weight(1.02f)
                                    .heightIn(min = 48.dp)
                                    .clickable(onClick = onOpenBalanceSheet)
                                    .padding(start = 10.dp, end = 2.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(1.dp),
                                ) {
                                    Text(
                                        text = if (isDeficit) "Déficit" else "Te sobra",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = palette.textMuted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    AnimatedMoneyText(
                                        amount = freeAmount,
                                        style = MonoMediumStyle.copy(
                                            fontSize = 16.sp,
                                            lineHeight = 22.sp,
                                        ),
                                        color = if (isDeficit) palette.statusError else palette.statusPaid,
                                        signed = isDeficit,
                                    )
                                }
                                Spacer(Modifier.width(4.dp))
                                Icon(
                                    imageVector = Icons.Filled.ChevronRight,
                                    contentDescription = "Ver detalle del balance",
                                    tint = palette.textMuted,
                                    modifier = Modifier.size(16.dp),
                                )
                            }

                            IconButton(onClick = onOpenSettings, modifier = Modifier.size(48.dp)) {
                                Icon(
                                    imageVector = Icons.Filled.Settings,
                                    contentDescription = "Ajustes",
                                    tint = palette.textSecondary,
                                )
                            }
                        }
                    }

                    if (overdueCarryOverCount > 0) {
                        Text(
                            text = "Incluye ${MoneyMath.formatEur(overdueCarryOverTotal)} atrasado ($overdueCarryOverCount)",
                            style = MonoCaptionStyle,
                            color = palette.statusWarning,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(end = 12.dp),
                        )
                    }
                }
            }
        }
    }
}

private suspend fun PointerInputScope.detectMonthSwipe(
    edgeGuardPx: Float,
    thresholdPx: Float,
    onSwipe: (Int) -> Unit,
) {
    var dragAcc = 0f
    var dragAllowed = false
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
                if (dragAcc <= -thresholdPx) {
                    onSwipe(1)
                } else if (dragAcc >= thresholdPx) {
                    onSwipe(-1)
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

private fun TimelineSectionKind.railColor(palette: InstrumentPalette): Color = when (this) {
    TimelineSectionKind.CARRY_OVER, TimelineSectionKind.OVERDUE -> palette.statusWarning.copy(alpha = 0.6f)
    TimelineSectionKind.TODAY -> palette.accent.copy(alpha = 0.75f)
    TimelineSectionKind.PAID -> palette.statusPaid.copy(alpha = 0.45f)
    TimelineSectionKind.FUTURE -> palette.borderHairline
}

@Composable
private fun TimelineDayHeader(
    section: TimelineSection,
    isFirstSection: Boolean,
    isLastSection: Boolean,
    modifier: Modifier = Modifier,
) {
    val palette = LocalInstrumentPalette.current
    val topPad = if (isFirstSection) 8.dp else 18.dp
    val dotColor = when (section.kind) {
        TimelineSectionKind.CARRY_OVER, TimelineSectionKind.OVERDUE -> palette.statusWarning
        TimelineSectionKind.TODAY -> palette.accent
        TimelineSectionKind.PAID -> palette.statusPaid.copy(alpha = 0.85f)
        TimelineSectionKind.FUTURE -> palette.borderControl
    }
    val titleColor = when (section.kind) {
        TimelineSectionKind.CARRY_OVER, TimelineSectionKind.OVERDUE -> palette.statusWarning
        TimelineSectionKind.TODAY -> palette.textPrimary
        TimelineSectionKind.PAID -> palette.textSecondary
        TimelineSectionKind.FUTURE -> palette.textPrimary
    }
    val railColor = section.kind.railColor(palette)
    val strokeDp = if (section.isTodayAnchor) 2.5.dp else 2.dp
    val dotRadiusDp = when (section.kind) {
        TimelineSectionKind.TODAY -> 5.5.dp
        TimelineSectionKind.CARRY_OVER, TimelineSectionKind.OVERDUE -> 4.8.dp
        TimelineSectionKind.PAID -> 4.dp
        TimelineSectionKind.FUTURE -> 4.5.dp
    }
    val showSubtitle = section.kind != TimelineSectionKind.PAID && !section.subtitle.isNullOrBlank()
    val displayTitle = section.title.replaceFirstChar { if (it.isLowerCase()) it.titlecase(ES_LOCALE) else it.toString() }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .drawBehind {
                val railX = 20.dp.toPx()
                val dotY = topPad.toPx() + 11.dp.toPx()
                val strokeW = strokeDp.toPx()
                val dotR = dotRadiusDp.toPx()

                if (!isFirstSection) {
                    drawLine(
                        color = railColor,
                        start = Offset(railX, 0f),
                        end = Offset(railX, dotY),
                        strokeWidth = strokeW,
                    )
                }
                if (section.items.isNotEmpty() || !isLastSection) {
                    drawLine(
                        color = railColor,
                        start = Offset(railX, dotY),
                        end = Offset(railX, size.height),
                        strokeWidth = strokeW,
                    )
                }
                // Recorta el fondo bajo el nodo para que la espina entre con nitidez técnica.
                drawCircle(
                    color = palette.bg,
                    radius = dotR + 2.dp.toPx(),
                    center = Offset(railX, dotY),
                )
                if (section.isTodayAnchor) {
                    drawCircle(
                        color = palette.accent.copy(alpha = 0.22f),
                        radius = 10.dp.toPx(),
                        center = Offset(railX, dotY),
                    )
                }
                drawCircle(
                    color = dotColor,
                    radius = dotR,
                    center = Offset(railX, dotY),
                )
            }
            .padding(start = 38.dp, end = 16.dp, top = topPad, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            if (section.isTodayAnchor) {
                val todayDateText = section.title
                    .substringAfter("·", missingDelimiterValue = "")
                    .trim()
                    .replaceFirstChar { if (it.isLowerCase()) it.titlecase(ES_LOCALE) else it.toString() }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(palette.radiusSmall))
                            .background(palette.accent)
                            .padding(horizontal = 7.dp, vertical = 2.dp),
                    ) {
                        Text(
                            text = "Hoy",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.onAccent,
                        )
                    }
                    if (todayDateText.isNotEmpty()) {
                        Text(
                            text = todayDateText,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = titleColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (section.items.isEmpty()) {
                        HorizontalDivider(
                            thickness = 1.5.dp,
                            color = palette.accent.copy(alpha = 0.5f),
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            } else {
                Text(
                    text = displayTitle,
                    style = if (section.kind == TimelineSectionKind.PAID) {
                        MaterialTheme.typography.titleSmall
                    } else {
                        MaterialTheme.typography.titleMedium
                    },
                    fontWeight = if (section.kind == TimelineSectionKind.PAID) FontWeight.Medium else FontWeight.SemiBold,
                    color = titleColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (showSubtitle) {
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
                style = MonoBodyStyle.copy(fontWeight = FontWeight.SemiBold),
                color = when (section.kind) {
                    TimelineSectionKind.CARRY_OVER, TimelineSectionKind.OVERDUE -> palette.statusWarning
                    TimelineSectionKind.PAID -> palette.textSecondary
                    TimelineSectionKind.TODAY, TimelineSectionKind.FUTURE -> palette.textPrimary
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
