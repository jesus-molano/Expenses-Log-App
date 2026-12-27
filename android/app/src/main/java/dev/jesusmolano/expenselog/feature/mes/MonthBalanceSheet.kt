package dev.jesusmolano.expenselog.feature.mes

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.jesusmolano.expenselog.core.model.MonthlyMoneyPlan
import dev.jesusmolano.expenselog.core.util.MoneyMath
import dev.jesusmolano.expenselog.ui.components.InstrumentPanel
import dev.jesusmolano.expenselog.ui.components.InstrumentSheet
import dev.jesusmolano.expenselog.ui.components.SheetTitle
import dev.jesusmolano.expenselog.ui.components.formatMonthTitle
import dev.jesusmolano.expenselog.ui.theme.LocalInstrumentPalette
import dev.jesusmolano.expenselog.ui.theme.MonoBodyStyle
import dev.jesusmolano.expenselog.ui.theme.MonoHeroStyle

/**
 * Ecuación completa de «Libre según el plan» mostrando déficit con signo (`rawFreeAccordingToPlan`).
 */
@Composable
fun MonthBalanceSheet(
    plan: MonthlyMoneyPlan,
    onDismiss: () -> Unit,
) {
    val palette = LocalInstrumentPalette.current
    val isDeficit = plan.rawFreeAccordingToPlan < 0.0

    InstrumentSheet(
        onDismiss = onDismiss,
        expanded = false,
        header = {
            SheetTitle(
                title = "Libre según el plan",
                subtitle = formatMonthTitle(plan.month),
            )
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Column {
                Text(
                    if (isDeficit) "Déficit previsto" else "Disponible tras gastos y ahorro",
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.textMuted,
                )
                Text(
                    text = MoneyMath.formatEur(plan.rawFreeAccordingToPlan, signed = isDeficit),
                    style = MonoHeroStyle,
                    color = if (isDeficit) palette.statusError else palette.statusPaid,
                )
            }

            InstrumentPanel {
                BalanceRow("Ingresos previstos", plan.incomeTotal, palette.textPrimary)
                HorizontalDivider(color = palette.borderHairline)
                BalanceRow("  · Nómina", plan.salaryIncomeTotal, palette.textSecondary)
                if (plan.extraIncomeTotal > 0.0) {
                    BalanceRow("  · Ingresos extra", plan.extraIncomeTotal, palette.textSecondary)
                }
                HorizontalDivider(color = palette.borderHairline)
                BalanceRow("Gastos pagados", -plan.paidExpensesTotal, palette.textSecondary)
                BalanceRow("Gastos pendientes", -plan.pendingExpensesTotal, palette.accentText)
                HorizontalDivider(color = palette.borderHairline)
                BalanceRow("Ahorro reservado", -plan.savingsReserved, palette.statusInfo)
                HorizontalDivider(color = palette.borderHairline)
                BalanceRow(
                    "Resultado",
                    plan.rawFreeAccordingToPlan,
                    if (isDeficit) palette.statusError else palette.statusPaid,
                )
            }

            if (plan.billsShortfall > 0.0) {
                Text(
                    text = "Los recibos superan los ingresos en ${MoneyMath.formatEur(plan.billsShortfall)}.",
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.statusError,
                )
            } else if (plan.savingsGoalShortfall > 0.0) {
                Text(
                    text = "Faltan ${MoneyMath.formatEur(plan.savingsGoalShortfall)} para cubrir el objetivo de ahorro este mes.",
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.statusWarning,
                )
            }
        }
    }
}

@Composable
private fun BalanceRow(label: String, amount: Double, valueColor: androidx.compose.ui.graphics.Color) {
    val palette = LocalInstrumentPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = palette.textPrimary)
        Text(
            MoneyMath.formatEur(amount, signed = amount < 0.0),
            style = MonoBodyStyle,
            color = valueColor,
        )
    }
}
