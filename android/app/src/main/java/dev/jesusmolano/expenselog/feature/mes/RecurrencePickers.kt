package dev.jesusmolano.expenselog.feature.mes

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import dev.jesusmolano.expenselog.core.domain.Recurrence
import dev.jesusmolano.expenselog.core.model.CustomRecurrenceUnit
import dev.jesusmolano.expenselog.core.model.RecurrenceFrequency
import dev.jesusmolano.expenselog.core.model.RecurrenceRule
import dev.jesusmolano.expenselog.ui.theme.LocalInstrumentPalette
import dev.jesusmolano.expenselog.ui.theme.MonoCaptionStyle

internal val RECURRENCE_MONTH_SHORT =
    listOf("Ene", "Feb", "Mar", "Abr", "May", "Jun", "Jul", "Ago", "Sep", "Oct", "Nov", "Dic")

/**
 * Construye una regla coherente conservando solo los campos propios de cada frecuencia.
 */
fun buildCoherentRecurrenceRule(
    frequency: RecurrenceFrequency,
    annualMonth: Int?,
    customInterval: Int?,
    customUnit: CustomRecurrenceUnit?,
    existingRrule: String? = null,
): RecurrenceRule = when (frequency) {
    RecurrenceFrequency.YEARLY -> RecurrenceRule(
        frequency = RecurrenceFrequency.YEARLY,
        annualMonth = (annualMonth ?: 1).coerceIn(1, 12),
    )

    RecurrenceFrequency.CUSTOM -> RecurrenceRule(
        frequency = RecurrenceFrequency.CUSTOM,
        interval = (customInterval ?: 2).coerceAtLeast(1),
        unit = customUnit ?: CustomRecurrenceUnit.MONTH,
    )

    RecurrenceFrequency.RRULE -> RecurrenceRule(
        frequency = RecurrenceFrequency.RRULE,
        rrule = existingRrule,
    )

    else -> RecurrenceRule(frequency = frequency)
}

@Composable
fun AnnualMonthPicker(
    selectedMonth: Int,
    onSelectMonth: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalInstrumentPalette.current
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text("Mes del cobro anual", style = MaterialTheme.typography.bodySmall, color = palette.textMuted)
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            RECURRENCE_MONTH_SHORT.forEachIndexed { idx, label ->
                val monthNum = idx + 1
                FilterChip(
                    selected = selectedMonth == monthNum,
                    onClick = { onSelectMonth(monthNum) },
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

@Composable
fun CustomRecurrencePicker(
    intervalText: String,
    onIntervalTextChange: (String) -> Unit,
    unit: CustomRecurrenceUnit,
    onSelectUnit: (CustomRecurrenceUnit) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalInstrumentPalette.current
    val effectiveInterval = (intervalText.toIntOrNull() ?: 2).coerceAtLeast(1)
    val previewLabel = Recurrence.recurrenceLabel(
        buildCoherentRecurrenceRule(
            frequency = RecurrenceFrequency.CUSTOM,
            annualMonth = null,
            customInterval = effectiveInterval,
            customUnit = unit,
        ),
    )
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text("Repetir cada", style = MaterialTheme.typography.bodySmall, color = palette.textMuted)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedTextField(
                value = intervalText,
                onValueChange = { raw -> onIntervalTextChange(raw.filter(Char::isDigit).take(3)) },
                label = { Text("Cada") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.weight(0.85f),
                shape = RoundedCornerShape(palette.radiusBase),
            )
            Row(
                modifier = Modifier
                    .weight(2.15f)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                val units = listOf(
                    CustomRecurrenceUnit.DAY to if (effectiveInterval == 1) "Día" else "Días",
                    CustomRecurrenceUnit.WEEK to if (effectiveInterval == 1) "Semana" else "Semanas",
                    CustomRecurrenceUnit.MONTH to if (effectiveInterval == 1) "Mes" else "Meses",
                    CustomRecurrenceUnit.YEAR to if (effectiveInterval == 1) "Año" else "Años",
                )
                units.forEach { (itemUnit, label) ->
                    FilterChip(
                        selected = unit == itemUnit,
                        onClick = { onSelectUnit(itemUnit) },
                        label = { Text(label) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = palette.surfaceVariant,
                            selectedLabelColor = palette.accentText,
                        ),
                    )
                }
            }
        }
        Text(previewLabel, style = MonoCaptionStyle, color = palette.textMuted)
    }
}
