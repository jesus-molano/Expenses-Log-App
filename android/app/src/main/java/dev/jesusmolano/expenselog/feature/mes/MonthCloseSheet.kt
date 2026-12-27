package dev.jesusmolano.expenselog.feature.mes

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.jesusmolano.expenselog.core.domain.BudgetMonth
import dev.jesusmolano.expenselog.core.domain.MonthCloseStatus
import dev.jesusmolano.expenselog.core.model.ExpenseOccurrence
import dev.jesusmolano.expenselog.core.model.ExpenseStore
import dev.jesusmolano.expenselog.core.util.MoneyMath
import dev.jesusmolano.expenselog.ui.components.InstrumentPanel
import dev.jesusmolano.expenselog.ui.components.InstrumentSheet
import dev.jesusmolano.expenselog.ui.components.SheetTitle
import dev.jesusmolano.expenselog.ui.components.formatMonthTitle
import dev.jesusmolano.expenselog.ui.theme.LocalInstrumentPalette
import dev.jesusmolano.expenselog.ui.theme.MonoBodyStyle

/**
 * Cierre de mes: resuelve recibos pendientes y siempre ofrece apuntar ahorro cuando el mes
 * aún no tiene apuntes — incluso si ya está saldado (`shouldPromptSavingsOnClose`).
 */
@Composable
fun MonthCloseSheet(
    status: MonthCloseStatus,
    store: ExpenseStore,
    onDismiss: () -> Unit,
    onPayLeftover: (ExpenseOccurrence) -> Unit,
    onSkipLeftover: (ExpenseOccurrence) -> Unit,
    onLogSavings: () -> Unit,
    onCloseMonth: () -> Unit,
) {
    val palette = LocalInstrumentPalette.current
    val askSavings = BudgetMonth.shouldPromptSavingsOnClose(store, status.monthId)

    InstrumentSheet(
        onDismiss = onDismiss,
        header = {
            SheetTitle(
                title = "Cerrar ${formatMonthTitle(status.monthId)}",
                subtitle = if (status.pendingCount == 0) {
                    "${status.paidCount} cobros pagados · Todo al día"
                } else {
                    "${status.pendingCount} pendientes (${MoneyMath.formatEur(status.pendingTotal)})"
                },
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
            if (status.leftovers.isNotEmpty()) {
                Text("Recibos pendientes", style = MaterialTheme.typography.titleSmall, color = palette.textPrimary)
                InstrumentPanel {
                    status.leftovers.forEachIndexed { idx, occ ->
                        if (idx > 0) HorizontalDivider(color = palette.borderHairline)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(occ.template.name, style = MaterialTheme.typography.bodyMedium, color = palette.textPrimary)
                                Text(MoneyMath.formatEur(occ.template.amount), style = MonoBodyStyle, color = palette.textMuted)
                            }
                            TextButton(onClick = { onSkipLeftover(occ) }) {
                                Text("Saltar", color = palette.textSecondary)
                            }
                            TextButton(onClick = { onPayLeftover(occ) }) {
                                Text("Pagado", color = palette.accentText)
                            }
                        }
                    }
                }
            }

            if (askSavings) {
                InstrumentPanel(elevated = true) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            "Aún no has apuntado ahorro este mes",
                            style = MaterialTheme.typography.titleSmall,
                            color = palette.textPrimary,
                        )
                        Text(
                            "Registra cuánto apartaste antes de cerrar para que el seguimiento anual quede completo.",
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.textSecondary,
                        )
                        OutlinedButton(
                            onClick = {
                                onDismiss()
                                onLogSavings()
                            },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            shape = RoundedCornerShape(palette.radiusBase),
                            border = BorderStroke(1.dp, palette.borderControl),
                        ) {
                            Text("Apuntar ahorro", color = palette.textPrimary)
                        }
                    }
                }
            }

            Button(
                onClick = {
                    onCloseMonth()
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
                Text("Cerrar mes y pasar al siguiente", style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}
