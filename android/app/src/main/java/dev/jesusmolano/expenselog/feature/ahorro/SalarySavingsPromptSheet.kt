package dev.jesusmolano.expenselog.feature.ahorro

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import dev.jesusmolano.expenselog.core.util.MoneyMath
import dev.jesusmolano.expenselog.ui.components.InstrumentSheet
import dev.jesusmolano.expenselog.ui.components.SheetTitle
import dev.jesusmolano.expenselog.ui.components.formatMonthTitle
import dev.jesusmolano.expenselog.ui.theme.InstrumentHaptics
import dev.jesusmolano.expenselog.ui.theme.LocalInstrumentPalette
import dev.jesusmolano.expenselog.ui.theme.MonoCaptionStyle

/**
 * Propuesta de un toque tras confirmar la nómina: apartar el objetivo pendiente sin cambiar de
 * pestaña ni abrir formularios de relleno.
 */
@Composable
fun SalarySavingsPromptSheet(
    monthId: String,
    target: Double,
    remainingToTarget: Double,
    availableToSetAside: Double,
    suggestedAmount: Double,
    onSaveQuick: (Double) -> Unit,
    onOpenCustom: (Double) -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = LocalInstrumentPalette.current
    val view = LocalView.current

    InstrumentSheet(
        onDismiss = onDismiss,
        expanded = false,
        header = {
            SheetTitle(
                title = "Nómina confirmada",
                subtitle = formatMonthTitle(monthId),
            )
        },
    ) {
        Column(
            modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = "Te faltan ${MoneyMath.formatEur(remainingToTarget)} para tu objetivo de ${MoneyMath.formatEur(target)}.",
                style = MaterialTheme.typography.bodyMedium,
                color = palette.textPrimary,
            )
            if (availableToSetAside > 0.0) {
                Text(
                    text = "Apartable ahora: ${MoneyMath.formatEur(availableToSetAside)}",
                    style = MonoCaptionStyle,
                    color = palette.textMuted,
                )
            }
            Button(
                onClick = {
                    InstrumentHaptics.done(view)
                    onSaveQuick(suggestedAmount)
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
                Text("Apartar ${MoneyMath.formatEur(suggestedAmount)}")
            }
            Button(
                onClick = {
                    onDismiss()
                    onOpenCustom(suggestedAmount)
                },
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                shape = RoundedCornerShape(palette.radiusBase),
                colors =
                ButtonDefaults.buttonColors(
                    containerColor = palette.surfaceVariant,
                    contentColor = palette.textPrimary,
                ),
            ) {
                Text("Otro importe")
            }
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) {
                Text("Ahora no", color = palette.textMuted)
            }
        }
    }
}
