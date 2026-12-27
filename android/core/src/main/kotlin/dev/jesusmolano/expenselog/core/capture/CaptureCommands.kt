package dev.jesusmolano.expenselog.core.capture

import dev.jesusmolano.expenselog.core.domain.BudgetCycle
import dev.jesusmolano.expenselog.core.domain.BudgetCycles
import dev.jesusmolano.expenselog.core.domain.BudgetMonth
import dev.jesusmolano.expenselog.core.domain.Calendar
import dev.jesusmolano.expenselog.core.domain.Finance
import dev.jesusmolano.expenselog.core.model.AppLanguage
import dev.jesusmolano.expenselog.core.model.ExpenseOccurrence
import dev.jesusmolano.expenselog.core.model.ExpenseStore
import dev.jesusmolano.expenselog.core.model.ExpenseTemplate
import dev.jesusmolano.expenselog.core.model.OccurrenceStatus
import dev.jesusmolano.expenselog.core.model.RecurrenceFrequency
import dev.jesusmolano.expenselog.core.util.MoneyMath
import dev.jesusmolano.expenselog.core.util.TextFold
import java.text.Collator
import java.time.LocalDate
import java.util.Locale
import kotlin.math.abs

data class CaptureCommand(
    val intent: CaptureIntent,
    val target: String,
    val amount: Double? = null,
    val day: Int? = null,
    val date: String? = null,
    val month: Int? = null,
)

enum class CommandIssue {
    NOT_FOUND,
    AMBIGUOUS,
    NO_OCCURRENCE,
    ALREADY_PAID,
    ALREADY_SKIPPED,
    SAME_DATE,
    MISSING_DATE,
    CLOSED_MONTH,
    TOO_FAR,
}

data class ResolvedCaptureCommand(
    val command: CaptureCommand,
    val templateId: String?,
    val candidates: List<String>,
    val occurrence: ExpenseOccurrence?,
    val amount: Double?,
    val newDueDate: String?,
    val canMoveSeries: Boolean,
    val issue: CommandIssue?,
)

object CaptureCommands {
    fun normalize(
        intent: CaptureIntent?,
        name: String?,
        amount: Double?,
        dueDay: Int?,
        startDate: String?,
        annualMonth: Int?,
    ): CaptureCommand? {
        if (intent != CaptureIntent.PAY && intent != CaptureIntent.SKIP && intent != CaptureIntent.MOVE) return null
        val target = name?.trim()?.take(80)?.ifEmpty { null } ?: return null
        val normalizedAmount =
            if (intent == CaptureIntent.PAY && amount != null && amount.isFinite() && amount > 0.0) {
                MoneyMath.roundCents(amount)
            } else {
                null
            }
        return CaptureCommand(
            intent = intent,
            target = target,
            amount = normalizedAmount,
            day = if (intent == CaptureIntent.MOVE) dueDay?.takeIf { it in 1..31 } else null,
            date = if (intent == CaptureIntent.MOVE) Calendar.normalizeDateOnly(startDate) else null,
            month = annualMonth?.takeIf { it in 1..12 },
        )
    }

    private fun matchScore(
        target: String,
        name: String,
    ): Int {
        val foldedTarget = TextFold.fold(target)
        val foldedName = TextFold.fold(name)
        if (foldedTarget.isEmpty() || foldedName.isEmpty()) return 0
        if (foldedTarget == foldedName) return 100
        val targetWords = TextFold.wordsOf(foldedTarget)
        val nameWords = TextFold.wordsOf(foldedName)
        val shared = nameWords.filter { it in targetWords }
        if (shared.size == nameWords.size || shared.size == targetWords.size) return 60 + shared.size
        if (foldedName.startsWith(foldedTarget) || foldedTarget.startsWith(foldedName)) {
            return if (minOf(foldedTarget.length, foldedName.length) >= 3) 50 else 0
        }
        val meaningful = shared.filter { it.length >= 3 }
        return if (meaningful.isNotEmpty()) 20 + meaningful.size else 0
    }

    fun rankTemplates(
        target: String,
        templates: List<ExpenseTemplate>,
    ): List<Pair<ExpenseTemplate, Int>> {
        val collator = Collator.getInstance(Locale.forLanguageTag("es-ES")).apply { strength = Collator.PRIMARY }
        return templates
            .filter { it.active }
            .map { it to matchScore(target, it.name) }
            .sortedWith { a, b ->
                val cmp = b.second.compareTo(a.second)
                if (cmp != 0) cmp else collator.compare(a.first.name, b.first.name)
            }
    }

    private fun nearestMonthId(
        month: Int,
        viewMonthId: String,
    ): String {
        val year = viewMonthId.take(4).toInt()
        val viewMonth = viewMonthId.substring(5, 7).toInt()
        val candidates =
            listOf(year - 1, year, year + 1).map {
                "$it-${month.toString().padStart(2, '0')}"
            }
        return candidates.minBy { candidate ->
            val cy = candidate.take(4).toInt()
            val cm = candidate.substring(5, 7).toInt()
            abs((cy - year) * 12 + (cm - viewMonth))
        }
    }

