package dev.jesusmolano.expenselog.feature.mes

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import dev.jesusmolano.expenselog.core.capture.CaptureCommands
import dev.jesusmolano.expenselog.core.capture.CaptureIntent
import dev.jesusmolano.expenselog.core.capture.CapturedDraft
import dev.jesusmolano.expenselog.core.capture.CommandIssue
import dev.jesusmolano.expenselog.core.capture.LocalParser
import dev.jesusmolano.expenselog.core.capture.ResolvedCaptureCommand
import dev.jesusmolano.expenselog.core.domain.Calendar
import dev.jesusmolano.expenselog.core.domain.Categories
import dev.jesusmolano.expenselog.core.model.AppLanguage
import dev.jesusmolano.expenselog.core.model.CustomRecurrenceUnit
import dev.jesusmolano.expenselog.core.model.DraftExpense
import dev.jesusmolano.expenselog.core.model.ExpenseCategory
import dev.jesusmolano.expenselog.core.model.ExpenseReminderSettings
import dev.jesusmolano.expenselog.core.model.ExpenseStore
import dev.jesusmolano.expenselog.core.model.OccurrenceStatus
import dev.jesusmolano.expenselog.core.model.RecurrenceFrequency
import dev.jesusmolano.expenselog.core.model.RecurrenceRule
import dev.jesusmolano.expenselog.core.util.MoneyMath
import dev.jesusmolano.expenselog.data.AddExpenseDraftState
import dev.jesusmolano.expenselog.ui.components.CategoryIcons
import dev.jesusmolano.expenselog.ui.components.InstrumentCheckbox
import dev.jesusmolano.expenselog.ui.components.InstrumentChip
import dev.jesusmolano.expenselog.ui.components.InstrumentDivider
import dev.jesusmolano.expenselog.ui.components.InstrumentSheet
import dev.jesusmolano.expenselog.ui.components.InstrumentSwitch
import dev.jesusmolano.expenselog.ui.components.MoneyField
import dev.jesusmolano.expenselog.ui.components.SheetTitle
import dev.jesusmolano.expenselog.ui.components.formatShortDate
import dev.jesusmolano.expenselog.ui.theme.InstrumentHaptics
import dev.jesusmolano.expenselog.ui.theme.InstrumentMotion
import dev.jesusmolano.expenselog.ui.theme.LocalAnimationsOn
import dev.jesusmolano.expenselog.ui.theme.LocalInstrumentPalette
import dev.jesusmolano.expenselog.ui.theme.MonoCaptionStyle
import java.time.LocalDate

/**
 * Alta unificada sin cajas anidadas: captura rápida con voz/IA opcional, soporte multi-gasto
 * (`drafts.size > 1`), comandos rápidos (`CaptureCommands`: pagar, saltar, mover) y formulario
 * manual con `Categories.PRESETS` reales y borrador persistido.
 */
