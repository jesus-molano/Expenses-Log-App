package dev.jesusmolano.expenselog.feature.mes

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.History
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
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
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import dev.jesusmolano.expenselog.core.commands.SeriesAmountScope
import dev.jesusmolano.expenselog.core.domain.AmountHistory
import dev.jesusmolano.expenselog.core.domain.BudgetMonth
import dev.jesusmolano.expenselog.core.domain.Calendar
import dev.jesusmolano.expenselog.core.domain.Categories
import dev.jesusmolano.expenselog.core.domain.ChargeHistoryEntry
import dev.jesusmolano.expenselog.core.domain.CommitmentKind
import dev.jesusmolano.expenselog.core.domain.ExpenseDetailsHelper
import dev.jesusmolano.expenselog.core.domain.PlanInsights
import dev.jesusmolano.expenselog.core.domain.PriceHistoryEntry
import dev.jesusmolano.expenselog.core.domain.Recurrence
import dev.jesusmolano.expenselog.core.domain.SeriesLifecycle
import dev.jesusmolano.expenselog.core.model.AppLanguage
import dev.jesusmolano.expenselog.core.model.CustomRecurrenceUnit
import dev.jesusmolano.expenselog.core.model.ExpenseReminderSettings
import dev.jesusmolano.expenselog.core.model.ExpenseStore
import dev.jesusmolano.expenselog.core.model.ExpenseTemplate
import dev.jesusmolano.expenselog.core.model.OccurrenceStatus
import dev.jesusmolano.expenselog.core.model.PaymentMethod
import dev.jesusmolano.expenselog.core.model.RecurrenceFrequency
import dev.jesusmolano.expenselog.core.util.MoneyMath
import dev.jesusmolano.expenselog.ui.components.CategoryIcons
import dev.jesusmolano.expenselog.ui.components.InstrumentChip
import dev.jesusmolano.expenselog.ui.components.InstrumentDivider
import dev.jesusmolano.expenselog.ui.components.InstrumentSheet
import dev.jesusmolano.expenselog.ui.components.InstrumentSwitch
import dev.jesusmolano.expenselog.ui.components.MoneyField
import dev.jesusmolano.expenselog.ui.components.SegmentedControl
import dev.jesusmolano.expenselog.ui.components.SheetTitle
import dev.jesusmolano.expenselog.ui.components.formatDateWithYear
import dev.jesusmolano.expenselog.ui.components.formatSmartDate
import dev.jesusmolano.expenselog.ui.theme.InstrumentMotion
import dev.jesusmolano.expenselog.ui.theme.LocalAnimationsOn
import dev.jesusmolano.expenselog.ui.theme.LocalInstrumentPalette
import dev.jesusmolano.expenselog.ui.theme.MonoBodyStyle
import dev.jesusmolano.expenselog.ui.theme.MonoCaptionStyle
import dev.jesusmolano.expenselog.ui.theme.instrumentDatePickerColors
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import kotlin.math.abs

