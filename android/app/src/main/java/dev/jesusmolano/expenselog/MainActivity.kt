package dev.jesusmolano.expenselog

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.jesusmolano.expenselog.ai.GeminiNanoCapture
import dev.jesusmolano.expenselog.core.capture.CaptureIntent
import dev.jesusmolano.expenselog.core.commands.SeriesAmountScope
import dev.jesusmolano.expenselog.core.domain.BudgetCycles
import dev.jesusmolano.expenselog.core.domain.BudgetMonth
import dev.jesusmolano.expenselog.core.domain.CatalogSegment
import dev.jesusmolano.expenselog.core.domain.ExpenseCatalogBuilder
import dev.jesusmolano.expenselog.core.domain.Finance
import dev.jesusmolano.expenselog.core.domain.SavingsInsights
import dev.jesusmolano.expenselog.core.domain.SeriesAmountPrompt
import dev.jesusmolano.expenselog.core.domain.SeriesLifecycle
import dev.jesusmolano.expenselog.core.model.AppLanguage
import dev.jesusmolano.expenselog.core.model.ExpenseOccurrence
import dev.jesusmolano.expenselog.core.model.ExpenseTemplate
import dev.jesusmolano.expenselog.core.model.OccurrenceStatus
import dev.jesusmolano.expenselog.core.model.SavingsEntry
import dev.jesusmolano.expenselog.core.store.BackupFile
import dev.jesusmolano.expenselog.core.store.BackupFormat
import dev.jesusmolano.expenselog.core.util.MoneyMath
import dev.jesusmolano.expenselog.data.BackupImportPreview
import dev.jesusmolano.expenselog.data.DeviceSettings
import dev.jesusmolano.expenselog.feature.ahorro.AhorroScreen
import dev.jesusmolano.expenselog.feature.ahorro.SalarySavingsPromptSheet
import dev.jesusmolano.expenselog.feature.ahorro.SavingsEntryMonthContext
import dev.jesusmolano.expenselog.feature.ahorro.SavingsEntrySheet
import dev.jesusmolano.expenselog.feature.ahorro.SavingsTargetSheet
import dev.jesusmolano.expenselog.feature.ahorro.SavingsVaultSheet
import dev.jesusmolano.expenselog.feature.ajustes.AjustesSheet
import dev.jesusmolano.expenselog.feature.ajustes.CategoryManagerSheet
import dev.jesusmolano.expenselog.feature.mes.AddExpenseSheet
import dev.jesusmolano.expenselog.feature.mes.MesScreen
import dev.jesusmolano.expenselog.feature.mes.MonthBalanceSheet
import dev.jesusmolano.expenselog.feature.mes.MonthCloseSheet
import dev.jesusmolano.expenselog.feature.mes.OccurrenceSheet
import dev.jesusmolano.expenselog.feature.mes.SeriesAmountPromptSheet
import dev.jesusmolano.expenselog.feature.mes.SeriesSheet
import dev.jesusmolano.expenselog.feature.prevision.CatalogSheet
import dev.jesusmolano.expenselog.feature.prevision.PrevisionScreen
import dev.jesusmolano.expenselog.reminders.ReminderAlarmScheduler
import dev.jesusmolano.expenselog.ui.components.LocalUndo
import dev.jesusmolano.expenselog.ui.components.formatMonthTitle
import dev.jesusmolano.expenselog.ui.components.rememberUndoState
import dev.jesusmolano.expenselog.ui.navigation.AppShell
import dev.jesusmolano.expenselog.ui.navigation.AppTab
import dev.jesusmolano.expenselog.ui.theme.InstrumentTheme
import dev.jesusmolano.expenselog.ui.theme.LocalInstrumentPalette
import dev.jesusmolano.expenselog.voice.VoiceCaptureIconButton
import dev.jesusmolano.expenselog.widget.ExpenseGlanceWidget
import kotlinx.coroutines.launch
import java.time.LocalDate

class MainActivity : ComponentActivity() {
    private lateinit var container: ExpenseAppContainer

