package dev.jesusmolano.expenselog.feature.mes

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
import dev.jesusmolano.expenselog.core.domain.BudgetCycles
import dev.jesusmolano.expenselog.core.domain.BudgetMonth
import dev.jesusmolano.expenselog.core.domain.MonthCloseStatus
import dev.jesusmolano.expenselog.core.domain.SavingsClosePrompt
import dev.jesusmolano.expenselog.core.domain.SavingsInsights
import dev.jesusmolano.expenselog.core.model.ExpenseOccurrence
import dev.jesusmolano.expenselog.core.model.ExpenseStore
import dev.jesusmolano.expenselog.core.util.MoneyMath
import dev.jesusmolano.expenselog.ui.components.InstrumentDivider
import dev.jesusmolano.expenselog.ui.components.InstrumentSheet
import dev.jesusmolano.expenselog.ui.components.MoneyField
import dev.jesusmolano.expenselog.ui.components.SheetTitle
import dev.jesusmolano.expenselog.ui.components.formatMonthTitle
import dev.jesusmolano.expenselog.ui.theme.InstrumentHaptics
import dev.jesusmolano.expenselog.ui.theme.LocalInstrumentPalette
import dev.jesusmolano.expenselog.ui.theme.MonoBodyStyle

/**
 * Cierre de mes en una sola hoja plana (sin cajas anidadas ni saltos de pestaña):
 * el campo de ahorro empieza siempre vacío (nunca guarda una sugerencia sin acción explícita)
 * y el botón principal muestra exactamente si se apuntará un importe al cerrar.
 */
