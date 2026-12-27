package dev.jesusmolano.expenselog.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.LocalSize
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.color.ColorProvider
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import dev.jesusmolano.expenselog.ExpenseAppContainer
import dev.jesusmolano.expenselog.MainActivity
import dev.jesusmolano.expenselog.core.domain.BudgetCycles
import dev.jesusmolano.expenselog.core.domain.BudgetMonth
import dev.jesusmolano.expenselog.core.domain.Finance
import dev.jesusmolano.expenselog.core.domain.Pending
import dev.jesusmolano.expenselog.core.model.AppLanguage
import dev.jesusmolano.expenselog.core.util.MoneyMath
import dev.jesusmolano.expenselog.data.DeviceSettings
import dev.jesusmolano.expenselog.ui.components.formatMonthTitle
import dev.jesusmolano.expenselog.ui.components.formatShortDate
import dev.jesusmolano.expenselog.ui.theme.InstrumentPalette
import dev.jesusmolano.expenselog.ui.theme.NoctaliaPalettes
import java.time.LocalDate

/**
 * Widget Glance 1.2.0 reactivo (M5): recolecta el store y las preferencias dentro de `provideContent`
 * y distingue próximos cobros frente a atrasados (L3).
 */
class ExpenseGlanceWidget : GlanceAppWidget() {
    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(
        context: Context,
        id: GlanceId,
    ) {
        val container = ExpenseAppContainer.get(context)
        val initialDevice = container.devicePrefs.current()

        provideContent {
            val store by container.expenseRepository.store.collectAsState()
            val device by container.devicePrefs.settingsFlow.collectAsState(initial = initialDevice)
            val palette = NoctaliaPalettes.of(device.theme)
            val today = LocalDate.now().toString()
            val cycle = BudgetCycles.resolve(store.finance)
            val activeMonthId = BudgetMonth.resolveActiveMonth(today, store.finance.monthClosures, cycle)
            val range = BudgetCycles.periodRange(activeMonthId, cycle)
            val monthOccs = Finance.occurrencesDueBetween(store, range.start, range.end, AppLanguage.ES)
            val carryOver =
                BudgetMonth.selectCarryOverOccurrences(store, today, AppLanguage.ES, activeMonthId, cycle, allOpenMonths = true)
            val summary = Pending.monthPendingSummary(carryOver + monthOccs, activeMonthId, range, includeCarryOver = true)
            val upcoming = summary.items.filter { it.dueDate >= today }.minByOrNull { it.dueDate }
            val overdue = summary.items.filter { it.dueDate < today }.minByOrNull { it.dueDate }
            val nextLine =
                when {
                    upcoming != null -> "${upcoming.template.name} · ${formatShortDate(upcoming.dueDate)}"
                    overdue != null -> "Atrasado: ${overdue.template.name} (${formatShortDate(overdue.dueDate)})"
                    else -> "Todo al día"
                }
            val savingsTarget = Finance.getMonthlySavingsTarget(store.finance, activeMonthId)
            val savedMonth = Finance.getMonthlySavingsAmount(store.finance, activeMonthId)
            val savingsLine =
                if (savingsTarget > 0.0) {
                    "Ahorro ${MoneyMath.formatEur(savedMonth)} / ${MoneyMath.formatEur(savingsTarget)}"
                } else {
                    null
                }
            val combineInNextLine = nextLine == "Todo al día" && savingsLine != null
            val widgetHeight = LocalSize.current.height
            WidgetContent(
                palette = palette,
                monthLabel = formatMonthTitle(activeMonthId),
                remaining = MoneyMath.formatEur(summary.total),
                nextLine = if (combineInNextLine) "Todo al día · $savingsLine" else nextLine,
                savingsLine = if (!combineInNextLine && widgetHeight >= 104.dp) savingsLine else null,
            )
        }
    }

    @Composable
    private fun WidgetContent(
        palette: InstrumentPalette,
        monthLabel: String,
        remaining: String,
        nextLine: String,
        savingsLine: String? = null,
    ) {
        Column(
            modifier =
            GlanceModifier
                .fillMaxSize()
                .background(ColorProvider(day = palette.surface, night = palette.surface))
                .padding(14.dp)
                .clickable(actionStartActivity<MainActivity>()),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Por pagar · $monthLabel",
                style =
                TextStyle(
                    color = ColorProvider(day = palette.textMuted, night = palette.textMuted),
                    fontSize = 11.sp,
                ),
                maxLines = 1,
            )
            Spacer(GlanceModifier.height(4.dp))
            Text(
                text = remaining,
                style =
                TextStyle(
                    color = ColorProvider(day = palette.textPrimary, night = palette.textPrimary),
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Medium,
                ),
                maxLines = 1,
            )
            Spacer(GlanceModifier.height(6.dp))
            Text(
                text = nextLine,
                style =
                TextStyle(
                    color = ColorProvider(day = palette.accentText, night = palette.accentText),
                    fontSize = 12.sp,
                ),
                maxLines = 1,
            )
            if (savingsLine != null) {
                Spacer(GlanceModifier.height(2.dp))
                Text(
                    text = savingsLine,
                    style =
                    TextStyle(
                        color = ColorProvider(day = palette.textMuted, night = palette.textMuted),
                        fontSize = 11.sp,
                    ),
                    maxLines = 1,
                )
            }
        }
    }

    companion object {
        suspend fun refreshAll(context: Context) {
            runCatching { ExpenseGlanceWidget().updateAll(context) }
        }
    }
}

class ExpenseGlanceWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = ExpenseGlanceWidget()
}
