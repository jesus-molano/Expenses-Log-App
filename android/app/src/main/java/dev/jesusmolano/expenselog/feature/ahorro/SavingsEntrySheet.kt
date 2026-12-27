package dev.jesusmolano.expenselog.feature.ahorro

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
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
import dev.jesusmolano.expenselog.ui.theme.MonoCaptionStyle
import dev.jesusmolano.expenselog.ui.theme.instrumentDatePickerColors
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import kotlin.math.abs
import kotlin.math.roundToInt

private enum class EntryKind { DEPOSIT, WITHDRAWAL }

private val noteChips = listOf("Nómina", "Sobrante", "Extra", "Imprevisto")

data class SavingsEntryMonthContext(
    val monthId: String,
    val monthTitle: String,
    val currentMonthNet: Double,
    val monthTarget: Double,
    val availableToSetAside: Double,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SavingsEntrySheet(
    existing: SavingsEntry?,
    defaultDate: String,
    monthTitle: String = "",
    currentMonthNet: Double = 0.0,
    monthTarget: Double = 0.0,
    availableToSetAside: Double = 0.0,
    prefillAmount: Double? = null,
    prefillNote: String? = null,
    resolveMonthContext: ((date: String) -> SavingsEntryMonthContext)? = null,
    onDismiss: () -> Unit,
    onSave: (date: String, signedAmount: Double, note: String?) -> Unit,
    onDelete: (() -> Unit)? = null,
) {
    val palette = LocalInstrumentPalette.current
    val view = LocalView.current
    val focusRequester = remember { FocusRequester() }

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
    var confirmDelete by remember { mutableStateOf(false) }

    LaunchedEffect(existing?.id, prefillAmount) {
        if (existing == null && prefillAmount == null) {
            runCatching { focusRequester.requestFocus() }
        }
    }

    val activeCtx =
        remember(date, existing?.id, existing?.date, existing?.monthId, monthTitle, currentMonthNet, monthTarget, availableToSetAside, resolveMonthContext) {
            if (resolveMonthContext != null && (existing == null || date != existing.date)) {
                resolveMonthContext(date)
            } else {
                SavingsEntryMonthContext(
                    monthId = existing?.monthId.orEmpty(),
                    monthTitle = monthTitle,
                    currentMonthNet = currentMonthNet,
                    monthTarget = monthTarget,
                    availableToSetAside = availableToSetAside,
                )
            }
        }
    val parsed = MoneyMath.parseMoneyInput(amountText)
    val canSave = parsed != null && parsed > 0.0
    val signedValue =
        parsed?.let { if (kind == EntryKind.WITHDRAWAL) -it else it } ?: 0.0
    val sameMonthAsExisting = existing != null && (date == existing.date || (activeCtx.monthId.isNotEmpty() && activeCtx.monthId == existing.monthId))
    val baseNetWithoutExisting =
        if (sameMonthAsExisting) {
            MoneyMath.roundCents(activeCtx.currentMonthNet - existing.amount)
        } else {
            activeCtx.currentMonthNet
        }
    val projectedNet = MoneyMath.roundCents(baseNetWithoutExisting + signedValue)
    val effectiveTarget = activeCtx.monthTarget
    val effectiveAvailable = activeCtx.availableToSetAside
    val remainingToTarget = maxOf(MoneyMath.roundCents(effectiveTarget - baseNetWithoutExisting), 0.0)

    val amountChips =
        remember(kind, remainingToTarget, effectiveTarget, effectiveAvailable, baseNetWithoutExisting, parsed) {
            if (kind == EntryKind.DEPOSIT) {
                buildList {
                    if (remainingToTarget > 0.0) {
                        add("Completar (${MoneyMath.formatEur(remainingToTarget)})" to remainingToTarget)
                    }
                    add("+50 €" to MoneyMath.roundCents((parsed ?: 0.0) + 50.0))
                    add("+100 €" to MoneyMath.roundCents((parsed ?: 0.0) + 100.0))
                    if (effectiveAvailable > 0.0 && abs(effectiveAvailable - remainingToTarget) >= 0.01) {
                        add("Apartable (${MoneyMath.formatEur(effectiveAvailable)})" to effectiveAvailable)
                    }
                    if (effectiveTarget > 0.0 && abs(effectiveTarget - remainingToTarget) >= 0.01) {
                        add("Objetivo (${MoneyMath.formatEur(effectiveTarget)})" to effectiveTarget)
                    }
                }
            } else {
                buildList {
                    add("50 €" to 50.0)
                    add("100 €" to 100.0)
                    if (baseNetWithoutExisting > 0.0) {
                        val half = MoneyMath.roundCents(baseNetWithoutExisting / 2.0)
                        if (half > 0.0) add("Mitad (${MoneyMath.formatEur(half)})" to half)
                        add("Todo (${MoneyMath.formatEur(baseNetWithoutExisting)})" to baseNetWithoutExisting)
                    }
                }
            }
        }

    InstrumentSheet(
        onDismiss = onDismiss,
        expanded = false,
        header = {
            SheetTitle(
                title = if (existing == null) "Apuntar ahorro" else "Editar apunte",
                subtitle = activeCtx.monthTitle.ifBlank { null },
                trailing =
                if (existing != null && onDelete != null) {
                    {
                        IconButton(
                            onClick = { confirmDelete = true },
                            modifier = Modifier.size(48.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.DeleteOutline,
                                contentDescription = "Eliminar apunte",
                                tint = palette.statusError,
                            )
                        }
                    }
                } else {
                    null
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
            verticalArrangement = Arrangement.spacedBy(12.dp),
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
                modifier = Modifier.focusRequester(focusRequester),
            )

            // Dial táctil horizontal con hitos magnéticos.
            val dialTarget = if (kind == EntryKind.DEPOSIT) remainingToTarget.takeIf { it > 0.0 } else null
            val dialAvail =
                if (kind == EntryKind.DEPOSIT) {
                    effectiveAvailable.takeIf { it > 0.0 }
                } else {
                    baseNetWithoutExisting.takeIf { it > 0.0 }
                }
            val dialMax =
                maxOf(
                    dialTarget ?: 0.0,
                    dialAvail ?: 0.0,
                    effectiveTarget,
                    parsed ?: 0.0,
                    200.0,
                )
            SavingsAmountDial(
                amount = parsed ?: 0.0,
                maxAmount = dialMax,
                targetLandmark = dialTarget,
                availableLandmark = dialAvail,
                onAmountChange = { next ->
                    amountText = if (next > 0.0) MoneyMath.formatInput(next) else ""
                },
            )

            // Chips rápidos de importe.
            Row(
                modifier =
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                amountChips.forEach { (label, value) ->
                    Button(
                        onClick = {
                            InstrumentHaptics.select(view)
                            amountText = MoneyMath.formatInput(value)
                        },
                        modifier = Modifier.heightIn(min = 48.dp),
                        shape = RoundedCornerShape(palette.radiusBase),
                        colors =
                        ButtonDefaults.buttonColors(
                            containerColor = palette.surfaceVariant,
                            contentColor = palette.textPrimary,
                        ),
                    ) {
                        Text(label, style = MaterialTheme.typography.labelMedium, maxLines = 1)
                    }
                }
            }

            // Vista previa viva del resultado del mes.
            val previewText =
                if (effectiveTarget > 0.0) {
                    val pct = ((projectedNet / effectiveTarget) * 100.0).coerceAtLeast(0.0).roundToInt()
                    "Quedarás en ${MoneyMath.formatEur(projectedNet, signed = projectedNet < 0.0)} de ${MoneyMath.formatEur(effectiveTarget)} ($pct %)"
                } else {
                    "Total del mes: ${MoneyMath.formatEur(projectedNet, signed = projectedNet < 0.0)}"
                }
            Text(
                text = previewText,
                style = MonoCaptionStyle,
                color =
                when {
                    projectedNet < 0.0 -> palette.statusError
                    effectiveTarget > 0.0 && projectedNet >= effectiveTarget -> palette.statusPaid
                    else -> palette.textSecondary
                },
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

            // Chips rápidos de nota.
            Row(
                modifier =
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                noteChips.forEach { preset ->
                    Button(
                        onClick = {
                            InstrumentHaptics.select(view)
                            note = preset
                        },
                        modifier = Modifier.heightIn(min = 48.dp),
                        shape = RoundedCornerShape(palette.radiusBase),
                        colors =
                        ButtonDefaults.buttonColors(
                            containerColor =
                            if (note.equals(preset, ignoreCase = true)) {
                                palette.surfaceHover
                            } else {
                                palette.surfaceVariant
                            },
                            contentColor = palette.textSecondary,
                        ),
                    ) {
                        Text(preset, style = MaterialTheme.typography.labelMedium, maxLines = 1)
                    }
                }
            }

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
                colors =
                ButtonDefaults.buttonColors(
                    containerColor = palette.accent,
                    contentColor = palette.onAccent,
                ),
            ) {
                Text("Guardar apunte")
            }
        }
    }

    if (showDatePicker) {
        val initialMillis =
            runCatching {
                LocalDate
                    .parse(date)
                    .atStartOfDay(ZoneOffset.UTC)
                    .toInstant()
                    .toEpochMilli()
            }.getOrDefault(System.currentTimeMillis())
        val pickerState = rememberDatePickerState(initialSelectedDateMillis = initialMillis)
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        pickerState.selectedDateMillis?.let { millis ->
                            date =
                                Instant
                                    .ofEpochMilli(millis)
                                    .atZone(ZoneOffset.UTC)
                                    .toLocalDate()
                                    .toString()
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

    if (confirmDelete && existing != null && onDelete != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            containerColor = palette.surfaceVariant,
            title = { Text("¿Eliminar apunte?", color = palette.textPrimary) },
            text = {
                Text(
                    "Se quitará ${MoneyMath.formatEur(existing.amount, signed = true)} del ${formatShortDate(existing.date)}. Podrás deshacerlo justo después.",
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
                ) { Text("Eliminar", color = palette.statusError) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text("Cancelar", color = palette.textPrimary) }
            },
        )
    }
}
