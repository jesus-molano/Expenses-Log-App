package dev.jesusmolano.expenselog.feature.mes

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.unit.dp
import dev.jesusmolano.expenselog.core.commands.SeriesAmountScope
import dev.jesusmolano.expenselog.core.domain.Calendar
import dev.jesusmolano.expenselog.core.domain.Categories
import dev.jesusmolano.expenselog.core.domain.Recurrence
import dev.jesusmolano.expenselog.core.model.AppLanguage
import dev.jesusmolano.expenselog.core.model.CustomRecurrenceUnit
import dev.jesusmolano.expenselog.core.model.ExpenseCategory
import dev.jesusmolano.expenselog.core.model.ExpenseReminderSettings
import dev.jesusmolano.expenselog.core.model.ExpenseTemplate
import dev.jesusmolano.expenselog.core.model.RecurrenceFrequency
import dev.jesusmolano.expenselog.core.util.MoneyMath
import dev.jesusmolano.expenselog.ui.components.CategoryIcons
import dev.jesusmolano.expenselog.ui.components.InstrumentDivider
import dev.jesusmolano.expenselog.ui.components.InstrumentSheet
import dev.jesusmolano.expenselog.ui.components.MoneyField
import dev.jesusmolano.expenselog.ui.components.SegmentedControl
import dev.jesusmolano.expenselog.ui.components.SheetTitle
import dev.jesusmolano.expenselog.ui.theme.LocalInstrumentPalette
import java.time.LocalDate

/**
 * Ficha de la serie/gasto (`DESIGN.md`): edición campo a campo, alcance antes de cambiar precio,
 * pausa o fin de serie, y eliminación aislada con confirmación.
 */
@Composable
fun SeriesSheet(
    template: ExpenseTemplate,
    categories: List<ExpenseCategory>,
    globalReminderDefault: Boolean,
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
    var name by remember(template.id) { mutableStateOf(template.name) }
    var amountText by remember(template.id) { mutableStateOf(MoneyMath.formatInput(template.amount)) }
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
    var confirmDelete by remember { mutableStateOf(false) }

    val parsedAmount = MoneyMath.parseMoneyInput(amountText)
    val amountChanged = parsedAmount != null && parsedAmount > 0.0 && parsedAmount != template.amount
    // M10: solo considera pausa activa si cubre `today` (no pausas ya terminadas).
    val isPaused = remember(template.pauses, today) { Recurrence.isPausedOn(template.pauses, today) }
    val hasEndDate = !template.endDate.isNullOrBlank()

    InstrumentSheet(
        onDismiss = onDismiss,
        header = {
            SheetTitle(
                title = template.name,
                subtitle = "Configuración de la serie",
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
            MoneyField(
                value = amountText,
                onValueChange = { amountText = it },
                label = "Importe previsto",
                large = true,
            )

            // Pregunta el alcance ANTES de aplicar un cambio de precio.
            if (amountChanged) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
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

            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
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
                            FilterChip(
                                selected = frequency == freq,
                                onClick = { frequency = freq },
                                label = { Text(label) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = palette.surfaceVariant,
                                    selectedLabelColor = palette.accentText,
                                ),
                            )
                        }
                    }
                }
            }

            if (frequency == RecurrenceFrequency.YEARLY) {
                AnnualMonthPicker(
                    selectedMonth = annualMonth,
                    onSelectMonth = { annualMonth = it },
                )
            }

            if (frequency == RecurrenceFrequency.CUSTOM) {
                CustomRecurrencePicker(
                    intervalText = customIntervalText,
                    onIntervalTextChange = { customIntervalText = it },
                    unit = customUnit,
                    onSelectUnit = { customUnit = it },
                )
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
                            FilterChip(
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
                                label = { Text(Categories.label(cat.name, AppLanguage.ES)) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = palette.surfaceVariant,
                                    selectedLabelColor = palette.accentText,
                                ),
                            )
                        }
                    }
                }
            }

            InstrumentDivider(subtle = true)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Aviso antes del cobro", style = MaterialTheme.typography.bodyMedium, color = palette.textPrimary)
                Switch(checked = reminderEnabled, onCheckedChange = { reminderEnabled = it })
            }
            if (reminderEnabled) {
                OutlinedTextField(
                    value = reminderDaysText,
                    onValueChange = { if (it.length <= 2 && it.all(Char::isDigit)) reminderDaysText = it },
                    label = { Text("Días antes") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(palette.radiusBase),
                )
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

            Button(
                onClick = {
                    val safeAmount = parsedAmount?.takeIf { it > 0.0 } ?: template.amount
                    val safeDay = dueDayText.toIntOrNull()?.coerceIn(1, 31) ?: template.dueDay
                    val remDays = reminderDaysText.toIntOrNull()?.coerceIn(0, 60) ?: 3
                    onSave(
                        if (amountChanged) amountScope else null,
                        if (amountChanged) safeAmount else null,
                    ) { prev ->
                        prev.copy(
                            name = name.trim().ifEmpty { prev.name },
                            amount = safeAmount,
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
                            notes = notes.trim().takeIf { it.isNotEmpty() },
                        )
                    }
                    onDismiss()
                },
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

            // Ciclo de vida: Pausar / Finalizar.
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