    fun commandMonthId(
        command: CaptureCommand,
        viewMonthId: String,
    ): String = command.month?.let { nearestMonthId(it, viewMonthId) } ?: viewMonthId

    private fun pickOccurrence(occurrences: List<ExpenseOccurrence>): ExpenseOccurrence? =
        occurrences.firstOrNull { it.status == OccurrenceStatus.DUE } ?: occurrences.firstOrNull()

    private fun findOccurrence(
        store: ExpenseStore,
        templateId: String,
        command: CaptureCommand,
        monthId: String,
        today: String,
        language: AppLanguage,
        cycle: BudgetCycle,
    ): ExpenseOccurrence? {
        val range = BudgetCycles.periodRange(commandMonthId(command, monthId), cycle)
        val inMonth =
            Finance
                .occurrencesDueBetween(store, range.start, range.end, language)
                .filter { it.template.id == templateId }
        if (inMonth.isNotEmpty() || command.month != null) return pickOccurrence(inMonth)

        val from = BudgetCycles.periodRange(BudgetCycles.addMonthId(monthId, -1), cycle).start
        val to = LocalDate.parse(today).plusMonths(13).toString()
        val around =
            Finance
                .occurrencesDueBetween(store, from, to, language)
                .filter { it.template.id == templateId }
        return if (command.intent == CaptureIntent.MOVE) {
            around.firstOrNull { it.dueDate >= today }
        } else {
            around.firstOrNull { it.status == OccurrenceStatus.DUE } ?: around.firstOrNull { it.dueDate >= today }
        }
    }

    fun resolve(
        command: CaptureCommand,
        store: ExpenseStore,
        today: String,
        monthId: String,
        language: AppLanguage = AppLanguage.ES,
        templateId: String? = null,
    ): ResolvedCaptureCommand {
        val ranked = rankTemplates(command.target, store.templates)
        val candidates = ranked.map { it.first.id }
        val chosen =
            if (templateId != null) {
                store.templates.firstOrNull { it.id == templateId }
            } else {
                val best = ranked.getOrNull(0)
                val second = ranked.getOrNull(1)
                when {
                    best == null || best.second == 0 -> {
                        return ResolvedCaptureCommand(command, null, candidates, null, null, null, false, CommandIssue.NOT_FOUND)
                    }

                    second != null && second.second == best.second -> {
                        return ResolvedCaptureCommand(command, null, candidates, null, null, null, false, CommandIssue.AMBIGUOUS)
                    }

                    else -> {
                        best.first
                    }
                }
            } ?: return ResolvedCaptureCommand(command, null, candidates, null, null, null, false, CommandIssue.NOT_FOUND)

        val active = BudgetMonth.activeBudgetMonth(store.finance, today)
        val occurrence =
            findOccurrence(store, chosen.id, command, monthId, today, language, active.cycle)
                ?: return ResolvedCaptureCommand(command, chosen.id, candidates, null, null, null, false, CommandIssue.NO_OCCURRENCE)

        val occurrenceMonth = occurrence.dueDate.take(7)
        if (command.intent == CaptureIntent.PAY) {
            val paidBefore = if (occurrence.status == OccurrenceStatus.PAID) Finance.paidAmount(occurrence) else null
            val amount = command.amount ?: paidBefore ?: occurrence.template.amount
            val alreadyPaid = paidBefore != null && paidBefore == amount
            return ResolvedCaptureCommand(
                command,
                chosen.id,
                candidates,
                occurrence,
                amount,
                null,
                false,
                if (alreadyPaid) CommandIssue.ALREADY_PAID else null,
            )
        }
        if (command.intent == CaptureIntent.SKIP) {
            val issue =
                when (occurrence.status) {
                    OccurrenceStatus.SKIPPED -> CommandIssue.ALREADY_SKIPPED
                    OccurrenceStatus.PAID -> CommandIssue.ALREADY_PAID
                    OccurrenceStatus.DUE -> null
                }
            return ResolvedCaptureCommand(command, chosen.id, candidates, occurrence, null, null, false, issue)
        }

        val newDueDate =
            command.date ?: command.day?.let {
                Calendar.buildDateWithDay(LocalDate.parse("$occurrenceMonth-01"), it).toString()
            }
        val moveRange = BudgetMonth.occurrenceMoveRange(active.monthId, active.cycle, today)
        val issue =
            when {
                newDueDate == null -> {
                    CommandIssue.MISSING_DATE
                }

                newDueDate == occurrence.dueDate -> {
                    CommandIssue.SAME_DATE
                }

                newDueDate < moveRange.min || !BudgetMonth.canMoveOccurrence(occurrence, active.monthId, active.cycle, today) -> {
                    CommandIssue.CLOSED_MONTH
                }

                newDueDate > moveRange.max -> {
                    CommandIssue.TOO_FAR
                }

                else -> {
                    null
                }
            }
        val canMoveSeries =
            newDueDate != null &&
                occurrence.record == null &&
                occurrence.template.recurrence.frequency == RecurrenceFrequency.MONTHLY &&
                newDueDate.take(7) == occurrenceMonth &&
                occurrence.dueDate >= moveRange.min
        return ResolvedCaptureCommand(command, chosen.id, candidates, occurrence, null, newDueDate, canMoveSeries, issue)
    }
}
