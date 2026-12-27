package dev.jesusmolano.expenselog.feature.mes

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import dev.jesusmolano.expenselog.core.domain.SeriesAmountPrompt
import dev.jesusmolano.expenselog.core.util.MoneyMath
import dev.jesusmolano.expenselog.ui.components.InstrumentSheet
import dev.jesusmolano.expenselog.ui.components.SheetTitle
import dev.jesusmolano.expenselog.ui.theme.InstrumentHaptics
import dev.jesusmolano.expenselog.ui.theme.LocalInstrumentPalette
import dev.jesusmolano.expenselog.ui.theme.MonoBodyStyle

/**
 * Pregunta si se desea actualizar el importe base de la serie tras pagar un recibo recurrente
 * con un importe distinto al previsto (`SeriesLifecycle.seriesAmountPromptFor`).
 */
@Composable
fun SeriesAmountPromptSheet(
    prompt: SeriesAmountPrompt,
    onKeep: () -> Unit,
    onUpdateSeries: () -> Unit,
) {
    val palette = LocalInstrumentPalette.current
    val view = LocalView.current

    InstrumentSheet(
        onDismiss = onKeep,
        expanded = false,
        header = {
            SheetTitle(
                title = "¿Actualizar el importe de la serie?",
                subtitle = prompt.name,
                showDivider = true,
            )
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 16.dp)
                .padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column {
                    Text("Previsto actual", style = MaterialTheme.typography.bodySmall, color = palette.textMuted)
                    Text(MoneyMath.formatEur(prompt.from), style = MonoBodyStyle, color = palette.textSecondary)
                }
                Column {
                    Text("Nuevo importe pagado", style = MaterialTheme.typography.bodySmall, color = palette.textMuted)
                    Text(MoneyMath.formatEur(prompt.to), style = MonoBodyStyle, color = palette.accentText)
                }
            }
            Text(
                "Si actualizas la serie, se aplicará ${MoneyMath.formatEur(prompt.to)} a este y a los siguientes recibos.",
                style = MaterialTheme.typography.bodySmall,
                color = palette.textSecondary,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    onClick = onKeep,
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                    shape = RoundedCornerShape(palette.radiusBase),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.surfaceVariant,
                        contentColor = palette.textPrimary,
                    ),
                ) {
                    Text("Solo este cobro")
                }
                Button(
                    onClick = {
                        InstrumentHaptics.done(view)
                        onUpdateSeries()
                    },
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                    shape = RoundedCornerShape(palette.radiusBase),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.accent,
                        contentColor = palette.onAccent,
                    ),
                ) {
                    Text("Actualizar serie")
                }
            }
        }
    }
}
