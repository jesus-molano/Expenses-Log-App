package dev.jesusmolano.expenselog.feature.mes

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import dev.jesusmolano.expenselog.core.capture.LocalParser
import dev.jesusmolano.expenselog.core.domain.Calendar
import dev.jesusmolano.expenselog.core.domain.Categories
import dev.jesusmolano.expenselog.core.model.AppLanguage
import dev.jesusmolano.expenselog.core.model.DraftExpense
import dev.jesusmolano.expenselog.core.model.ExpenseCategory
import dev.jesusmolano.expenselog.core.model.ExpenseReminderSettings
import dev.jesusmolano.expenselog.core.model.OccurrenceStatus
import dev.jesusmolano.expenselog.core.model.RecurrenceFrequency
import dev.jesusmolano.expenselog.core.model.RecurrenceRule
import dev.jesusmolano.expenselog.core.util.MoneyMath
import dev.jesusmolano.expenselog.data.AddExpenseDraftState
import dev.jesusmolano.expenselog.ui.components.InstrumentPanel
import dev.jesusmolano.expenselog.ui.components.InstrumentSheet
import dev.jesusmolano.expenselog.ui.components.MoneyField
import dev.jesusmolano.expenselog.ui.components.SheetTitle
import dev.jesusmolano.expenselog.ui.theme.InstrumentHaptics
import dev.jesusmolano.expenselog.ui.theme.LocalInstrumentPalette
import java.time.LocalDate

private val MONTH_SHORT = listOf("Ene", "Feb", "Mar", "Abr", "May", "Jun", "Jul", "Ago", "Sep", "Oct", "Nov", "Dic")

/**
 * Alta unificada: Importe → Nombre → Día/frecuencia/mes anual (H5) → Categoría real de `PRESETS` (H8) → Más opciones.
 */
