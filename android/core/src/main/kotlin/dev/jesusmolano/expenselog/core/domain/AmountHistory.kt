package dev.jesusmolano.expenselog.core.domain

import dev.jesusmolano.expenselog.core.model.AppLanguage
import dev.jesusmolano.expenselog.core.model.ExpenseOccurrence
import dev.jesusmolano.expenselog.core.model.ExpenseStore
import dev.jesusmolano.expenselog.core.model.OccurrenceStatus
import dev.jesusmolano.expenselog.core.util.MoneyMath
import java.time.LocalDate

data class PaidAmountAverage(
    val amount: Double,
    val count: Int,
)

data class ChargeHistoryEntry(
    val occurrence: ExpenseOccurrence,
    val planned: Double,
    val paid: Double?,
    val difference: Double,
)

data class PriceHistoryEntry(
    val from: String,
    val to: String,
    val amount: Double,
)

object AmountHistory {
    private const val HISTORY_MONTHS = 24L

    fun averagePaidAmount(
        occurrences: List<ExpenseOccurrence>,
        count: Int = 3,
    ): PaidAmountAverage? {
        val recent =
            occurrences
                .filter { it.status == OccurrenceStatus.PAID }
                .sortedWith(newestFirst)
                .take(count)
        if (recent.isEmpty()) return null
        val total = recent.sumOf { Finance.paidAmount(it) }
        return PaidAmountAverage(MoneyMath.roundCents(total / recent.size), recent.size)
    }

    fun templateOccurrencesBetween(
        store: ExpenseStore,
        templateId: String,
        fromDate: String,
        toDate: String,
        language: AppLanguage = AppLanguage.ES,
    ): List<ExpenseOccurrence> =
        Finance
            .generateStoreOccurrences(store, fromDate, toDate, language)
            .filter { it.template.id == templateId }
            .sortedWith(newestFirst)

    fun suggestedPaidAmount(
        store: ExpenseStore,
        templateId: String,
        occurrenceDate: String,
        language: AppLanguage = AppLanguage.ES,
    ): PaidAmountAverage? {
        val date = Calendar.parseDate(occurrenceDate)
        return averagePaidAmount(
            templateOccurrencesBetween(
                store,
                templateId,
                date.minusMonths(HISTORY_MONTHS).toString(),
                date.minusDays(1).toString(),
                language,
            ),
        )
    }

    fun buildChargeHistory(
        store: ExpenseStore,
        templateId: String,
        today: String,
        limit: Int = 6,
        language: AppLanguage = AppLanguage.ES,
    ): List<ChargeHistoryEntry> {
        val date = Calendar.parseDate(today)
        val monthEnd = date.withDayOfMonth(date.lengthOfMonth()).toString()
        val futureEnd = date.plusMonths(2).let { it.withDayOfMonth(it.lengthOfMonth()).toString() }
        return templateOccurrencesBetween(
            store,
            templateId,
            date.minusMonths(HISTORY_MONTHS).toString(),
            futureEnd,
            language,
        ).filter { it.dueDate <= monthEnd || it.status == OccurrenceStatus.PAID }
            .take(limit)
            .map { occurrence ->
                val planned = occurrence.template.amount
                val paid = if (occurrence.status == OccurrenceStatus.PAID) Finance.paidAmount(occurrence) else null
                ChargeHistoryEntry(
                    occurrence = occurrence,
                    planned = planned,
                    paid = paid,
                    difference = if (paid == null) 0.0 else MoneyMath.roundCents(paid - planned),
                )
            }
    }

    fun buildPriceHistory(
        store: ExpenseStore,
        templateId: String,
        today: String,
        limit: Int = 6,
        language: AppLanguage = AppLanguage.ES,
    ): List<PriceHistoryEntry> {
        val chronological =
            templateOccurrencesBetween(
                store,
                templateId,
                LocalDate.parse(today).minusMonths(HISTORY_MONTHS).toString(),
                today,
                language,
            ).filter { it.status != OccurrenceStatus.SKIPPED }.reversed()

        val entries = mutableListOf<PriceHistoryEntry>()
        for (occurrence in chronological) {
            val amount = occurrence.template.amount
            val last = entries.lastOrNull()
            if (last != null && last.amount == amount) {
                entries[entries.lastIndex] = last.copy(to = occurrence.occurrenceDate)
            } else {
                entries += PriceHistoryEntry(occurrence.occurrenceDate, occurrence.occurrenceDate, amount)
            }
        }
        return entries.reversed().take(limit)
    }

    private val newestFirst =
        compareByDescending<ExpenseOccurrence> { it.occurrenceDate }
            .thenByDescending { it.dueDate }
}