@Composable
fun AddExpenseSheet(
    store: ExpenseStore,
    viewMonthId: String,
    draft: AddExpenseDraftState,
    categories: List<ExpenseCategory>,
    today: String,
    onDraftChange: ((AddExpenseDraftState) -> AddExpenseDraftState) -> Unit,
    onClearDraft: () -> Unit,
    onSave: (DraftExpense, OccurrenceStatus) -> Unit,
    onSaveMultiple: (List<DraftExpense>, OccurrenceStatus) -> Unit,
    onExecuteCommands: (List<Pair<ResolvedCaptureCommand, Boolean>>) -> Unit,
    onDismiss: () -> Unit,
    voiceSlot: (@Composable (onTranscript: (String) -> Unit) -> Unit)? = null,
    aiSlot: (@Composable (inputText: String, onParsed: (DraftExpense) -> Unit) -> Unit)? = null,
) {
    val palette = LocalInstrumentPalette.current
    val view = LocalView.current
    val animationsOn = LocalAnimationsOn.current
    var showMore by remember { mutableStateOf(draft.notes.isNotBlank() || draft.reminderEnabled) }
    var parseFeedback by remember { mutableStateOf<String?>(null) }
    var parsedMultiDrafts by remember { mutableStateOf<List<CapturedDraft>>(emptyList()) }
    var lastMultiDrafts by remember { mutableStateOf<List<CapturedDraft>>(emptyList()) }
    val selectedDraftIndices = remember { mutableStateMapOf<Int, Boolean>() }
    var parsedCommands by remember { mutableStateOf<List<ResolvedCaptureCommand>>(emptyList()) }
    var lastCommands by remember { mutableStateOf<List<ResolvedCaptureCommand>>(emptyList()) }
    val moveSeriesFlags = remember { mutableStateMapOf<Int, Boolean>() }
    val chosenTemplateIds = remember { mutableStateMapOf<Int, String>() }
    var customIntervalText by remember { mutableStateOf((draft.interval ?: 2).coerceAtLeast(1).toString()) }

    LaunchedEffect(parsedCommands) {
        if (parsedCommands.isNotEmpty()) lastCommands = parsedCommands
    }
    LaunchedEffect(parsedMultiDrafts) {
        if (parsedMultiDrafts.size > 1) lastMultiDrafts = parsedMultiDrafts
    }

    LaunchedEffect(draft.interval) {
        draft.interval?.let { value ->
            val normalized = value.coerceAtLeast(1).toString()
            if (customIntervalText != normalized && customIntervalText.toIntOrNull() != value) {
                customIntervalText = normalized
            }
        }
    }

    val applyParsedDraft: (DraftExpense, String?) -> Unit = { parsedDraft, rawText ->
        val resolvedStart = parsedDraft.startDate ?: today
        val resolvedAnnualMonth =
            parsedDraft.recurrence.annualMonth
                ?: if (parsedDraft.recurrence.frequency == RecurrenceFrequency.YEARLY) {
                    Calendar.parseDate(resolvedStart).monthValue
                } else {
                    null
                }
        onDraftChange {
            it.copy(
                amountText = MoneyMath.formatInput(parsedDraft.amount),
                name = parsedDraft.name,
                dueDay = parsedDraft.dueDay,
                startDate = resolvedStart,
                categoryName = parsedDraft.categoryName,
                frequency = parsedDraft.recurrence.frequency,
                annualMonth = resolvedAnnualMonth,
                interval = parsedDraft.recurrence.interval,
                unit = parsedDraft.recurrence.unit,
                rrule = parsedDraft.recurrence.rrule,
                quickCaptureText = rawText ?: it.quickCaptureText,
            )
        }
    }

    val applyQuickText: (String) -> Unit = { raw ->
        val parsed = LocalParser.parse(raw, today)
        parsedMultiDrafts = emptyList()
        selectedDraftIndices.clear()
        parsedCommands = emptyList()
        moveSeriesFlags.clear()
        chosenTemplateIds.clear()

        when {
            parsed.commands.isNotEmpty() -> {
                parsedCommands = parsed.commands.map { cmd ->
                    CaptureCommands.resolve(cmd, store, today, viewMonthId, AppLanguage.ES)
                }
                parseFeedback = if (parsedCommands.size == 1) {
                    "1 acción detectada"
                } else {
                    "${parsedCommands.size} acciones detectadas"
                }
                InstrumentHaptics.select(view)
            }

            parsed.drafts.size > 1 -> {
                parsedMultiDrafts = parsed.drafts
                parsed.drafts.indices.forEach { selectedDraftIndices[it] = true }
                parseFeedback = "${parsed.drafts.size} gastos detectados"
                InstrumentHaptics.select(view)
            }

            parsed.drafts.size == 1 -> {
                val first = parsed.drafts.first().draft
                applyParsedDraft(first, raw)
                parseFeedback = "Detectado: ${first.name} · ${MoneyMath.formatEur(first.amount)}"
                InstrumentHaptics.select(view)
            }

            else -> {
                parseFeedback = "No se detectó un gasto ni acción; rellena los campos abajo."
            }
        }
    }

    val amountValue = MoneyMath.parseMoneyInput(draft.amountText)
    val canSave = amountValue != null && amountValue > 0.0 && draft.name.trim().isNotEmpty()

    InstrumentSheet(
        onDismiss = onDismiss,
        header = {
            SheetTitle(
                title = "Nuevo gasto",
                subtitle = "El borrador se conserva al cerrar",
                showDivider = true,
                trailing = {
                    if (draft.amountText.isNotBlank() || draft.name.isNotBlank() || draft.quickCaptureText.isNotBlank()) {
                        TextButton(
                            onClick = {
                                onClearDraft()
                                parsedMultiDrafts = emptyList()
                                parsedCommands = emptyList()
                                parseFeedback = null
                            },
                        ) { Text("Limpiar", color = palette.textMuted) }
                    }
                },
            )
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 14.dp)
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Agrupa la captura rápida y sus vistas previas para que los huecos animen sin saltos.
            Column(modifier = Modifier.fillMaxWidth()) {
                // Banda plana sin borde para captura rápida (voz/texto/IA).
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(palette.radiusBase))
                        .background(palette.surfaceVariant)
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedTextField(
                            value = draft.quickCaptureText,
                            onValueChange = { text -> onDraftChange { it.copy(quickCaptureText = text) } },
                            placeholder = { Text("Ej.: Luz 62€ el 14 · o «pagué el gimnasio»", style = MaterialTheme.typography.bodySmall) },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(palette.radiusBase),
                        )
                        if (voiceSlot != null) {
                            Spacer(Modifier.width(6.dp))
                            voiceSlot { transcript ->
                                onDraftChange { it.copy(quickCaptureText = transcript) }
                                applyQuickText(transcript)
                            }
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (parseFeedback != null) {
                            Text(
                                parseFeedback!!,
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.textSecondary,
                                modifier = Modifier.weight(1f),
                            )
                        } else {
                            Spacer(Modifier.weight(1f))
                        }
                        if (draft.quickCaptureText.isNotBlank()) {
                            TextButton(onClick = { applyQuickText(draft.quickCaptureText) }) {
                                Text("Interpretar", color = palette.accentText)
                            }
                        }
                    }
                    if (aiSlot != null && draft.quickCaptureText.isNotBlank()) {
                        aiSlot(draft.quickCaptureText) { aiDraft ->
                            applyParsedDraft(aiDraft, null)
                            parseFeedback = "Sugerido por IA local: ${aiDraft.name}"
                        }
                    }
                }

                // Vista previa de comandos detectados (`CaptureCommands`).
                AnimatedVisibility(
                    visible = parsedCommands.isNotEmpty(),
                    enter = InstrumentMotion.expandEnter(animationsOn),
                    exit = InstrumentMotion.collapseExit(animationsOn),
                ) {
                    Column(
                        modifier = Modifier.padding(top = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        val shownCommands = parsedCommands.ifEmpty { lastCommands }
                        Text("Acciones detectadas", style = MaterialTheme.typography.titleSmall, color = palette.textPrimary)
                        shownCommands.forEachIndexed { idx, resolved ->
                            val effectiveResolved = chosenTemplateIds[idx]?.let { tplId ->
                                CaptureCommands.resolve(resolved.command, store, today, viewMonthId, AppLanguage.ES, templateId = tplId)
                            } ?: resolved
                            val title = when (effectiveResolved.command.intent) {
                                CaptureIntent.PAY -> "Marcar pagado: ${effectiveResolved.occurrence?.template?.name ?: effectiveResolved.command.target}"
                                CaptureIntent.SKIP -> "Saltar: ${effectiveResolved.occurrence?.template?.name ?: effectiveResolved.command.target}"
                                CaptureIntent.MOVE -> "Mover: ${effectiveResolved.occurrence?.template?.name ?: effectiveResolved.command.target}"
                                else -> effectiveResolved.command.target
                            }
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Text(title, style = MaterialTheme.typography.bodyMedium, color = palette.textPrimary)
                                val meta = buildString {
                                    if (effectiveResolved.amount != null) append(MoneyMath.formatEur(effectiveResolved.amount!!))
                                    if (effectiveResolved.newDueDate != null) {
                                        if (isNotEmpty()) append(" · ")
                                        append("→ ${formatShortDate(effectiveResolved.newDueDate!!)}")
                                    }
                                    if (effectiveResolved.issue != null) {
                                        if (isNotEmpty()) append(" · ")
                                        append(commandIssueLabel(effectiveResolved.issue!!))
                                    }
                                }
                                if (meta.isNotEmpty()) {
                                    Text(
                                        meta,
                                        style = MonoCaptionStyle,
                                        color = if (effectiveResolved.issue != null) palette.statusWarning else palette.statusPaid,
                                    )
                                }
                                if (resolved.issue == CommandIssue.AMBIGUOUS && resolved.candidates.isNotEmpty()) {
                                    Row(
                                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        resolved.candidates.take(4).forEach { candId ->
                                            val candName = store.templates.firstOrNull { it.id == candId }?.name ?: return@forEach
                                            InstrumentChip(
                                                selected = chosenTemplateIds[idx] == candId,
                                                onClick = { chosenTemplateIds[idx] = candId },
                                                label = candName,
                                            )
                                        }
                                    }
                                }
                                if (effectiveResolved.canMoveSeries && effectiveResolved.issue == null) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text("Mover toda la serie", style = MaterialTheme.typography.bodySmall, color = palette.textSecondary)
                                        InstrumentSwitch(
                                            checked = moveSeriesFlags[idx] == true,
                                            onCheckedChange = { moveSeriesFlags[idx] = it },
                                        )
                                    }
                                }
                            }
                            InstrumentDivider(subtle = true)
                        }
                        val runnable = shownCommands.mapIndexedNotNull { idx, rawRes ->
                            val res = chosenTemplateIds[idx]?.let { tplId ->
                                CaptureCommands.resolve(rawRes.command, store, today, viewMonthId, AppLanguage.ES, templateId = tplId)
                            } ?: rawRes
                            if (res.issue == null) res to (moveSeriesFlags[idx] == true) else null
                        }
                        Button(
                            onClick = {
                                InstrumentHaptics.done(view)
                                onExecuteCommands(runnable)
                                onClearDraft()
                                onDismiss()
                            },
                            enabled = runnable.isNotEmpty(),
                            modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp),
                            shape = RoundedCornerShape(palette.radiusBase),
                            colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = palette.onAccent),
                        ) {
                            Text(if (runnable.size == 1) "Aplicar acción" else "Aplicar ${runnable.size} acciones")
                        }
                    }
                }

                // Vista previa multi-gasto (`drafts.size > 1`).
                AnimatedVisibility(
                    visible = parsedMultiDrafts.size > 1,
                    enter = InstrumentMotion.expandEnter(animationsOn),
                    exit = InstrumentMotion.collapseExit(animationsOn),
                ) {
                    Column(
                        modifier = Modifier.padding(top = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        val shownMultiDrafts = if (parsedMultiDrafts.size > 1) parsedMultiDrafts else lastMultiDrafts
                        Text("Varios gastos detectados", style = MaterialTheme.typography.titleSmall, color = palette.textPrimary)
                        shownMultiDrafts.forEachIndexed { idx, captured ->
                            val d = captured.draft
                            val checked = selectedDraftIndices[idx] == true
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        applyParsedDraft(d, null)
                                        parseFeedback = "Editando en formulario: ${d.name}"
                                    },
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                InstrumentCheckbox(
                                    checked = checked,
                                    onCheckedChange = { selectedDraftIndices[idx] = it },
                                    contentDescription = "Incluir ${d.name}",
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(d.name, style = MaterialTheme.typography.bodyMedium, color = palette.textPrimary)
                                    Text(
                                        "Día ${d.dueDay} · ${Categories.label(d.categoryName, AppLanguage.ES)}",
                                        style = MonoCaptionStyle,
                                        color = palette.textMuted,
                                    )
                                }
                                Text(MoneyMath.formatEur(d.amount), style = MonoCaptionStyle, color = palette.textPrimary)
                            }
                            InstrumentDivider(subtle = true)
                        }
                        val chosen = shownMultiDrafts.filterIndexed { idx, _ -> selectedDraftIndices[idx] == true }.map { it.draft }
                        Button(
                            onClick = {
                                InstrumentHaptics.done(view)
                                onSaveMultiple(chosen, if (draft.markInitialPaid) OccurrenceStatus.PAID else OccurrenceStatus.DUE)
                                onClearDraft()
                                onDismiss()
                            },
                            enabled = chosen.isNotEmpty(),
                            modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp),
                            shape = RoundedCornerShape(palette.radiusBase),
                            colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = palette.onAccent),
                        ) {
                            Text("Añadir ${chosen.size} gastos")
                        }
                    }
                }
            }

            MoneyField(
                value = draft.amountText,
                onValueChange = { v -> onDraftChange { it.copy(amountText = v) } },
                label = "Importe",
                large = true,
            )

            OutlinedTextField(
                value = draft.name,
                onValueChange = { v -> onDraftChange { it.copy(name = v) } },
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
                        value = draft.dueDay.toString(),
                        onValueChange = { raw ->
                            val parsed = raw.filter(Char::isDigit).take(2).toIntOrNull()?.coerceIn(1, 31) ?: 1
                            onDraftChange { it.copy(dueDay = parsed) }
                        },
                        label = { Text("Día") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(palette.radiusBase),
                    )
                    Column(modifier = Modifier.weight(2.4f)) {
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
                                    selected = draft.frequency == freq,
                                    onClick = {
                                        onDraftChange {
                                            when (freq) {
                                                RecurrenceFrequency.CUSTOM -> {
                                                    val safeInterval = (it.interval ?: 2).coerceAtLeast(1)
                                                    if (customIntervalText.isBlank()) {
                                                        customIntervalText = safeInterval.toString()
                                                    }
                                                    it.copy(
                                                        frequency = freq,
                                                        interval = safeInterval,
                                                        unit = it.unit ?: CustomRecurrenceUnit.MONTH,
                                                        annualMonth = null,
                                                        rrule = null,
                                                    )
                                                }

                                                RecurrenceFrequency.YEARLY -> {
                                                    it.copy(
                                                        frequency = freq,
                                                        annualMonth = it.annualMonth ?: Calendar.parseDate(it.startDate).monthValue,
                                                        interval = null,
                                                        unit = null,
                                                        rrule = null,
                                                    )
                                                }

                                                else -> {
                                                    it.copy(
                                                        frequency = freq,
                                                        annualMonth = null,
                                                        interval = null,
                                                        unit = null,
                                                        rrule = null,
                                                    )
                                                }
                                            }
                                        }
                                    },
                                    label = label,
                                )
                            }
                        }
                    }
                }

                AnimatedVisibility(
                    visible = draft.frequency == RecurrenceFrequency.YEARLY,
                    enter = InstrumentMotion.expandEnter(animationsOn),
                    exit = InstrumentMotion.collapseExit(animationsOn),
                ) {
                    val activeMonth = draft.annualMonth ?: Calendar.parseDate(draft.startDate).monthValue
                    Box(modifier = Modifier.padding(top = 14.dp)) {
                        AnnualMonthPicker(
                            selectedMonth = activeMonth,
                            onSelectMonth = { monthNum -> onDraftChange { it.copy(annualMonth = monthNum) } },
                        )
                    }
                }

                AnimatedVisibility(
                    visible = draft.frequency == RecurrenceFrequency.CUSTOM,
                    enter = InstrumentMotion.expandEnter(animationsOn),
                    exit = InstrumentMotion.collapseExit(animationsOn),
                ) {
                    Box(modifier = Modifier.padding(top = 14.dp)) {
                        CustomRecurrencePicker(
                            intervalText = customIntervalText,
                            onIntervalTextChange = { cleaned ->
                                customIntervalText = cleaned
                                cleaned.toIntOrNull()?.takeIf { it >= 1 }?.let { parsed ->
                                    onDraftChange { it.copy(interval = parsed) }
                                }
                            },
                            unit = draft.unit ?: CustomRecurrenceUnit.MONTH,
                            onSelectUnit = { selectedUnit -> onDraftChange { it.copy(unit = selectedUnit) } },
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Categoría", style = MaterialTheme.typography.bodySmall, color = palette.textMuted)
                val catNames = remember(categories) {
                    (categories.map { it.name } + Categories.PRESETS.map { it.name }).distinct()
                }
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    catNames.forEach { catName ->
                        val cat = categories.firstOrNull { it.name == catName }
                        val preset = Categories.findPreset(catName)
                        val tone = cat?.tone ?: preset?.tone ?: dev.jesusmolano.expenselog.core.model.CategoryTone.SLATE
                        InstrumentChip(
                            selected = draft.categoryName == catName,
                            onClick = { onDraftChange { it.copy(categoryName = catName) } },
                            leadingIcon = {
                                Icon(
                                    imageVector = CategoryIcons.resolve(cat?.icon ?: preset?.icon, catName),
                                    contentDescription = null,
                                    tint = if (draft.categoryName == catName) palette.accentText else palette.categoryToneColor(tone),
                                    modifier = Modifier.size(16.dp),
                                )
                            },
                            label = Categories.label(catName, AppLanguage.ES),
                        )
                    }
                }
            }

            InstrumentDivider(subtle = true)
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clickable { showMore = !showMore },
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Más opciones", style = MaterialTheme.typography.bodyMedium, color = palette.textPrimary)
                    Text(if (showMore) "Ocultar" else "Mostrar", style = MaterialTheme.typography.bodySmall, color = palette.accentText)
                }
                AnimatedVisibility(
                    visible = showMore,
                    enter = InstrumentMotion.expandEnter(animationsOn),
                    exit = InstrumentMotion.collapseExit(animationsOn),
                ) {
                    Column(
                        modifier = Modifier.padding(top = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("Aviso antes del cobro", style = MaterialTheme.typography.bodyMedium, color = palette.textPrimary)
                            InstrumentSwitch(
                                checked = draft.reminderEnabled,
                                onCheckedChange = { on -> onDraftChange { it.copy(reminderEnabled = on) } },
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("Ya pagado este mes", style = MaterialTheme.typography.bodyMedium, color = palette.textPrimary)
                            InstrumentSwitch(
                                checked = draft.markInitialPaid,
                                onCheckedChange = { on -> onDraftChange { it.copy(markInitialPaid = on) } },
                            )
                        }
                        OutlinedTextField(
                            value = draft.notes,
                            onValueChange = { v -> onDraftChange { it.copy(notes = v) } },
                            label = { Text("Notas") },
                            minLines = 2,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(palette.radiusBase),
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Button(
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f).heightIn(min = 52.dp),
                    shape = RoundedCornerShape(palette.radiusBase),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.surfaceVariant,
                        contentColor = palette.textPrimary,
                    ),
                ) {
                    Text("Guardar borrador", maxLines = 1)
                }
                Button(
                    onClick = {
                        val amt = amountValue ?: return@Button
                        val cleanName = draft.name.trim()
                        if (cleanName.isEmpty()) return@Button
                        val baseDate = Calendar.parseDate(draft.startDate.ifBlank { today })
                        val targetMonth = if (draft.frequency == RecurrenceFrequency.YEARLY) {
                            (draft.annualMonth ?: baseDate.monthValue).coerceIn(1, 12)
                        } else {
                            baseDate.monthValue
                        }
                        val todayDate = LocalDate.parse(today)
                        val resolvedYear = if (draft.frequency == RecurrenceFrequency.YEARLY && targetMonth < todayDate.monthValue) {
                            todayDate.year + 1
                        } else {
                            baseDate.year
                        }
                        val clampedDay = draft.dueDay.coerceIn(1, LocalDate.of(resolvedYear, targetMonth, 1).lengthOfMonth())
                        val resolvedStartDate = LocalDate.of(resolvedYear, targetMonth, clampedDay).toString()
                        val rule = buildCoherentRecurrenceRule(
                            frequency = draft.frequency,
                            annualMonth = if (draft.frequency == RecurrenceFrequency.YEARLY) targetMonth else null,
                            customInterval = customIntervalText.toIntOrNull() ?: draft.interval,
                            customUnit = draft.unit,
                            existingRrule = draft.rrule,
                        )
                        val built = DraftExpense(
                            name = cleanName,
                            description = draft.description,
                            amount = amt,
                            categoryName = draft.categoryName,
                            dueDay = draft.dueDay,
                            startDate = resolvedStartDate,
                            recurrence = rule,
                            reminder = if (draft.reminderEnabled) ExpenseReminderSettings(true, draft.reminderDaysBefore) else null,
                            notes = draft.notes.takeIf { it.isNotBlank() },
                        )
                        InstrumentHaptics.done(view)
                        onSave(built, if (draft.markInitialPaid) OccurrenceStatus.PAID else OccurrenceStatus.DUE)
                        onClearDraft()
                        onDismiss()
                    },
                    enabled = canSave,
                    modifier = Modifier.weight(1f).heightIn(min = 52.dp),
                    shape = RoundedCornerShape(palette.radiusBase),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.accent,
                        contentColor = palette.onAccent,
                    ),
                ) {
                    Text("Añadir gasto", style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

private fun commandIssueLabel(issue: CommandIssue): String = when (issue) {
    CommandIssue.NOT_FOUND -> "No encontrado"
    CommandIssue.AMBIGUOUS -> "Elige cuál es"
    CommandIssue.NO_OCCURRENCE -> "Sin cobro cercano"
    CommandIssue.ALREADY_PAID -> "Ya estaba pagado"
    CommandIssue.ALREADY_SKIPPED -> "Ya estaba saltado"
    CommandIssue.SAME_DATE -> "Misma fecha"
    CommandIssue.MISSING_DATE -> "Falta la fecha"
    CommandIssue.CLOSED_MONTH -> "Mes cerrado"
    CommandIssue.TOO_FAR -> "Fuera de rango"
}