/**
 * Ficha de la serie/gasto (`DESIGN.md`): edición campo a campo, alcance antes de cambiar precio,
 * pausa o fin de serie, y eliminación aislada con confirmación.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SeriesSheet(
    template: ExpenseTemplate,
    store: ExpenseStore,
    today: String,
    onDismiss: () -> Unit,
    onSave: (
        amountScope: SeriesAmountScope?,
        nextAmount: Double?,
        transform: (ExpenseTemplate) -> ExpenseTemplate,
    ) -> Unit,
    onPause: (from: String, to: String?) -> Unit,
    onResume: () -> Unit,
    onEndSeries: (endDate: String?) -> Unit,
    onDelete: () -> Unit,
) {
    val palette = LocalInstrumentPalette.current
    val animationsOn = LocalAnimationsOn.current
    val uriHandler = LocalUriHandler.current
    val categories = store.categories
    val globalReminderDefault = store.preferences.reminders?.defaultEnabled ?: false
    val currentAmount = remember(template, today, store.finance) {
        SeriesLifecycle.currentSeriesAmount(template, today, store.finance)
    }

    var name by remember(template.id) { mutableStateOf(template.name) }
    var amountText by remember(template.id, currentAmount) { mutableStateOf(MoneyMath.formatInput(currentAmount)) }
    var amountScope by remember(template.id) { mutableStateOf(SeriesAmountScope.CURRENT) }
    var dueDayText by remember(template.id) { mutableStateOf(template.dueDay.toString()) }
    var frequency by remember(template.id) { mutableStateOf(template.recurrence.frequency) }
    var annualMonth by remember(template.id) {
        mutableStateOf(
            template.recurrence.annualMonth
                ?: Calendar.parseDateOrNull(template.startDate)?.monthValue
                ?: LocalDate.parse(today).monthValue,
        )
    }
    var customIntervalText by remember(template.id) {
        mutableStateOf((template.recurrence.interval ?: 2).coerceAtLeast(1).toString())
    }
    var customUnit by remember(template.id) {
        mutableStateOf(template.recurrence.unit ?: CustomRecurrenceUnit.MONTH)
    }
    var categoryId by remember(template.id) { mutableStateOf(template.categoryId) }
    var reminderEnabled by remember(template.id, globalReminderDefault) {
        mutableStateOf(template.reminder?.enabled ?: globalReminderDefault)
    }
    var reminderDaysText by remember(template.id) { mutableStateOf((template.reminder?.daysBeforeCharge ?: 3).toString()) }
    var notes by remember(template.id) { mutableStateOf(template.notes.orEmpty()) }
    var paymentMethod by remember(template.id) { mutableStateOf(template.paymentMethod) }
    var paymentMethodDetail by remember(template.id) { mutableStateOf(template.paymentMethodDetail.orEmpty()) }
    var commitmentEndDate by remember(template.id) { mutableStateOf(template.commitmentEndDate) }
    var cancellationUrl by remember(template.id) { mutableStateOf(template.cancellationUrl.orEmpty()) }
    var showContract by remember(template.id) { mutableStateOf(false) }
    var showCommitmentPicker by remember { mutableStateOf(false) }
    var showHistory by remember(template.id) { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }

    val parsedAmount = MoneyMath.parseMoneyInput(amountText)
    val amountChanged =
        parsedAmount != null &&
            parsedAmount > 0.0 &&
            MoneyMath.roundCents(parsedAmount) != MoneyMath.roundCents(currentAmount)
    val isRecurring = template.recurrence.frequency != RecurrenceFrequency.ONCE
    // M10: solo considera pausa activa si cubre `today` (o la fecha del cobro en puntuales, coherente con ExpenseCatalog).
    val isPaused =
        remember(template.pauses, template.startDate, today, isRecurring) {
            if (isRecurring) {
                Recurrence.isPausedOn(template.pauses, today)
            } else {
                Recurrence.isPausedOn(template.pauses, template.startDate)
            }
        }
    val hasEndDate = !template.endDate.isNullOrBlank()
    val cancellationUrlValid = remember(cancellationUrl) {
        ExpenseDetailsHelper.isValidCancellationUrlInput(cancellationUrl)
    }
    val normalizedCancellationUrl = remember(cancellationUrl) {
        ExpenseDetailsHelper.normalizeCancellationUrl(cancellationUrl)
    }
    val commitmentStatus = remember(commitmentEndDate, today) {
        ExpenseDetailsHelper.commitmentStatus(commitmentEndDate, today)
    }

    val seriesSummary = remember(store, template, today, isRecurring, isPaused, hasEndDate) {
        if (!isRecurring) {
            null
        } else {
            val active = BudgetMonth.activeBudgetMonth(store.finance, today)
            val singleTemplateStore = store.copy(templates = listOf(template))
            val costRange = PlanInsights.costWindow(active.monthId, active.cycle)
            val annualCost =
                MoneyMath.roundCents(
                    PlanInsights
                        .upcomingRecurringCharges(singleTemplateStore, costRange, AppLanguage.ES, includeOnce = false)
                        .sumOf { it.amount },
                )
            val horizon = PlanInsights.costWindow(active.monthId, active.cycle, PlanInsights.COST_WINDOW_MONTHS * 2)
            val nextDueDate =
                if (!hasEndDate || template.endDate!! >= today) {
                    PlanInsights
                        .upcomingRecurringCharges(singleTemplateStore, horizon, AppLanguage.ES, includeOnce = false)
                        .firstOrNull {
                            it.occurrence.dueDate >= today && it.occurrence.status == OccurrenceStatus.DUE
                        }?.occurrence?.dueDate
                } else {
                    null
                }
            val chargeHistory =
                AmountHistory.buildChargeHistory(singleTemplateStore, template.id, today, limit = 6, language = AppLanguage.ES)
            val paidEntries = chargeHistory.filter { it.paid != null }
            val meanPaid =
                if (paidEntries.size >= 2) MoneyMath.roundCents(paidEntries.map { it.paid!! }.average()) else null
            val meanDiff =
                if (paidEntries.size >= 2) MoneyMath.roundCents(paidEntries.map { it.difference }.average()) else 0.0
            val priceHistory =
                AmountHistory.buildPriceHistory(singleTemplateStore, template.id, today, limit = 6, language = AppLanguage.ES)
            val lifecycle = SeriesLifecycle.describe(template, today)
            SeriesSummaryData(
                annualCost = annualCost,
                nextDueDate = nextDueDate,
                pauseResumesOn = lifecycle.pause?.resumesOn,
                chargeHistory = chargeHistory,
                meanPaid = meanPaid,
                meanDiff = meanDiff,
                priceHistory = priceHistory,
            )
        }
    }

    InstrumentSheet(
        onDismiss = onDismiss,
        header = {
            SheetTitle(
                title = template.name,
                subtitle = if (isRecurring) "Configuración de la serie" else "Gasto puntual",
            )
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (seriesSummary != null) {
                val statusText =
                    when {
                        hasEndDate && template.endDate!! < today -> {
                            "Finalizado el ${formatDateWithYear(template.endDate!!)}"
                        }

                        isPaused -> {
                            if (seriesSummary.pauseResumesOn != null) {
                                "En pausa · vuelve ${formatSmartDate(seriesSummary.pauseResumesOn, today)}"
                            } else {
                                "En pausa · sin fecha"
                            }
                        }

                        seriesSummary.nextDueDate != null -> {
                            "Próximo: ${formatSmartDate(seriesSummary.nextDueDate, today)}"
                        }

                        else -> {
                            "Sin próximos cobros"
                        }
                    }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(statusText, style = MonoCaptionStyle, color = palette.textMuted)
                        if (seriesSummary.annualCost > 0.0) {
                            Text("${MoneyMath.formatEur(seriesSummary.annualCost)}/año", style = MonoBodyStyle, color = palette.textPrimary)
                        }
                    }
                    if (seriesSummary.meanPaid != null && abs(seriesSummary.meanDiff) >= 0.5) {
                        Text(
                            "Pagas ${MoneyMath.formatEur(seriesSummary.meanPaid)} de media (${MoneyMath.formatEur(seriesSummary.meanDiff, signed = true)} vs previsto)",
                            style = MonoCaptionStyle,
                            color = palette.statusWarning,
                        )
                    }
                    if (seriesSummary.priceHistory.size >= 2) {
                        val newest = seriesSummary.priceHistory.first().amount
                        val oldest = seriesSummary.priceHistory.last().amount
                        val delta = MoneyMath.roundCents(newest - oldest)
                        if (delta != 0.0) {
                            Text(
                                "Precio: ${MoneyMath.formatEur(oldest)} → ${MoneyMath.formatEur(newest)} (${MoneyMath.formatEur(delta, signed = true)})",
                                style = MonoCaptionStyle,
                                color = if (delta > 0.0) palette.statusWarning else palette.statusPaid,
                            )
                        }
                    }
                    if (seriesSummary.chargeHistory.isNotEmpty()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clickable { showHistory = !showHistory },
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(Icons.Filled.History, contentDescription = null, modifier = Modifier.size(16.dp), tint = palette.textMuted)
                                Text("Últimos cobros (${seriesSummary.chargeHistory.size})", style = MaterialTheme.typography.bodySmall, color = palette.textSecondary)
                            }
                            Text(if (showHistory) "Ocultar" else "Ver", style = MaterialTheme.typography.bodySmall, color = palette.accentText)
                        }
                        AnimatedVisibility(
                            visible = showHistory,
                            enter = InstrumentMotion.expandEnter(animationsOn),
                            exit = InstrumentMotion.collapseExit(animationsOn),
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                seriesSummary.chargeHistory.forEach { entry ->
                                    val statusSuffix =
                                        when (entry.occurrence.status) {
                                            OccurrenceStatus.PAID -> ""
                                            OccurrenceStatus.SKIPPED -> " · saltado"
                                            OccurrenceStatus.DUE -> " · pendiente"
                                        }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Text(
                                            "${formatSmartDate(entry.occurrence.dueDate, today)}$statusSuffix",
                                            style = MonoCaptionStyle,
                                            color = palette.textMuted,
                                        )
                                        Text(
                                            MoneyMath.formatEur(entry.paid ?: entry.planned),
                                            style = MonoCaptionStyle,
                                            color =
                                            when (entry.occurrence.status) {
                                                OccurrenceStatus.PAID -> palette.statusPaid
                                                OccurrenceStatus.SKIPPED -> palette.textMuted
                                                OccurrenceStatus.DUE -> palette.textPrimary
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                InstrumentDivider(subtle = true)
            }

            Column(modifier = Modifier.fillMaxWidth()) {
                MoneyField(
                    value = amountText,
                    onValueChange = { amountText = it },
                    label = "Importe previsto",
                    large = true,
                )

                // Pregunta el alcance ANTES de aplicar un cambio de precio.
                AnimatedVisibility(
                    visible = amountChanged,
                    enter = InstrumentMotion.expandEnter(animationsOn),
                    exit = InstrumentMotion.collapseExit(animationsOn),
                ) {
                    Column(
                        modifier = Modifier.padding(top = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            "Aplicar nuevo importe a:",
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.textSecondary,
                        )
                        SegmentedControl(
                            options = listOf(
                                SeriesAmountScope.CURRENT to "Este y siguientes",
                                SeriesAmountScope.NEXT to "Desde el próximo",
                            ),
                            selected = amountScope,
                            onSelect = { amountScope = it },
                        )
                    }
                }
            }

            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Nombre") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(palette.radiusBase),
            )

            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedTextField(
                        value = dueDayText,
                        onValueChange = { if (it.length <= 2 && it.all(Char::isDigit)) dueDayText = it },
                        label = { Text("Día del mes") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(palette.radiusBase),
                    )
                    Column(modifier = Modifier.weight(2f)) {
                        Text("Frecuencia", style = MaterialTheme.typography.bodySmall, color = palette.textMuted)
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            val freqs = listOf(
                                RecurrenceFrequency.MONTHLY to "Mensual",
                                RecurrenceFrequency.QUARTERLY to "Trimestral",
                                RecurrenceFrequency.YEARLY to "Anual",
                                RecurrenceFrequency.CUSTOM to "Personalizada",
                                RecurrenceFrequency.ONCE to "Puntual",
                            )
                            freqs.forEach { (freq, label) ->
                                InstrumentChip(
                                    selected = frequency == freq,
                                    onClick = { frequency = freq },
                                    label = label,
                                )
                            }
                        }
                    }
                }

                AnimatedVisibility(
                    visible = frequency == RecurrenceFrequency.YEARLY,
                    enter = InstrumentMotion.expandEnter(animationsOn),
                    exit = InstrumentMotion.collapseExit(animationsOn),
                ) {
                    Box(modifier = Modifier.padding(top = 12.dp)) {
                        AnnualMonthPicker(
                            selectedMonth = annualMonth,
                            onSelectMonth = { annualMonth = it },
                        )
                    }
                }

                AnimatedVisibility(
                    visible = frequency == RecurrenceFrequency.CUSTOM,
                    enter = InstrumentMotion.expandEnter(animationsOn),
                    exit = InstrumentMotion.collapseExit(animationsOn),
                ) {
                    Box(modifier = Modifier.padding(top = 12.dp)) {
                        CustomRecurrencePicker(
                            intervalText = customIntervalText,
                            onIntervalTextChange = { customIntervalText = it },
                            unit = customUnit,
                            onSelectUnit = { customUnit = it },
                        )
                    }
                }
            }

            if (frequency == RecurrenceFrequency.RRULE) {
                Text(
                    text = "Regla avanzada (RRULE) · cambia de frecuencia si deseas sustituirla.",
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.textMuted,
                )
            }

            if (categories.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Categoría", style = MaterialTheme.typography.bodySmall, color = palette.textMuted)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        categories.forEach { cat ->
                            InstrumentChip(
                                selected = categoryId == cat.id,
                                onClick = { categoryId = cat.id },
                                leadingIcon = {
                                    Icon(
                                        imageVector = CategoryIcons.resolve(cat.icon, cat.name),
                                        contentDescription = null,
                                        tint = if (categoryId == cat.id) palette.accentText else palette.categoryToneColor(cat.tone),
                                        modifier = Modifier.size(16.dp),
                                    )
                                },
                                label = Categories.label(cat.name, AppLanguage.ES),
                            )
                        }
                    }
                }
            }

            InstrumentDivider(subtle = true)
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Aviso antes del cobro", style = MaterialTheme.typography.bodyMedium, color = palette.textPrimary)
                    InstrumentSwitch(checked = reminderEnabled, onCheckedChange = { reminderEnabled = it })
                }
                AnimatedVisibility(
                    visible = reminderEnabled,
                    enter = InstrumentMotion.expandEnter(animationsOn),
                    exit = InstrumentMotion.collapseExit(animationsOn),
                ) {
                    OutlinedTextField(
                        value = reminderDaysText,
                        onValueChange = { if (it.length <= 2 && it.all(Char::isDigit)) reminderDaysText = it },
                        label = { Text("Días antes") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 10.dp),
                        shape = RoundedCornerShape(palette.radiusBase),
                    )
                }
            }
            InstrumentDivider(subtle = true)

            OutlinedTextField(
                value = notes,
                onValueChange = { notes = it },
                label = { Text("Notas") },
                modifier = Modifier.fillMaxWidth(),
                minLines = 2,
                shape = RoundedCornerShape(palette.radiusBase),
            )

            // Collapsible contract metadata: payment method, commitment date, cancellation link.
            val contractPreview =
                buildList {
                    paymentMethod?.let { add(paymentMethodLabel(it)) }
                    commitmentStatus?.let { status ->
                        when (status.kind) {
                            CommitmentKind.ACTIVE -> add("Permanencia hasta ${formatDateWithYear(status.endDate)}")
                            CommitmentKind.ENDING -> add("Permanencia: ${status.daysLeft} d")
                            CommitmentKind.ENDED -> add("Sin permanencia")
                        }
                    }
                    if (normalizedCancellationUrl != null) add("Con enlace")
                }.joinToString(" · ").ifEmpty { "Método de pago, permanencia, enlace de baja" }

            InstrumentDivider(subtle = true)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .clickable { showContract = !showContract },
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Datos de contrato", style = MaterialTheme.typography.bodyMedium, color = palette.textPrimary)
                    if (!showContract) {
                        Text(
                            contractPreview,
                            style = MonoCaptionStyle,
                            color = if (commitmentStatus?.kind == CommitmentKind.ENDING) palette.statusWarning else palette.textMuted,
                        )
                    }
                }
                Icon(
                    imageVector = if (showContract) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                    contentDescription = null,
                    tint = palette.textMuted,
                )
            }
            AnimatedVisibility(
                visible = showContract,
                enter = InstrumentMotion.expandEnter(animationsOn),
                exit = InstrumentMotion.collapseExit(animationsOn),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Método de pago", style = MaterialTheme.typography.bodySmall, color = palette.textMuted)
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            PaymentMethod.entries.forEach { method ->
                                val selected = paymentMethod == method
                                InstrumentChip(
                                    selected = selected,
                                    onClick = { paymentMethod = if (selected) null else method },
                                    label = paymentMethodLabel(method),
                                )
                            }
                        }
                    }
                    OutlinedTextField(
                        value = paymentMethodDetail,
                        onValueChange = { if (it.length <= ExpenseDetailsHelper.PAYMENT_METHOD_DETAIL_MAX_LENGTH) paymentMethodDetail = it },
                        label = { Text("Detalle (ej. últimos 4 dígitos)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(palette.radiusBase),
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Button(
                                onClick = { showCommitmentPicker = true },
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                                shape = RoundedCornerShape(palette.radiusBase),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = palette.surfaceVariant,
                                    contentColor = palette.textPrimary,
                                ),
                            ) {
                                Text(
                                    commitmentEndDate?.let { "Permanencia: ${formatDateWithYear(it)}" }
                                        ?: "Fin de la permanencia",
                                )
                            }
                            if (commitmentEndDate != null) {
                                TextButton(
                                    onClick = { commitmentEndDate = null },
                                    modifier = Modifier.heightIn(min = 48.dp),
                                ) {
                                    Text("Quitar", color = palette.textMuted)
                                }
                            }
                        }
                        if (commitmentStatus != null) {
                            val hint =
                                when (commitmentStatus.kind) {
                                    CommitmentKind.ACTIVE -> "Permanencia hasta el ${formatDateWithYear(commitmentStatus.endDate)}"

                                    CommitmentKind.ENDED -> "Sin permanencia desde el ${formatDateWithYear(commitmentStatus.endDate)}"

                                    CommitmentKind.ENDING -> {
                                        when (commitmentStatus.daysLeft) {
                                            0 -> "La permanencia acaba hoy"
                                            1 -> "La permanencia acaba mañana (${formatDateWithYear(commitmentStatus.endDate)})"
                                            else -> "La permanencia acaba en ${commitmentStatus.daysLeft} días (${formatDateWithYear(commitmentStatus.endDate)})"
                                        }
                                    }
                                }
                            Text(
                                hint,
                                style = MonoCaptionStyle,
                                color = if (commitmentStatus.kind == CommitmentKind.ENDING) palette.statusWarning else palette.textMuted,
                            )
                        }
                    }
                    OutlinedTextField(
                        value = cancellationUrl,
                        onValueChange = { cancellationUrl = it },
                        label = { Text("Enlace para darse de baja") },
                        placeholder = { Text("netflix.com/cancelplan") },
                        singleLine = true,
                        isError = !cancellationUrlValid,
                        supportingText =
                        if (!cancellationUrlValid) {
                            { Text("Escribe un enlace web, por ejemplo netflix.com/cancelplan.") }
                        } else {
                            null
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(palette.radiusBase),
                    )
                    if (normalizedCancellationUrl != null) {
                        TextButton(
                            onClick = { runCatching { uriHandler.openUri(normalizedCancellationUrl) } },
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp), tint = palette.accentText)
                            Spacer(Modifier.width(6.dp))
                            Text("Darse de baja", color = palette.accentText)
                        }
                    }
                }
            }

            if (!cancellationUrlValid) {
                Text(
                    text = "Revisa el enlace de baja en Datos de contrato.",
                    style = MonoCaptionStyle,
                    color = palette.statusError,
                )
            }

            Button(
                onClick = {
                    val safeAmount = parsedAmount?.takeIf { it > 0.0 } ?: currentAmount
                    val safeDay = dueDayText.toIntOrNull()?.coerceIn(1, 31) ?: template.dueDay
                    val remDays = reminderDaysText.toIntOrNull()?.coerceIn(0, 60) ?: 3
                    val sanitized =
                        ExpenseDetailsHelper.sanitize(
                            notes = notes,
                            cancellationUrl = cancellationUrl,
                            commitmentEndDate = commitmentEndDate,
                            paymentMethod = paymentMethod,
                            paymentMethodDetail = paymentMethodDetail,
                        )
                    onSave(
                        if (amountChanged) amountScope else null,
                        if (amountChanged) safeAmount else null,
                    ) { prev ->
                        prev.copy(
                            name = name.trim().ifEmpty { prev.name },
                            amount = if (amountChanged) safeAmount else prev.amount,
                            dueDay = safeDay,
                            categoryId = categoryId,
                            recurrence = buildCoherentRecurrenceRule(
                                frequency = frequency,
                                annualMonth = annualMonth,
                                customInterval = customIntervalText.toIntOrNull(),
                                customUnit = customUnit,
                                existingRrule = prev.recurrence.rrule,
                            ),
                            // M11: guarda siempre el ajuste explícito para que desactivar una serie anule el global.
                            reminder = ExpenseReminderSettings(enabled = reminderEnabled, daysBeforeCharge = remDays),
                            notes = sanitized.notes,
                            cancellationUrl = sanitized.cancellationUrl,
                            commitmentEndDate = sanitized.commitmentEndDate,
                            paymentMethod = sanitized.paymentMethod,
                            paymentMethodDetail = sanitized.paymentMethodDetail,
                        )
                    }
                    onDismiss()
                },
                enabled = cancellationUrlValid,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp),
                shape = RoundedCornerShape(palette.radiusBase),
                colors = ButtonDefaults.buttonColors(
                    containerColor = palette.accent,
                    contentColor = palette.onAccent,
                ),
            ) {
                Text("Guardar cambios", style = MaterialTheme.typography.labelLarge)
            }

            InstrumentDivider(modifier = Modifier.padding(vertical = 4.dp))

            // Ciclo de vida: Pausar / Finalizar solo para recurrentes (o puntuales ya pausados/finalizados para poder recuperarlos).
            if (isRecurring || isPaused || hasEndDate) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(
                        onClick = {
                            if (isPaused) onResume() else onPause(today, null)
                            onDismiss()
                        },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                        shape = RoundedCornerShape(palette.radiusBase),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = palette.surfaceVariant,
                            contentColor = palette.textPrimary,
                        ),
                    ) {
                        Text(if (isPaused) "Reanudar" else "Pausar")
                    }
                    Button(
                        onClick = {
                            if (hasEndDate) onEndSeries(null) else onEndSeries(today)
                            onDismiss()
                        },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                        shape = RoundedCornerShape(palette.radiusBase),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = palette.surfaceVariant,
                            contentColor = palette.textPrimary,
                        ),
                    ) {
                        Text(if (hasEndDate) "Reactivar" else "Finalizar hoy")
                    }
                }
            }

            // Acción destructiva aislada visualmente al final.
            Spacer(Modifier.height(6.dp))
            TextButton(
                onClick = { confirmDelete = true },
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) {
                Text("Eliminar serie", color = palette.statusError, style = MaterialTheme.typography.labelLarge)
            }
        }
    }

    if (showCommitmentPicker) {
        val initialMillis =
            runCatching {
                LocalDate.parse(commitmentEndDate ?: today).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
            }.getOrDefault(System.currentTimeMillis())
        val pickerState = rememberDatePickerState(initialSelectedDateMillis = initialMillis)
        DatePickerDialog(
            onDismissRequest = { showCommitmentPicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        pickerState.selectedDateMillis?.let { millis ->
                            commitmentEndDate = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate().toString()
                        }
                        showCommitmentPicker = false
                    },
                ) { Text("Guardar", color = palette.accentText) }
            },
            dismissButton = {
                TextButton(onClick = { showCommitmentPicker = false }) { Text("Cancelar", color = palette.textSecondary) }
            },
        ) {
            DatePicker(state = pickerState, colors = instrumentDatePickerColors())
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            containerColor = palette.surfaceVariant,
            title = { Text("¿Eliminar «${template.name}»?", color = palette.textPrimary) },
            text = {
                Text(
                    "Se eliminarán los cobros futuros de esta serie. Podrás deshacer justo después.",
                    color = palette.textSecondary,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmDelete = false
                        onDelete()
                        onDismiss()
                    },
                ) {
                    Text("Eliminar", color = palette.statusError)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) {
                    Text("Cancelar", color = palette.textPrimary)
                }
            },
        )
    }
}

private data class SeriesSummaryData(
    val annualCost: Double,
    val nextDueDate: String?,
    val pauseResumesOn: String?,
    val chargeHistory: List<ChargeHistoryEntry>,
    val meanPaid: Double?,
    val meanDiff: Double,
    val priceHistory: List<PriceHistoryEntry>,
)

private fun paymentMethodLabel(method: PaymentMethod): String = when (method) {
    PaymentMethod.CARD -> "Tarjeta"
    PaymentMethod.DIRECT_DEBIT -> "Domiciliación"
    PaymentMethod.TRANSFER -> "Transferencia"
    PaymentMethod.CASH -> "Efectivo"
    PaymentMethod.BIZUM -> "Bizum"
    PaymentMethod.PAYPAL -> "PayPal"
    PaymentMethod.OTHER -> "Otro"
}
