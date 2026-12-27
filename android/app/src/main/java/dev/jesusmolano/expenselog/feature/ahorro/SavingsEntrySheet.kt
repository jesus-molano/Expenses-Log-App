package dev.jesusmolano.expenselog.feature.ahorro

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import dev.jesusmolano.expenselog.core.model.SavingsEntry
import dev.jesusmolano.expenselog.core.util.MoneyMath
import dev.jesusmolano.expenselog.ui.components.InstrumentSheet
import dev.jesusmolano.expenselog.ui.components.MoneyField
import dev.jesusmolano.expenselog.ui.components.SegmentedControl
import dev.jesusmolano.expenselog.ui.components.SheetTitle
import dev.jesusmolano.expenselog.ui.components.formatShortDate
import dev.jesusmolano.expenselog.ui.theme.InstrumentHaptics
import dev.jesusmolano.expenselog.ui.theme.LocalInstrumentPalette
import dev.jesusmolano.expenselog.ui.theme.instrumentDatePickerColors
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import kotlin.math.abs

private enum class EntryKind { DEPOSIT, WITHDRAWAL }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SavingsEntrySheet(
    existing: SavingsEntry?,
    defaultDate: String,
    prefillAmount: Double? = null,
    prefillNote: String? = null,
    onDismiss: () -> Unit,
    onSave: (date: String, signedAmount: Double, note: String?) -> Unit,
    onDelete: (() -> Unit)? = null,
) {
    val palette = LocalInstrumentPalette.current
    val view = LocalView.current

    var kind by remember(existing?.id) {
        mutableStateOf(if ((existing?.amount ?: 1.0) < 0.0) EntryKind.WITHDRAWAL else EntryKind.DEPOSIT)
    }
    var amountText by remember(existing?.id, prefillAmount) {
        mutableStateOf(
            existing?.let { MoneyMath.formatInput(abs(it.amount)) }
                ?: prefillAmount?.takeIf { it > 0.0 }?.let { MoneyMath.formatInput(it) }
                ?: "",
        )
    }
    var date by remember(existing?.id) { mutableStateOf(existing?.date ?: defaultDate) }
    var note by remember(existing?.id, prefillNote) {
        mutableStateOf(existing?.note ?: prefillNote.orEmpty())
    }
    var showDatePicker by remember { mutableStateOf(false) }

    val parsed = MoneyMath.parseMoneyInput(amountText)
    val canSave = parsed != null && parsed > 0.0

    InstrumentSheet(
        onDismiss = onDismiss,
        expanded = false,
        header = {
            SheetTitle(
                title = if (existing == null) "Apuntar ahorro" else "Editar apunte",
                subtitle = "Fecha ${formatShortDate(date)}",
            )
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            SegmentedControl(
                options = listOf(EntryKind.DEPOSIT to "Aportación", EntryKind.WITHDRAWAL to "Retirada"),
                selected = kind,
                onSelect = { kind = it },
            )
            MoneyField(
                value = amountText,
                onValueChange = { amountText = it },
                label = if (kind == EntryKind.DEPOSIT) "Importe apartado" else "Importe retirado",
                large = true,
            )
            OutlinedButton(
                onClick = { showDatePicker = true },
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                shape = RoundedCornerShape(palette.radiusBase),
                border = BorderStroke(1.dp, palette.borderHairline),
            ) {
                Text("Fecha: ${formatShortDate(date)}", color = palette.textPrimary)
            }
            OutlinedTextField(
                value = note,
                onValueChange = { note = it },
                label = { Text("Nota opcional") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(palette.radiusBase),
            )
            Button(
                onClick = {
                    val value = parsed ?: return@Button
                    val signed = if (kind == EntryKind.WITHDRAWAL) -value else value
                    InstrumentHaptics.done(view)
                    onSave(date, signed, note.trim().takeIf { it.isNotEmpty() })
                    onDismiss()
                },
                enabled = canSave,
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                shape = RoundedCornerShape(palette.radiusBase),
                colors = ButtonDefaults.buttonColors(
                    containerColor = palette.accent,
                    contentColor = palette.onAccent,
                ),
            ) {
                Text("Guardar apunte")
            }
            if (existing != null && onDelete != null) {
                TextButton(
                    onClick = {
                        onDelete()
                        onDismiss()
                    },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) {
                    Text("Eliminar apunte", color = palette.statusError)
                }
            }
        }
    }

    if (showDatePicker) {
        val initialMillis = runCatching {
            LocalDate.parse(date).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        }.getOrDefault(System.currentTimeMillis())
        val pickerState = rememberDatePickerState(initialSelectedDateMillis = initialMillis)
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        pickerState.selectedDateMillis?.let { millis ->
                            date = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate().toString()
                        }
                        showDatePicker = false
                    },
                ) {
                    Text("Elegir", color = palette.accentText)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) { Text("Cancelar", color = palette.textSecondary) }
            },
        ) {
            DatePicker(state = pickerState, colors = instrumentDatePickerColors())
        }
    }
}
