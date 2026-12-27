package dev.jesusmolano.expenselog.feature.ahorro

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import dev.jesusmolano.expenselog.core.util.MoneyMath
import dev.jesusmolano.expenselog.ui.components.InstrumentSheet
import dev.jesusmolano.expenselog.ui.components.MoneyField
import dev.jesusmolano.expenselog.ui.components.SheetTitle
import dev.jesusmolano.expenselog.ui.components.formatMonthTitle
import dev.jesusmolano.expenselog.ui.theme.InstrumentHaptics
import dev.jesusmolano.expenselog.ui.theme.LocalInstrumentPalette
import dev.jesusmolano.expenselog.ui.theme.MonoCaptionStyle
import kotlin.math.roundToInt

/**
 * Editor rápido del objetivo mensual de ahorro, con chips por porcentaje de sueldo (o importes
 * fijos si aún no hay sueldo) y vista previa anual en vivo.
 */
@Composable
fun SavingsTargetSheet(
    activeMonthId: String,
    currentTarget: Double,
    monthlySalary: Double,
    onDismiss: () -> Unit,
    onSave: (Double) -> Unit,
) {
    val palette = LocalInstrumentPalette.current
    val view = LocalView.current
    val focusRequester = remember { FocusRequester() }

    var amountText by remember(activeMonthId, currentTarget) {
        mutableStateOf(if (currentTarget > 0.0) MoneyMath.formatInput(currentTarget) else "")
    }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        runCatching { focusRequester.requestFocus() }
    }

    val parsed =
        if (amountText.isBlank()) {
            0.0
        } else {
            MoneyMath.parseMoneyInput(amountText)
        }
    val chips =
        remember(monthlySalary) {
            if (monthlySalary > 0.0) {
                listOf(10, 15, 20, 25).map { pct ->
                    val raw = (monthlySalary * pct / 100.0)
                    val rounded = (raw / 10.0).roundToInt() * 10.0
                    "$pct %" to rounded
                } + listOf("Sin objetivo" to 0.0)
            } else {
                listOf(
                    "100 €" to 100.0,
                    "200 €" to 200.0,
                    "300 €" to 300.0,
                    "500 €" to 500.0,
                    "Sin objetivo" to 0.0,
                )
            }
        }

    InstrumentSheet(
        onDismiss = onDismiss,
        expanded = false,
        header = {
            SheetTitle(
                title = "Objetivo mensual",
                subtitle = "Se aplica desde ${formatMonthTitle(activeMonthId)}",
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
            MoneyField(
                value = amountText,
                onValueChange = {
                    amountText = it
                    errorMessage = null
                },
                label = "Objetivo al mes",
                large = true,
                isError = errorMessage != null,
                supportingText = errorMessage,
                modifier = Modifier.focusRequester(focusRequester),
            )

            Row(
                modifier =
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                chips.forEach { (label, value) ->
                    Button(
                        onClick = {
                            InstrumentHaptics.select(view)
                            amountText = if (value > 0.0) MoneyMath.formatInput(value) else ""
                            errorMessage = null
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

            val previewText =
                when {
                    parsed == null -> {
                        "Revisa el importe introducido"
                    }

                    parsed > 0.0 && monthlySalary > 0.0 -> {
                        val pct = ((parsed / monthlySalary) * 100.0).roundToInt()
                        "$pct % de tu sueldo · ${MoneyMath.formatEur(parsed * 12.0)}/año"
                    }

                    parsed > 0.0 -> {
                        "${MoneyMath.formatEur(parsed * 12.0)}/año"
                    }

                    else -> {
                        "Sin objetivo mensual definido"
                    }
                }
            Text(
                text = previewText,
                style = MonoCaptionStyle,
                color = if (parsed == null) palette.statusError else palette.textMuted,
            )

            Button(
                onClick = {
                    if (parsed == null || parsed < 0.0) {
                        errorMessage = "Introduce un importe válido o déjalo vacío para quitarlo"
                        return@Button
                    }
                    InstrumentHaptics.done(view)
                    onSave(MoneyMath.roundCents(parsed))
                    onDismiss()
                },
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                shape = RoundedCornerShape(palette.radiusBase),
                colors =
                ButtonDefaults.buttonColors(
                    containerColor = palette.accent,
                    contentColor = palette.onAccent,
                ),
            ) {
                Text("Guardar objetivo")
            }
        }
    }
}
