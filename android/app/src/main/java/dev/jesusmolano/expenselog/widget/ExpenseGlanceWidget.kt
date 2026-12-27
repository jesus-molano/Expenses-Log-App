package dev.jesusmolano.expenselog.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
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
import dev.jesusmolano.expenselog.ui.components.formatMonthTitle
import dev.jesusmolano.expenselog.ui.components.formatShortDate
import dev.jesusmolano.expenselog.ui.theme.InstrumentPalette
import dev.jesusmolano.expenselog.ui.theme.NoctaliaPalettes
import java.time.LocalDate

/**
 * Widget Glance 1.2.0 sincronizado con la paleta Noctalia activa:
 * muestra «Por pagar · <mes>», total pendiente (con atrasos) y próximo cobro.
 */
class ExpenseGlanceWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val container = ExpenseAppContainer.get(context)
        val store = container.expenseRepository.store.value
        val device = container.devicePrefs.current()
        val palette = NoctaliaPalettes.of(device.theme)
        val today = LocalDate.now().toString()
        val cycle = BudgetCycles.resolve(store.finance)
        val activeMonthId = BudgetMonth.resolveActiveMonth(today, store.finance.monthClosures, cycle)
        val range = BudgetCycles.periodRange(activeMonthId, cycle)
        val monthOccs = Finance.occurrencesDueBetween(store, range.start, range.end, AppLanguage.ES)
        val carryOver = BudgetMonth.selectCarryOverOccurrences(store, today, AppLanguage.ES, activeMonthId, cycle, allOpenMonths = true)
        val summary = Pending.monthPendingSummary(carryOver + monthOccs, activeMonthId, range, includeCarryOver = true)
        val next = summary.items.minByOrNull { it.dueDate }

        provideContent {
            WidgetContent(
                palette = palette,
                monthLabel = formatMonthTitle(activeMonthId),
                remaining = MoneyMath.formatEur(summary.total),
                nextLine = next?.let { "${it.template.name} · ${formatShortDate(it.dueDate)}" } ?: "Todo al día",
            )
        }
    }

    @Composable
    private fun WidgetContent(
        palette: InstrumentPalette,
        monthLabel: String,
        remaining: String,
        nextLine: String,
    ) {
        Column(
            modifier = GlanceModifier
                .fillMaxSize()
                .background(ColorProvider(day = palette.surface, night = palette.surface))
                .padding(14.dp)
                .clickable(actionStartActivity<MainActivity>()),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Por pagar · $monthLabel",
                style = TextStyle(
                    color = ColorProvider(day = palette.textMuted, night = palette.textMuted),
                    fontSize = 11.sp,
                ),
                maxLines = 1,
            )
            Spacer(GlanceModifier.height(4.dp))
            Text(
                text = remaining,
                style = TextStyle(
                    color = ColorProvider(day = palette.textPrimary, night = palette.textPrimary),
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Medium,
                ),
                maxLines = 1,
            )
            Spacer(GlanceModifier.height(6.dp))
            Text(
                text = nextLine,
                style = TextStyle(
                    color = ColorProvider(day = palette.accentText, night = palette.accentText),
                    fontSize = 12.sp,
                ),
                maxLines = 1,
            )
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