    private val foregroundObserver = object : DefaultLifecycleObserver {
        override fun onStart(owner: LifecycleOwner) {
            container.syncEngine.onForeground(container.authRepository.currentUserId)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        container = ExpenseAppContainer.get(this)
        ReminderAlarmScheduler.ensureChannels(this)
        ReminderAlarmScheduler.scheduleDailyReconcile(this)
        container.authRepository.handleAuthCallback(intent)
        ProcessLifecycleOwner.get().lifecycle.addObserver(foregroundObserver)

        setContent {
            ExpenseLogApp(
                container = container,
                onTestNotification = { ReminderAlarmScheduler.sendTestNotification(this) },
                onOpenBatterySettings = { openBatterySettings() },
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        container.authRepository.handleAuthCallback(intent)
    }

    override fun onDestroy() {
        ProcessLifecycleOwner.get().lifecycle.removeObserver(foregroundObserver)
        super.onDestroy()
    }

    private fun openBatterySettings() {
        val pkgIntent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
            data = Uri.parse("package:$packageName")
        }
        val fallback = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
        runCatching { startActivity(pkgIntent) }.onFailure { runCatching { startActivity(fallback) } }
    }
}

@Composable
private fun ExpenseLogApp(
    container: ExpenseAppContainer,
    onTestNotification: () -> Unit,
    onOpenBatterySettings: () -> Unit,
) {
    val store by container.expenseRepository.store.collectAsState()
    val viewMonthId by container.expenseRepository.viewMonthId.collectAsState()
    val draft by container.expenseRepository.addExpenseDraft.collectAsState()
    val deviceSettings by container.devicePrefs.settingsFlow.collectAsState(initial = DeviceSettings())
    val authState by container.authRepository.state.collectAsState()
    val syncStatus by container.syncEngine.status.collectAsState()
    val corruptFile by container.expenseRepository.recoveredCorruptFile.collectAsState()

    val scope = rememberCoroutineScope()
    val undoState = rememberUndoState()
    val lifecycleOwner = LocalLifecycleOwner.current
    // M3: refresca `today` al volver de segundo plano si ha pasado medianoche.
    var today by remember { mutableStateOf(LocalDate.now().toString()) }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                today = LocalDate.now().toString()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // M4: preserva pestaña y hojas abiertas ante rotación o recreación de Activity.
    var activeTabName by rememberSaveable { mutableStateOf(AppTab.MES.name) }
    val activeTab = remember(activeTabName) { AppTab.entries.firstOrNull { it.name == activeTabName } ?: AppTab.MES }
    var showSettings by rememberSaveable { mutableStateOf(false) }
    var showCategories by rememberSaveable { mutableStateOf(false) }
    var showCatalog by rememberSaveable { mutableStateOf(false) }
    var catalogCategoryId by rememberSaveable { mutableStateOf<String?>(null) }
    var catalogSegmentName by rememberSaveable { mutableStateOf(CatalogSegment.FIXED.name) }
    var catalogQuery by rememberSaveable { mutableStateOf("") }
    var showAddExpense by rememberSaveable { mutableStateOf(false) }
    var selectedOccurrenceKey by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedSeriesId by rememberSaveable { mutableStateOf<String?>(null) }
    var showBalanceSheet by rememberSaveable { mutableStateOf(false) }
    var showCloseSheet by rememberSaveable { mutableStateOf(false) }
    var showSavingsSheet by rememberSaveable { mutableStateOf(false) }
    var showSavingsTargetSheet by rememberSaveable { mutableStateOf(false) }
    var showSavingsVaultSheet by rememberSaveable { mutableStateOf(false) }
    var postSalaryPromptMonthId by rememberSaveable { mutableStateOf<String?>(null) }
    var editingSavingsId by rememberSaveable { mutableStateOf<String?>(null) }
    var prefillSavingsAmount by remember { mutableStateOf<Double?>(null) }
    var prefillSavingsNote by remember { mutableStateOf<String?>(null) }
    var seriesAmountPrompt by remember { mutableStateOf<SeriesAmountPrompt?>(null) }
    var pendingImportPreview by remember { mutableStateOf<BackupImportPreview?>(null) }
    var snapshotRefreshTick by remember { mutableStateOf(0) }

    val mesListState = rememberLazyListState()
    val ahorroListState = rememberLazyListState()
    val previsionListState = rememberLazyListState()

    val compactVisible by remember {
        derivedStateOf {
            when (activeTab) {
                AppTab.MES -> false
                AppTab.AHORRO -> ahorroListState.firstVisibleItemIndex > 1
                AppTab.PREVISION -> previsionListState.firstVisibleItemIndex > 0
            }
        }
    }

    val cycle = remember(store.finance) { BudgetCycles.resolve(store.finance) }
    val activeMonthId = remember(store.finance, today, cycle) {
        BudgetMonth.resolveActiveMonth(today, store.finance.monthClosures, cycle)
    }
    val mesRange = remember(viewMonthId, cycle) { BudgetCycles.periodRange(viewMonthId, cycle) }
    val mesOccs = remember(store, mesRange) { Finance.occurrencesDueBetween(store, mesRange.start, mesRange.end, AppLanguage.ES) }
    val mesCarry = remember(store, today, viewMonthId, activeMonthId, cycle) {
        if (viewMonthId == activeMonthId) {
            BudgetMonth.selectCarryOverOccurrences(store, today, AppLanguage.ES, viewMonthId, cycle, allOpenMonths = true)
        } else {
            emptyList()
        }
    }
    val savedMonthTotal = remember(store.finance, viewMonthId) { Finance.getMonthlySavingsAmount(store.finance, viewMonthId) }
    val previsionCatalog =
        remember(store, activeMonthId, today, cycle, activeTab, showCatalog) {
            if (activeTab == AppTab.PREVISION || showCatalog) {
                ExpenseCatalogBuilder.build(store, activeMonthId, today, cycle, AppLanguage.ES)
            } else {
                null
            }
        }
    val compactValue = when (activeTab) {
        AppTab.MES -> ""
        AppTab.AHORRO -> MoneyMath.formatEur(savedMonthTotal, signed = savedMonthTotal < 0.0)
        AppTab.PREVISION -> activeMonthId.take(4)
    }

    // SAF launchers para copias JSON/CSV.
    val exportJsonLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) {
            container.backupTransfer.exportJson(uri, store)
                .onSuccess { undoState.inform("Copia JSON exportada") }
                .onFailure { undoState.inform("No se pudo exportar la copia JSON") }
        }
    }
    val exportCsvLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) {
            container.backupTransfer.exportCsv(uri, store)
                .onSuccess { undoState.inform("Copia CSV exportada") }
                .onFailure { undoState.inform("No se pudo exportar el CSV") }
        }
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            container.backupTransfer.previewImport(uri, store)
                .onSuccess { pendingImportPreview = it }
                .onFailure { undoState.inform("Archivo no válido o dañado") }
        }
    }

    val context = LocalContext.current
    var pendingNotificationAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            pendingNotificationAction?.invoke()
        } else {
            undoState.inform("Permiso de notificaciones denegado")
        }
        pendingNotificationAction = null
    }
    val requestNotificationPermissionIfNeeded: (onGranted: () -> Unit) -> Unit = { action ->
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            pendingNotificationAction = action
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            action()
        }
    }
    val geminiNano = remember { GeminiNanoCapture() }
    val nanoAvailable by geminiNano.isAvailable.collectAsState()
    LaunchedEffect(Unit) {
        geminiNano.checkAvailability()
    }

    InstrumentTheme(
        theme = deviceSettings.theme,
        hapticLevel = deviceSettings.hapticLevel,
        motionStyle = deviceSettings.motionStyle,
    ) {
        val palette = LocalInstrumentPalette.current
        CompositionLocalProvider(LocalUndo provides undoState) {
            AppShell(
                activeTab = activeTab,
                compactHeaderVisible = compactVisible,
                compactHeaderValue = compactValue,
                undoState = undoState,
                onSelectTab = { activeTabName = it.name },
                onOpenSettings = { showSettings = true },
                showDefaultTopBar = activeTab != AppTab.MES,
                onFabClick = {
                    if (activeTab == AppTab.AHORRO) {
                        editingSavingsId = null
                        prefillSavingsAmount = null
                        prefillSavingsNote = null
                        showSavingsSheet = true
                    } else {
                        showAddExpense = true
                    }
                },
            ) { tab ->
                when (tab) {
                    AppTab.MES -> MesScreen(
                        store = store,
                        viewMonthId = viewMonthId,
                        today = today,
                        listState = mesListState,
                        dismissedCloseMonth = deviceSettings.dismissedCloseMonth,
                        dismissedSalaryPrompt = deviceSettings.dismissedSalaryPrompt,
                        onStepMonth = { container.expenseRepository.stepViewMonth(it) },
                        onResetToActiveMonth = { container.expenseRepository.resetViewMonthToActive() },
                        onReopenMonth = { m ->
                            container.expenseRepository.reopenMonth(m)
                            undoState.inform("Mes reabierto")
                        },
                        onOpenOccurrence = { selectedOccurrenceKey = "${it.template.id}|${it.occurrenceDate}" },
                        onTogglePaid = { occ -> undoState.show(container.expenseRepository.togglePaid(occ)) },
                        onRestoreSkipped = { occ -> undoState.show(container.expenseRepository.restoreOccurrence(occ)) },
                        onOpenBalanceSheet = { showBalanceSheet = true },
                        onOpenCloseSheet = { showCloseSheet = true },
                        onDismissCloseBanner = { m -> scope.launch { container.devicePrefs.dismissCloseMonth(m) } },
                        onConfirmSalary = { m, amt, on ->
                            undoState.show(container.expenseRepository.recordSalaryReceipt(m, amt, on))
                            val insight =
                                SavingsInsights.buildMonthInsight(
                                    store = container.expenseRepository.store.value,
                                    monthId = m,
                                    today = today,
                                    cycle = cycle,
                                    activeMonthId = activeMonthId,
                                    language = AppLanguage.ES,
                                )
                            if (insight.target > 0.0 && insight.remainingToTarget > 0.0 && insight.availableToSetAside > 0.0) {
                                postSalaryPromptMonthId = m
                            }
                        },
                        onDismissSalaryPrompt = { m -> scope.launch { container.devicePrefs.dismissSalaryPrompt(m) } },
                        onOpenSettings = { showSettings = true },
                        onAddFirstExpense = { showAddExpense = true },
                    )

                    AppTab.AHORRO -> AhorroScreen(
                        store = store,
                        viewMonthId = viewMonthId,
                        today = today,
                        listState = ahorroListState,
                        onStepMonth = { container.expenseRepository.stepViewMonth(it) },
                        onSelectMonth = { container.expenseRepository.setViewMonth(it) },
                        onResetToActiveMonth = { container.expenseRepository.resetViewMonthToActive() },
                        onOpenAddEntry = {
                            editingSavingsId = null
                            prefillSavingsAmount = null
                            prefillSavingsNote = null
                            showSavingsSheet = true
                        },
                        onOpenAddEntryPrefilled = { amount, note ->
                            editingSavingsId = null
                            prefillSavingsAmount = amount
                            prefillSavingsNote = note
                            showSavingsSheet = true
                        },
                        onEditEntry = { entry ->
                            editingSavingsId = entry.id
                            prefillSavingsAmount = null
                            prefillSavingsNote = null
                            showSavingsSheet = true
                        },
                        onOpenTargetSheet = { showSavingsTargetSheet = true },
                        onOpenVaultSheet = { showSavingsVaultSheet = true },
                    )

                    AppTab.PREVISION -> {
                        val catalog =
                            previsionCatalog
                                ?: remember(store, activeMonthId, today, cycle) {
                                    ExpenseCatalogBuilder.build(store, activeMonthId, today, cycle, AppLanguage.ES)
                                }
                        PrevisionScreen(
                            store = store,
                            catalog = catalog,
                            today = today,
                            listState = previsionListState,
                            onOpenSeries = { selectedSeriesId = it.id },
                            onOpenOccurrenceKey = { selectedOccurrenceKey = it },
                            onOpenCatalog = { categoryId ->
                                val scoped = ExpenseCatalogBuilder.filter(catalog, categoryId)
                                val initialSegment =
                                    when {
                                        scoped.fixed.isNotEmpty() -> CatalogSegment.FIXED
                                        scoped.finished.isNotEmpty() -> CatalogSegment.FINISHED
                                        scoped.oneOffs.isNotEmpty() -> CatalogSegment.ONE_OFF
                                        else -> CatalogSegment.FIXED
                                    }
                                catalogCategoryId = categoryId
                                catalogSegmentName = initialSegment.name
                                catalogQuery = ""
                                showCatalog = true
                            },
                            onOpenMonth = { monthId ->
                                container.expenseRepository.setViewMonth(monthId)
                                activeTabName = AppTab.MES.name
                            },
                        )
                    }
                }
            }

            // Compose CatalogSheet before OccurrenceSheet/SeriesSheet so editors stack on top and preserve filters on back.
            if (showCatalog) {
                val catalog =
                    previsionCatalog
                        ?: remember(store, activeMonthId, today, cycle) {
                            ExpenseCatalogBuilder.build(store, activeMonthId, today, cycle, AppLanguage.ES)
                        }
                val catalogSegment =
                    remember(catalogSegmentName) {
                        CatalogSegment.entries.firstOrNull { it.name == catalogSegmentName } ?: CatalogSegment.FIXED
                    }
                CatalogSheet(
                    catalog = catalog,
                    store = store,
                    today = today,
                    selectedCategoryId = catalogCategoryId,
                    selectedSegment = catalogSegment,
                    query = catalogQuery,
                    onClearCategory = { catalogCategoryId = null },
                    onSelectSegment = { catalogSegmentName = it.name },
                    onQueryChange = { catalogQuery = it },
                    onOpenSeries = { selectedSeriesId = it.id },
                    onOpenOneOff = { tplId, occDate ->
                        if (Finance.findOccurrence(store, tplId, occDate, AppLanguage.ES) != null) {
                            selectedOccurrenceKey = "$tplId|$occDate"
                        } else {
                            selectedSeriesId = tplId
                        }
                    },
                    onDismiss = { showCatalog = false },
                )
            }

            // Resuelve la ocurrencia viva desde el store actual (incluye registros cerrados movidos y puntuales antiguos).
            val selectedOccurrence = remember(selectedOccurrenceKey, mesCarry, mesOccs, store) {
                val key = selectedOccurrenceKey ?: return@remember null
                val parts = key.split("|")
                if (parts.size != 2) return@remember null
                val tplId = parts[0]
                val occDate = parts[1]
                (mesCarry + mesOccs).firstOrNull { it.template.id == tplId && it.occurrenceDate == occDate }
                    ?: Finance.findOccurrence(store, tplId, occDate, AppLanguage.ES)
            }

            selectedOccurrence?.let { occ ->
                OccurrenceSheet(
                    occurrence = occ,
                    store = store,
                    today = today,
                    onDismiss = { selectedOccurrenceKey = null },
                    onTogglePaid = { undoState.show(container.expenseRepository.togglePaid(occ)) },
                    onSavePaidDetails = { amt, paidAt ->
                        undoState.show(container.expenseRepository.payOccurrence(occ, amt, paidAt))
                        val prompt = SeriesLifecycle.seriesAmountPromptFor(container.expenseRepository.store.value, occ.template.id, amt, today)
                        if (prompt != null) seriesAmountPrompt = prompt
                    },
                    onEditOccurrence = { patch ->
                        undoState.show(container.expenseRepository.editOccurrence(occ, patch))
                    },
                    onMoveOccurrenceSeries = { targetDate ->
                        undoState.show(container.expenseRepository.moveOccurrenceSeries(occ, targetDate))
                    },
                    onSkipOrRestore = {
                        val ticket = if (occ.status == OccurrenceStatus.SKIPPED) {
                            container.expenseRepository.restoreOccurrence(occ)
                        } else {
                            container.expenseRepository.skipOccurrence(occ)
                        }
                        undoState.show(ticket)
                    },
                    onDismissReminder = {
                        undoState.show(container.expenseRepository.dismissOccurrenceReminder(occ))
                    },
                    onOpenSeries = { tplId ->
                        selectedSeriesId = tplId
                    },
                )
            }

            // Hoja de serie / gasto.
            val selectedSeries = remember(selectedSeriesId, store.templates) {
                selectedSeriesId?.let { id -> store.templates.firstOrNull { it.id == id } }
            }
            selectedSeries?.let { tpl ->
                SeriesSheet(
                    template = tpl,
                    store = store,
                    today = today,
                    onDismiss = { selectedSeriesId = null },
                    onSave = { scopeChoice, nextAmount, transform ->
                        undoState.show(container.expenseRepository.updateTemplate(tpl.id, scopeChoice, nextAmount, transform))
                    },
                    onPause = { from, to -> undoState.show(container.expenseRepository.pauseSeries(tpl.id, from, to)) },
                    onResume = { undoState.show(container.expenseRepository.resumeSeries(tpl.id)) },
                    onEndSeries = { endDate -> undoState.show(container.expenseRepository.endSeries(tpl.id, endDate)) },
                    onDelete = { undoState.show(container.expenseRepository.deleteTemplate(tpl.id)) },
                )
            }

            // Hoja de alta con borrador persistido, dictado por voz y Gemini Nano opcional.
            if (showAddExpense) {
                AddExpenseSheet(
                    store = store,
                    viewMonthId = viewMonthId,
                    draft = draft,
                    categories = store.categories,
                    today = today,
                    onDraftChange = { container.expenseRepository.updateDraft(it) },
                    onClearDraft = { container.expenseRepository.clearDraft() },
                    onSave = { built, status ->
                        undoState.show(container.expenseRepository.addExpense(built, status))
                    },
                    onSaveMultiple = { drafts, status ->
                        undoState.show(container.expenseRepository.addExpensesBatch(drafts, status))
                    },
                    onExecuteCommands = { items ->
                        var lastTicket: dev.jesusmolano.expenselog.data.UndoTicket? = null
                        var lastPayPrompt: SeriesAmountPrompt? = null
                        items.forEach { (resolved, moveSeries) ->
                            val ticket = container.expenseRepository.executeCaptureCommand(resolved, moveSeries)
                            if (ticket != null) lastTicket = ticket
                            if (resolved.command.intent == CaptureIntent.PAY && resolved.amount != null && resolved.occurrence != null) {
                                lastPayPrompt = SeriesLifecycle.seriesAmountPromptFor(
                                    container.expenseRepository.store.value,
                                    resolved.occurrence!!.template.id,
                                    resolved.amount!!,
                                    today,
                                )
                            }
                        }
                        if (items.size > 1) {
                            undoState.inform("${items.size} acciones aplicadas")
                        } else {
                            lastTicket?.let { undoState.show(it) }
                        }
                        lastPayPrompt?.let { seriesAmountPrompt = it }
                    },
                    onDismiss = { showAddExpense = false },
                    voiceSlot = { onTranscript ->
                        VoiceCaptureIconButton(
                            onTranscript = onTranscript,
                            onUnavailable = { undoState.inform("Dictado por voz no disponible en este dispositivo") },
                        )
                    },
                    aiSlot = if (nanoAvailable) {
                        { inputText, onParsed ->
                            TextButton(
                                onClick = {
                                    scope.launch {
                                        val parsed = geminiNano.parseExpense(inputText, today)
                                        if (parsed != null) onParsed(parsed) else undoState.inform("Gemini Nano no pudo interpretar la frase")
                                    }
                                },
                                modifier = Modifier.heightIn(min = 48.dp),
                            ) {
                                Text("Entender con Gemini Nano", color = palette.accentText)
                            }
                        }
                    } else {
                        null
                    },
                )
            }

            // Hoja de balance del mes («Libre según el plan»).
            if (showBalanceSheet) {
                val plan = remember(store, viewMonthId, today, cycle, activeMonthId) {
                    BudgetMonth.buildMonthPlan(store, viewMonthId, today, cycle, activeMonthId, AppLanguage.ES)
                }
                MonthBalanceSheet(
                    store = store,
                    plan = plan,
                    today = today,
                    onDismiss = { showBalanceSheet = false },
                    onTransferSurplusToSavings = { surplus ->
                        editingSavingsId = null
                        prefillSavingsAmount = surplus
                        prefillSavingsNote = "Sobrante del mes"
                        showSavingsSheet = true
                    },
                    onAddIncome = { name, amt, receivedAt, note ->
                        undoState.show(container.expenseRepository.addIncomeEvent(name, amt, receivedAt, note))
                    },
                    onUpdateIncome = { id, name, amt, receivedAt, note ->
                        undoState.show(container.expenseRepository.updateIncomeEvent(id, name, amt, receivedAt, note))
                    },
                    onDeleteIncome = { id ->
                        undoState.show(container.expenseRepository.deleteIncomeEvent(id))
                    },
                )
            }

            // Hoja de cierre de mes en una sola vista (cierre y ahorro atómicos).
            if (showCloseSheet) {
                val status = remember(mesOccs, viewMonthId, cycle) {
                    BudgetMonth.monthCloseStatus(mesOccs, viewMonthId, cycle)
                }
                MonthCloseSheet(
                    status = status,
                    store = store,
                    today = today,
                    onDismiss = { showCloseSheet = false },
                    onPayLeftover = { occ -> undoState.show(container.expenseRepository.togglePaid(occ)) },
                    onSkipLeftover = { occ -> undoState.show(container.expenseRepository.skipOccurrence(occ)) },
                    onCloseMonth = { savingsDate, savingsAmount ->
                        undoState.show(
                            container.expenseRepository.closeMonthWithSavings(
                                monthId = viewMonthId,
                                savingsDate = savingsDate,
                                savingsAmount = savingsAmount,
                            ),
                        )
                    },
                )
            }

            // Hoja de apunte de ahorro (aportación / retirada).
            if (showSavingsSheet) {
                val existing = editingSavingsId?.let { id -> store.finance.savingsEntries[id] }
                val targetMonthId = existing?.monthId ?: viewMonthId
                val defaultDate = BudgetMonth.defaultDateInMonth(targetMonthId, today, cycle)
                val insight =
                    remember(store, targetMonthId, today, cycle, activeMonthId) {
                        SavingsInsights.buildMonthInsight(store, targetMonthId, today, cycle, activeMonthId, AppLanguage.ES)
                    }
                SavingsEntrySheet(
                    existing = existing,
                    defaultDate = defaultDate,
                    monthTitle = formatMonthTitle(targetMonthId),
                    currentMonthNet = insight.netSaved,
                    monthTarget = insight.target,
                    availableToSetAside = insight.availableToSetAside,
                    prefillAmount = prefillSavingsAmount,
                    prefillNote = prefillSavingsNote,
                    resolveMonthContext = { pickedDate ->
                        val resolvedMonth = BudgetCycles.periodIdOf(pickedDate, cycle)
                        val pickedInsight =
                            SavingsInsights.buildMonthInsight(
                                store = store,
                                monthId = resolvedMonth,
                                today = today,
                                cycle = cycle,
                                activeMonthId = activeMonthId,
                                language = AppLanguage.ES,
                            )
                        SavingsEntryMonthContext(
                            monthId = resolvedMonth,
                            monthTitle = formatMonthTitle(resolvedMonth),
                            currentMonthNet = pickedInsight.netSaved,
                            monthTarget = pickedInsight.target,
                            availableToSetAside = pickedInsight.availableToSetAside,
                        )
                    },
                    onDismiss = {
                        showSavingsSheet = false
                        editingSavingsId = null
                        prefillSavingsAmount = null
                        prefillSavingsNote = null
                    },
                    onSave = { date, signed, note ->
                        val ticket = if (existing == null) {
                            container.expenseRepository.addSavingsEntry(viewMonthId, date, signed, note)
                        } else {
                            container.expenseRepository.updateSavingsEntry(existing.id, date, signed, note)
                        }
                        undoState.show(ticket)
                    },
                    onDelete = existing?.let { entry ->
                        { undoState.show(container.expenseRepository.deleteSavingsEntry(entry.id)) }
                    },
                )
            }

            if (showSavingsTargetSheet) {
                val currentTarget = remember(store.finance, activeMonthId) {
                    Finance.getMonthlySavingsTarget(store.finance, activeMonthId)
                }
                val monthlySalary = remember(store.finance, activeMonthId) {
                    Finance.getMonthSalary(store.finance, activeMonthId)
                }
                SavingsTargetSheet(
                    activeMonthId = activeMonthId,
                    currentTarget = currentTarget,
                    monthlySalary = monthlySalary,
                    onDismiss = { showSavingsTargetSheet = false },
                    onSave = { nextTarget ->
                        undoState.show(container.expenseRepository.updateSavingsTarget(activeMonthId, nextTarget))
                    },
                )
            }

            if (showSavingsVaultSheet) {
                val vault = remember(store, activeMonthId, cycle) {
                    SavingsInsights.buildVaultSummary(store, activeMonthId, cycle, AppLanguage.ES)
                }
                SavingsVaultSheet(
                    vault = vault,
                    today = today,
                    monthLabel = formatMonthTitle(activeMonthId),
                    onDismiss = { showSavingsVaultSheet = false },
                    onRecordBalance = { accId, date, amt ->
                        undoState.show(container.expenseRepository.recordAccountBalance(accId, date, amt))
                    },
                    onDeleteBalance = { accId, date ->
                        undoState.show(container.expenseRepository.deleteAccountBalance(accId, date))
                    },
                    onAddAccount = { name, role ->
                        undoState.show(container.expenseRepository.addBalanceAccount(name, role))
                    },
                    onUpdateAccount = { accId, name ->
                        undoState.show(container.expenseRepository.updateBalanceAccount(accId, name = name))
                    },
                    onDeleteAccount = { accId ->
                        container.expenseRepository.deleteBalanceAccount(accId)
                        undoState.inform("Cuenta eliminada")
                    },
                    onApplyReconciliation = { date, diff ->
                        undoState.show(container.expenseRepository.addSavingsEntry(activeMonthId, date, diff, "Ajuste de saldo"))
                    },
                )
            }

            postSalaryPromptMonthId?.let { salaryMonthId ->
                val insight = remember(store, salaryMonthId, today, cycle, activeMonthId) {
                    SavingsInsights.buildMonthInsight(store, salaryMonthId, today, cycle, activeMonthId, AppLanguage.ES)
                }
                val suggested = minOf(insight.remainingToTarget, insight.availableToSetAside)
                LaunchedEffect(salaryMonthId, insight.target, insight.remainingToTarget, insight.availableToSetAside) {
                    if (insight.target <= 0.0 || insight.remainingToTarget <= 0.0 || insight.availableToSetAside <= 0.0) {
                        postSalaryPromptMonthId = null
                    }
                }
                if (insight.target > 0.0 && insight.remainingToTarget > 0.0 && insight.availableToSetAside > 0.0) {
                    SalarySavingsPromptSheet(
                        monthId = salaryMonthId,
                        target = insight.target,
                        remainingToTarget = insight.remainingToTarget,
                        availableToSetAside = insight.availableToSetAside,
                        suggestedAmount = suggested,
                        onSaveQuick = { amt ->
                            undoState.show(container.expenseRepository.addSavingsEntry(salaryMonthId, today, amt, "Traspaso nómina"))
                        },
                        onOpenCustom = { amt ->
                            container.expenseRepository.setViewMonth(salaryMonthId)
                            activeTabName = AppTab.AHORRO.name
                            editingSavingsId = null
                            prefillSavingsAmount = amt
                            prefillSavingsNote = "Traspaso nómina"
                            showSavingsSheet = true
                        },
                        onDismiss = { postSalaryPromptMonthId = null },
                    )
                }
            }

            seriesAmountPrompt?.let { prompt ->
                SeriesAmountPromptSheet(
                    prompt = prompt,
                    onKeep = { seriesAmountPrompt = null },
                    onUpdateSeries = {
                        undoState.show(
                            container.expenseRepository.updateTemplate(
                                prompt.templateId,
                                SeriesAmountScope.CURRENT,
                                prompt.to,
                            ) { prev -> prev.copy(amount = prompt.to) },
                        )
                        seriesAmountPrompt = null
                    },
                )
            }

            if (showCategories) {
                CategoryManagerSheet(
                    store = store,
                    onDismiss = { showCategories = false },
                    onAddCategory = { name, tone, icon -> undoState.show(container.expenseRepository.addCategory(name, tone, icon)) },
                    onUpdateCategory = { id, name, tone, icon -> undoState.show(container.expenseRepository.updateCategory(id, name, tone, icon)) },
                    onSetPresetTone = { presetName, tone, icon -> undoState.show(container.expenseRepository.setPresetCategoryTone(presetName, tone, icon)) },
                    onDeleteCategory = { id -> undoState.show(container.expenseRepository.deleteCategory(id)) },
                )
            }

            // Hoja de Ajustes agrupados (M13: sueldo y objetivo se aplican siempre al mes activo).
            if (showSettings) {
                val snapshots = remember(snapshotRefreshTick, store) { container.expenseRepository.listSnapshots() }
                AjustesSheet(
                    store = store,
                    viewMonthId = activeMonthId,
                    deviceSettings = deviceSettings,
                    authState = authState,
                    syncStatus = syncStatus,
                    snapshots = snapshots,
                    onDismiss = { showSettings = false },
                    onUpdateSalary = { amt, day ->
                        container.expenseRepository.updateMonthlySalary(activeMonthId, amt, day)
                        undoState.inform("Sueldo actualizado")
                    },
                    onUpdateSavingsTarget = { target ->
                        undoState.show(container.expenseRepository.updateSavingsTarget(activeMonthId, target))
                    },
                    onOpenCategories = { showCategories = true },
                    onUpdateCycle = { anchor -> container.expenseRepository.updateBudgetCycle(anchor) },
                    onUpdateReminders = { transform ->
                        container.expenseRepository.updateReminderPreferences(transform)
                        requestNotificationPermissionIfNeeded {}
                    },
                    onTestNotification = {
                        requestNotificationPermissionIfNeeded {
                            onTestNotification()
                            undoState.inform("Aviso local enviado")
                        }
                    },
                    onOpenBatterySettings = onOpenBatterySettings,
                    onSelectTheme = { theme ->
                        scope.launch {
                            container.devicePrefs.setTheme(theme)
                            ExpenseGlanceWidget.refreshAll(context)
                        }
                    },
                    onSelectHaptic = { lvl -> scope.launch { container.devicePrefs.setHapticLevel(lvl) } },
                    onSelectMotion = { st -> scope.launch { container.devicePrefs.setMotionStyle(st) } },
                    onExportJson = { exportJsonLauncher.launch(BackupFile.fileName(BackupFormat.JSON)) },
                    onExportCsv = { exportCsvLauncher.launch(BackupFile.fileName(BackupFormat.CSV)) },
                    onImportBackup = { importLauncher.launch(arrayOf("application/json", "text/csv", "text/plain", "*/*")) },
                    onCreateSnapshot = {
                        container.expenseRepository.createManualSnapshot()
                        snapshotRefreshTick++
                        undoState.inform("Instantánea local creada")
                    },
                    onRestoreSnapshot = { id ->
                        if (container.expenseRepository.restoreSnapshot(id)) {
                            undoState.inform("Instantánea restaurada")
                        }
                    },
                    onLoadDebugDemo = {
                        container.expenseRepository.loadDebugDemoData()
                        undoState.inform("Datos de ejemplo cargados")
                    },
                    onSignInGoogle = {
                        scope.launch { container.authRepository.signInWithGoogle() }
                    },
                    onSyncNow = {
                        container.authRepository.currentUserId?.let { uid ->
                            scope.launch { container.syncEngine.syncNow(uid, forcePull = true) }
                        }
                    },
                    onResolveForeignAccount = {
                        container.authRepository.currentUserId?.let { uid ->
                            container.expenseRepository.wipeLocalData()
                            scope.launch { container.syncEngine.syncNow(uid, forcePull = true, allowForeignOverwrite = true) }
                            undoState.inform("Datos locales sustituidos por la cuenta activa")
                        }
                    },
                    onSignOut = { wipe ->
                        scope.launch { container.authRepository.signOut(wipe) }
                    },
                    onWipeLocal = {
                        container.expenseRepository.wipeLocalData()
                        undoState.inform("Datos locales borrados")
                    },
                )
            }

            // Vista previa de importación de copia (Fusionar / Reemplazar).
            pendingImportPreview?.let { preview ->
                AlertDialog(
                    onDismissRequest = { pendingImportPreview = null },
                    containerColor = palette.surfaceVariant,
                    title = { Text("Importar copia ${preview.format.name}", color = palette.textPrimary) },
                    text = {
                        Text(
                            "${preview.templateCount} gastos · ${preview.overrideCount} ajustes · ${preview.savingsEntryCount} apuntes de ahorro. Se guardará una instantánea previa.",
                            color = palette.textSecondary,
                        )
                    },
                    confirmButton = {
                        TextButton(
                            onClick = {
                                container.expenseRepository.applyImport(preview, replace = false)
                                pendingImportPreview = null
                                undoState.inform("Copia fusionada")
                            },
                        ) { Text("Fusionar", color = palette.accentText) }
                    },
                    dismissButton = {
                        TextButton(
                            onClick = {
                                container.expenseRepository.applyImport(preview, replace = true)
                                pendingImportPreview = null
                                undoState.inform("Copia restaurada")
                            },
                        ) { Text("Reemplazar", color = palette.statusWarning) }
                    },
                )
            }

            // Aviso de recuperación ante archivo local corrupto.
            corruptFile?.let { file ->
                AlertDialog(
                    onDismissRequest = { container.expenseRepository.dismissCorruptNotice() },
                    containerColor = palette.surfaceVariant,
                    title = { Text("Recuperación local", color = palette.textPrimary) },
                    text = {
                        Text(
                            "Se detectó un archivo local dañado y se apartó en ${file.name}. Puedes restaurar una instantánea o sincronizar desde la nube.",
                            color = palette.textSecondary,
                        )
                    },
                    confirmButton = {
                        TextButton(onClick = { container.expenseRepository.dismissCorruptNotice() }) {
                            Text("Entendido", color = palette.accentText)
                        }
                    },
                )
            }
        }
    }
    @Suppress("UNUSED_VARIABLE")
    val ignoredContext = context
}