@Composable
fun MonthCloseSheet(
    status: MonthCloseStatus,
    store: ExpenseStore,
    today: String,
    onDismiss: () -> Unit,
    onPayLeftover: (ExpenseOccurrence) -> Unit,
    onSkipLeftover: (ExpenseOccurrence) -> Unit,
    onCloseMonth: (savingsDate: String?, savingsAmount: Double?) -> Unit,
) {
    val palette = LocalInstrumentPalette.current
    val view = LocalView.current
    val cycle = remember(store.finance) { BudgetCycles.resolve(store.finance) }
    val defaultDate = remember(status.monthId, today, cycle) { BudgetMonth.defaultDateInMonth(status.monthId, today, cycle) }
    val closePrompt =
        remember(store, status.monthId, today, cycle) {
            SavingsInsights.closePromptFor(store, status.monthId, today, cycle)
        }
    val insight =
        remember(store, status.monthId, today, cycle) {
            SavingsInsights.buildMonthInsight(store, status.monthId, today, cycle)
        }

    // No depende de `closePrompt`: saltar un recibo nunca re-rellena el campo.
    var savingsText by remember(status.monthId) { mutableStateOf("") }
    var savingsError by remember { mutableStateOf<String?>(null) }

    val parsedSavings =
        if (closePrompt is SavingsClosePrompt.None || savingsText.isBlank()) {
            0.0
        } else {
            MoneyMath.parseMoneyInput(savingsText)
        }
    val closeButtonLabel =
        if (parsedSavings != null && parsedSavings > 0.0) {
            "Cerrar mes y apuntar ${MoneyMath.formatEur(parsedSavings)}"
        } else {
            "Cerrar mes y pasar al siguiente"
        }

    InstrumentSheet(
        onDismiss = onDismiss,
        header = {
            SheetTitle(
                title = "Cerrar ${formatMonthTitle(status.monthId)}",
                subtitle =
                if (status.pendingCount == 0) {
                    "${status.paidCount} cobros pagados · Todo al día"
                } else {
                    "${status.pendingCount} pendientes (${MoneyMath.formatEur(status.pendingTotal)})"
                },
                showDivider = true,
            )
        },
    ) {
        Column(
            modifier =
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (status.leftovers.isNotEmpty()) {
                Text(
                    "Recibos pendientes",
                    style = MaterialTheme.typography.titleSmall,
                    color = palette.textPrimary,
                    modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp),
                )
                status.leftovers.forEachIndexed { idx, occ ->
                    if (idx > 0) InstrumentDivider(subtle = true, modifier = Modifier.padding(horizontal = 20.dp))
                    Row(
                        modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(start = 20.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(occ.template.name, style = MaterialTheme.typography.bodyMedium, color = palette.textPrimary)
                            Text(MoneyMath.formatEur(occ.template.amount), style = MonoBodyStyle, color = palette.textMuted)
                        }
                        TextButton(onClick = { onSkipLeftover(occ) }, modifier = Modifier.heightIn(min = 48.dp)) {
                            Text("Saltar", color = palette.textSecondary)
                        }
                        TextButton(onClick = { onPayLeftover(occ) }, modifier = Modifier.heightIn(min = 48.dp)) {
                            Text("Pagado", color = palette.accentText)
                        }
                    }
                }
                InstrumentDivider()
            }

            if (closePrompt !is SavingsClosePrompt.None) {
                Column(
                    modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "Ahorro de ${formatMonthTitle(status.monthId)}",
                        style = MaterialTheme.typography.titleSmall,
                        color = palette.textPrimary,
                    )
                    val hint =
                        when (closePrompt) {
                            is SavingsClosePrompt.NoEntries -> {
                                "Aún no has apuntado ahorro este mes. Déjalo vacío si no apartaste nada."
                            }

                            is SavingsClosePrompt.BelowTarget -> {
                                "Llevas ${MoneyMath.formatEur(closePrompt.currentSaved, signed = closePrompt.currentSaved < 0.0)} de ${MoneyMath.formatEur(closePrompt.target)} · faltan ${MoneyMath.formatEur(closePrompt.remaining)}."
                            }

                            SavingsClosePrompt.None -> {
                                ""
                            }
                        }
                    Text(hint, style = MaterialTheme.typography.bodySmall, color = palette.textSecondary)

                    MoneyField(
                        value = savingsText,
                        onValueChange = {
                            savingsText = it
                            savingsError = null
                        },
                        label = "Añadir al ahorro al cerrar (opcional)",
                        isError = savingsError != null,
                        supportingText = savingsError,
                    )

                    Row(
                        modifier =
                        Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (insight.remainingToTarget > 0.0) {
                            Button(
                                onClick = {
                                    InstrumentHaptics.select(view)
                                    savingsText = MoneyMath.formatInput(insight.remainingToTarget)
                                    savingsError = null
                                },
                                modifier = Modifier.heightIn(min = 48.dp),
                                shape = RoundedCornerShape(palette.radiusBase),
                                colors =
                                ButtonDefaults.buttonColors(
                                    containerColor = palette.surfaceVariant,
                                    contentColor = palette.textPrimary,
                                ),
                            ) {
                                Text("Objetivo (${MoneyMath.formatEur(insight.remainingToTarget)})")
                            }
                        }
                        if (insight.availableToSetAside > 0.0 && insight.availableToSetAside != insight.remainingToTarget) {
                            Button(
                                onClick = {
                                    InstrumentHaptics.select(view)
                                    savingsText = MoneyMath.formatInput(insight.availableToSetAside)
                                    savingsError = null
                                },
                                modifier = Modifier.heightIn(min = 48.dp),
                                shape = RoundedCornerShape(palette.radiusBase),
                                colors =
                                ButtonDefaults.buttonColors(
                                    containerColor = palette.surfaceVariant,
                                    contentColor = palette.textPrimary,
                                ),
                            ) {
                                Text("Apartable (${MoneyMath.formatEur(insight.availableToSetAside)})")
                            }
                        }
                        if (savingsText.isNotEmpty()) {
                            Button(
                                onClick = {
                                    InstrumentHaptics.select(view)
                                    savingsText = ""
                                    savingsError = null
                                },
                                modifier = Modifier.heightIn(min = 48.dp),
                                shape = RoundedCornerShape(palette.radiusBase),
                                colors =
                                ButtonDefaults.buttonColors(
                                    containerColor = palette.surfaceVariant,
                                    contentColor = palette.textSecondary,
                                ),
                            ) {
                                Text("Limpiar")
                            }
                        }
                    }
                }
                InstrumentDivider(subtle = true, modifier = Modifier.padding(horizontal = 20.dp))
            }

            Button(
                onClick = {
                    if (parsedSavings == null) {
                        savingsError = "Introduce un importe válido o déjalo vacío"
                        return@Button
                    }
                    InstrumentHaptics.done(view)
                    if (parsedSavings > 0.0) {
                        onCloseMonth(defaultDate, MoneyMath.roundCents(parsedSavings))
                    } else {
                        onCloseMonth(null, null)
                    }
                    onDismiss()
                },
                modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 4.dp)
                    .heightIn(min = 52.dp),
                shape = RoundedCornerShape(palette.radiusBase),
                colors =
                ButtonDefaults.buttonColors(
                    containerColor = palette.accent,
                    contentColor = palette.onAccent,
                ),
            ) {
                Text(closeButtonLabel, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}