@Composable
fun AddExpenseSheet(
    draft: AddExpenseDraftState,
    categories: List<ExpenseCategory>,
    today: String,
    onDraftChange: ((AddExpenseDraftState) -> AddExpenseDraftState) -> Unit,
    onClearDraft: () -> Unit,
    onSave: (DraftExpense, OccurrenceStatus) -> Unit,
    onDismiss: () -> Unit,
    voiceSlot: (@Composable (onTranscript: (String) -> Unit) -> Unit)? = null,
    aiSlot: (@Composable (inputText: String, onParsed: (DraftExpense) -> Unit) -> Unit)? = null,
) {
    val palette = LocalInstrumentPalette.current
    val view = LocalView.current
    var showMore by remember { mutableStateOf(draft.notes.isNotBlank() || draft.reminderEnabled) }
    var parseFeedback by remember { mutableStateOf<String?>(null) }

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
        val first = parsed.drafts.firstOrNull()?.draft
        if (first != null) {
            applyParsedDraft(first, raw)
            parseFeedback = "Detectado: ${first.name} · ${MoneyMath.formatEur(first.amount)}"
            InstrumentHaptics.select(view)
        } else {
            parseFeedback = "No se detectó un gasto; rellena los campos abajo."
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
                trailing = {
                    if (draft.amountText.isNotBlank() || draft.name.isNotBlank()) {
                        TextButton(onClick = onClearDraft) {
                            Text("Limpiar", color = palette.textMuted)
                        }
                    }
                },
            )
        },
    ) {
        Column(
            modifier =
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            InstrumentPanel(elevated = true) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedTextField(
                            value = draft.quickCaptureText,
                            onValueChange = { text -> onDraftChange { it.copy(quickCaptureText = text) } },
                            placeholder = { Text("Ej.: Luz 62€ el día 14", style = MaterialTheme.typography.bodySmall) },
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
                                Text("Rellenar", color = palette.accentText)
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
                        val freqs =
                            listOf(
                                RecurrenceFrequency.MONTHLY to "Mensual",
                                RecurrenceFrequency.QUARTERLY to "Trimestral",
                                RecurrenceFrequency.YEARLY to "Anual",
                                RecurrenceFrequency.CUSTOM to "Personalizada",
                                RecurrenceFrequency.ONCE to "Puntual",
                            )
                        freqs.forEach { (freq, label) ->
                            FilterChip(
                                selected = draft.frequency == freq,
                                onClick = {
                                    onDraftChange {
                                        val monthVal =
                                            if (freq == RecurrenceFrequency.YEARLY) {
                                                it.annualMonth ?: Calendar.parseDate(it.startDate).monthValue
                                            } else {
                                                it.annualMonth
                                            }
                                        it.copy(frequency = freq, annualMonth = monthVal)
                                    }
                                },
                                label = { Text(label) },
                                colors =
                                FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = palette.surfaceVariant,
                                    selectedLabelColor = palette.accentText,
                                ),
                            )
                        }
                    }
                }
            }

            // H5: selector de mes cuando la frecuencia es anual.
            if (draft.frequency == RecurrenceFrequency.YEARLY) {
                val activeMonth = draft.annualMonth ?: Calendar.parseDate(draft.startDate).monthValue
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Mes del cobro anual", style = MaterialTheme.typography.bodySmall, color = palette.textMuted)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        MONTH_SHORT.forEachIndexed { idx, label ->
                            val monthNum = idx + 1
                            FilterChip(
                                selected = activeMonth == monthNum,
                                onClick = { onDraftChange { it.copy(annualMonth = monthNum) } },
                                label = { Text(label) },
                                colors =
                                FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = palette.surfaceVariant,
                                    selectedLabelColor = palette.accentText,
                                ),
                            )
                        }
                    }
                }
            }

            // H8: usa exactamente `Categories.PRESETS` + personalizadas para evitar caer en «General».
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Categoría", style = MaterialTheme.typography.bodySmall, color = palette.textMuted)
                val catNames =
                    remember(categories) {
                        (categories.map { it.name } + Categories.PRESETS.map { it.name }).distinct()
                    }
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    catNames.forEach { catName ->
                        FilterChip(
                            selected = draft.categoryName == catName,
                            onClick = { onDraftChange { it.copy(categoryName = catName) } },
                            label = { Text(Categories.label(catName, AppLanguage.ES)) },
                            colors =
                            FilterChipDefaults.filterChipColors(
                                selectedContainerColor = palette.surfaceVariant,
                                selectedLabelColor = palette.accentText,
                            ),
                        )
                    }
                }
            }

            InstrumentPanel {
                Row(
                    modifier =
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clickable { showMore = !showMore }
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Más opciones", style = MaterialTheme.typography.bodyMedium, color = palette.textPrimary)
                    Text(if (showMore) "Ocultar" else "Mostrar", style = MaterialTheme.typography.bodySmall, color = palette.accentText)
                }
                if (showMore) {
                    Column(
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("Aviso antes del cobro", style = MaterialTheme.typography.bodyMedium, color = palette.textPrimary)
                            Switch(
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
                            Switch(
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
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f).heightIn(min = 52.dp),
                    shape = RoundedCornerShape(palette.radiusBase),
                    border = BorderStroke(1.dp, palette.borderControl),
                ) {
                    Text("Guardar borrador", color = palette.textPrimary, maxLines = 1)
                }
                Button(
                    onClick = {
                        val amt = amountValue ?: return@Button
                        val cleanName = draft.name.trim()
                        if (cleanName.isEmpty()) return@Button
                        val baseDate = Calendar.parseDate(draft.startDate.ifBlank { today })
                        val targetMonth =
                            if (draft.frequency == RecurrenceFrequency.YEARLY) {
                                (draft.annualMonth ?: baseDate.monthValue).coerceIn(1, 12)
                            } else {
                                baseDate.monthValue
                            }
                        val todayDate = LocalDate.parse(today)
                        val resolvedYear =
                            if (draft.frequency == RecurrenceFrequency.YEARLY && targetMonth < todayDate.monthValue) {
                                todayDate.year + 1
                            } else {
                                baseDate.year
                            }
                        val clampedDay = draft.dueDay.coerceIn(1, LocalDate.of(resolvedYear, targetMonth, 1).lengthOfMonth())
                        val resolvedStartDate = LocalDate.of(resolvedYear, targetMonth, clampedDay).toString()
                        val rule =
                            RecurrenceRule(
                                frequency = draft.frequency,
                                interval = draft.interval,
                                unit = draft.unit,
                                rrule = draft.rrule,
                                annualMonth = if (draft.frequency == RecurrenceFrequency.YEARLY) targetMonth else null,
                            )
                        val built =
                            DraftExpense(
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
                    colors =
                    ButtonDefaults.buttonColors(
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
