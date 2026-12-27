package dev.jesusmolano.expenselog.core.store

import dev.jesusmolano.expenselog.core.domain.BalanceAccounts
import dev.jesusmolano.expenselog.core.domain.Calendar
import dev.jesusmolano.expenselog.core.domain.Categories
import dev.jesusmolano.expenselog.core.domain.ExpenseDetailsHelper
import dev.jesusmolano.expenselog.core.domain.Finance
import dev.jesusmolano.expenselog.core.domain.Overrides
import dev.jesusmolano.expenselog.core.domain.ReminderSchedule
import dev.jesusmolano.expenselog.core.model.AppLanguage
import dev.jesusmolano.expenselog.core.model.BalanceAccount
import dev.jesusmolano.expenselog.core.model.BalanceCheckin
import dev.jesusmolano.expenselog.core.model.ExpenseCategory
import dev.jesusmolano.expenselog.core.model.ExpenseStore
import dev.jesusmolano.expenselog.core.model.ExpenseTemplate
import dev.jesusmolano.expenselog.core.model.MonthlySavingsContribution
import dev.jesusmolano.expenselog.core.model.ReminderPreferences
import dev.jesusmolano.expenselog.core.model.SavingsEntry
import dev.jesusmolano.expenselog.core.util.IsoTimestamps
import dev.jesusmolano.expenselog.core.util.MoneyMath
import kotlinx.serialization.json.JsonObject
import java.time.LocalDate

object StoreNormalization {
    fun normalize(
        store: ExpenseStore,
        today: LocalDate = LocalDate.now(),
        migrateSavingsToEntries: Boolean = false,
    ): ExpenseStore {
        val deleted = store.deleted
        val categories = store.categories.mapNotNull { normalizeCategory(it) }
        val templates = store.templates.map { normalizeTemplate(it, today) }
        val overrides = Overrides.dedupeOverrides(store.overrides, deleted.overrides)

        val targets = store.finance.monthlySavingsTargets.filterKeys { it.matches(Regex("^\\d{4}-\\d{2}$")) }
        val contributions =
            store.finance.monthlySavingsContributions
                .filterKeys { it.matches(Regex("^\\d{4}-\\d{2}$")) }
                .toMutableMap()
        if (store.schemaVersion < 2) {
            val currentMonthId = today.toString().take(7)
            for ((monthId, target) in targets) {
                if (monthId > currentMonthId || monthId in contributions) continue
                val amount = maxOf(target.amount, 0.0)
                if (amount <= 0.0) continue
                contributions[monthId] =
                    MonthlySavingsContribution(
                        id = "saving:$monthId",
                        userId = "demo",
                        monthId = monthId,
                        amount = amount,
                        source = "legacy",
                        createdAt = target.updatedAt,
                        updatedAt = target.updatedAt,
                    )
            }
        }

        val savingsEntries =
            if (migrateSavingsToEntries) {
                migrateSavingsEntries(contributions, store.finance.savingsEntries)
            } else {
                store.finance.savingsEntries
            }

        val balanceCheckins =
            store.finance.balanceCheckins
                .filterKeys { Calendar.isValidDateOnly(it) }
                .mapNotNull { (date, entry) -> normalizeCheckin(entry)?.let { date to it } }
                .toMap()
        val accountCheckins =
            store.finance.accountCheckins
                .mapNotNull { (key, entry) ->
                    val parsed = BalanceAccounts.parseAccountCheckinKey(key) ?: return@mapNotNull null
                    if (parsed.first == BalanceAccounts.PRIMARY_ACCOUNT_ID) return@mapNotNull null
                    normalizeCheckin(entry)?.let { key to it }
                }.toMap()
        val balanceAccounts =
            store.finance.balanceAccounts
                .mapNotNull { (id, acc) -> normalizeAccount(id, acc)?.let { id to it } }
                .toMap()

        val reminders = store.preferences.reminders?.let { normalizeReminders(it) }
        val base =
            store.copy(
                schemaVersion = 3,
                categories = categories,
                templates = templates,
                overrides = overrides,
                finance =
                    store.finance.copy(
                        monthlySavingsTargets = targets,
                        monthlySavingsContributions = contributions,
                        savingsEntries = savingsEntries,
                        balanceCheckins = balanceCheckins,
                        accountCheckins = accountCheckins,
                        balanceAccounts = balanceAccounts,
                        budgetCycle = store.finance.budgetCycle?.takeIf { IsoTimestamps.isValid(it.updatedAt) },
                    ),
                preferences =
                    store.preferences.copy(
                        language = AppLanguage.normalize(store.preferences.language.wire),
                        reminders = reminders,
                    ),
            )
        return Finance.materializeClosedOccurrenceRecords(
            base,
            today = today,
            source = if (store.schemaVersion < 3) "legacy-derived" else "native",
        )
    }

    fun normalizeJson(
        obj: JsonObject,
        today: LocalDate = LocalDate.now(),
        migrateSavingsToEntries: Boolean = false,
    ): ExpenseStore = normalize(StoreCodec.fromJsonObject(obj), today, migrateSavingsToEntries)

    /**
     * Migración idempotente de `monthlySavingsContributions` a `savingsEntries`.
     * - Si un mes tiene contribución > 0 y ningún apunte aún: crea `legacy:<monthId>`.
     * - Si la web congelada editó el total más tarde (`contribution.updatedAt > maxEntryUpdatedAt`),
     *   añade un ajuste `adj:<monthId>:<updatedAt>` con la diferencia exacta.
     */
    fun migrateSavingsEntries(
        contributions: Map<String, MonthlySavingsContribution>,
        existingEntries: Map<String, SavingsEntry>,
    ): Map<String, SavingsEntry> {
        val result = existingEntries.toMutableMap()
        for ((monthId, contribution) in contributions) {
            val monthEntries = result.values.filter { it.monthId == monthId }
            val activeEntries = monthEntries.filter { it.deletedAt == null }
            if (monthEntries.isEmpty()) {
                if (contribution.amount <= 0.0) continue
                val id = "legacy:$monthId"
                result[id] =
                    SavingsEntry(
                        id = id,
                        monthId = monthId,
                        date = Calendar.normalizeDateOnly(contribution.transferredAt) ?: "$monthId-01",
                        amount = MoneyMath.roundCents(contribution.amount),
                        note = null,
                        createdAt = contribution.createdAt,
                        updatedAt = contribution.updatedAt,
                    )
            } else {
                val maxEntryUpdatedAt = monthEntries.maxOf { it.updatedAt }
                val currentSum = MoneyMath.roundCents(activeEntries.sumOf { it.amount })
                val diff = MoneyMath.roundCents(contribution.amount - currentSum)
                if (contribution.updatedAt > maxEntryUpdatedAt && diff != 0.0) {
                    val adjId = "adj:$monthId:${contribution.updatedAt}"
                    if (adjId !in result) {
                        result[adjId] =
                            SavingsEntry(
                                id = adjId,
                                monthId = monthId,
                                date = Calendar.normalizeDateOnly(contribution.transferredAt) ?: "$monthId-01",
                                amount = diff,
                                note = "Ajuste sincronizado",
                                createdAt = contribution.updatedAt,
                                updatedAt = contribution.updatedAt,
                            )
                    }
                }
            }
        }
        return result
    }

    private fun normalizeCategory(cat: ExpenseCategory): ExpenseCategory? {
        if (cat.id.isEmpty()) return null
        val rawName =
            cat.name
                .trim()
                .ifEmpty { "General" }
                .take(Categories.CATEGORY_NAME_MAX_LENGTH)
        val (name, defaultIcon, defaultTone) = Categories.newCategoryFields(rawName, cat.tone)
        return cat.copy(
            name = name,
            icon = cat.icon.ifEmpty { defaultIcon },
            tone = defaultTone,
            userId = cat.userId.ifEmpty { "demo" },
            updatedAt = cat.updatedAt?.takeIf { IsoTimestamps.isValid(it) },
        )
    }

    private fun normalizeTemplate(
        t: ExpenseTemplate,
        today: LocalDate,
    ): ExpenseTemplate {
        val startDate =
            Calendar.normalizeDateOnly(t.startDate)
                ?: Calendar.normalizeDateOnly(t.createdAt.take(10))
                ?: today.toString()
        val endDate = t.endDate?.let { Calendar.normalizeDateOnly(it) ?: startDate }
        val dueDay = t.dueDay.coerceIn(1, 31)
        val reminder =
            t.reminder?.let {
                it.copy(daysBeforeCharge = ReminderSchedule.clampLeadDays(it.daysBeforeCharge))
            }
        val details =
            ExpenseDetailsHelper.sanitize(
                t.notes,
                t.cancellationUrl,
                t.commitmentEndDate,
                t.paymentMethod,
                t.paymentMethodDetail,
            )
        val amountChanges =
            t.amountChanges
                ?.filter { Calendar.isValidDateOnly(it.from) && it.amount.isFinite() && it.amount > 0.0 }
                ?.associateBy { it.from }
                ?.values
                ?.sortedBy { it.from }
                ?.takeIf { it.isNotEmpty() }
        val pauses =
            t.pauses
                ?.filter { Calendar.isValidDateOnly(it.from) && (it.to == null || (Calendar.isValidDateOnly(it.to) && it.to >= it.from)) }
                ?.associateBy { it.from }
                ?.values
                ?.sortedBy { it.from }
                ?.takeIf { it.isNotEmpty() }
        return t.copy(
            startDate = startDate,
            endDate = endDate,
            dueDay = dueDay,
            reminder = reminder,
            amountChanges = amountChanges,
            pauses = pauses,
            notes = details.notes,
            cancellationUrl = details.cancellationUrl,
            commitmentEndDate = details.commitmentEndDate,
            paymentMethod = details.paymentMethod,
            paymentMethodDetail = details.paymentMethodDetail,
        )
    }

    private fun normalizeCheckin(entry: BalanceCheckin): BalanceCheckin? {
        if (!IsoTimestamps.isValid(entry.updatedAt) || !entry.amount.isFinite()) return null
        val rounded = MoneyMath.roundCents(entry.amount)
        if (!rounded.isFinite()) return null
        return entry.copy(
            amount = rounded,
            deletedAt = entry.deletedAt?.takeIf { IsoTimestamps.isValid(it) },
        )
    }

    private fun normalizeAccount(
        id: String,
        acc: BalanceAccount,
    ): BalanceAccount? {
        if (!BalanceAccounts.isBalanceAccountId(id) || !IsoTimestamps.isValid(acc.updatedAt)) return null
        return acc.copy(
            name = acc.name.trim().take(BalanceAccounts.ACCOUNT_NAME_MAX_LENGTH),
            createdAt = if (IsoTimestamps.isValid(acc.createdAt)) acc.createdAt else acc.updatedAt,
            deletedAt = acc.deletedAt?.takeIf { IsoTimestamps.isValid(it) },
        )
    }

    private fun normalizeReminders(r: ReminderPreferences): ReminderPreferences =
        r.copy(
            defaultDaysBefore = ReminderSchedule.clampLeadDays(r.defaultDaysBefore, ReminderSchedule.DEFAULT_PREFERENCES.defaultDaysBefore),
            longCycleDaysBefore =
                ReminderSchedule.clampLeadDays(
                    r.longCycleDaysBefore,
                    ReminderSchedule.DEFAULT_PREFERENCES.longCycleDaysBefore,
                ),
            pushHour = r.pushHour.coerceIn(0, 23),
            timeZone = if (Calendar.isValidTimeZone(r.timeZone)) r.timeZone else Calendar.APP_TIME_ZONE,
            updatedAt = if (IsoTimestamps.isValid(r.updatedAt)) r.updatedAt else IsoTimestamps.EPOCH,
        )

    fun assignOwner(
        store: ExpenseStore,
        userId: String?,
    ): ExpenseStore {
        if (userId.isNullOrBlank()) return store
        return store.copy(
            categories = store.categories.map { it.copy(userId = userId) },
            templates = store.templates.map { it.copy(userId = userId) },
            overrides = store.overrides.map { it.copy(userId = userId) },
            occurrenceRecords = store.occurrenceRecords.map { it.copy(userId = userId) },
            finance =
                store.finance.copy(
                    incomeEvents = store.finance.incomeEvents.map { it.copy(userId = userId) },
                    monthlySavingsContributions =
                        store.finance.monthlySavingsContributions.mapValues { (_, c) ->
                            c.copy(userId = userId)
                        },
                ),
        )
    }

    fun inferOwnerId(store: ExpenseStore): String? {
        val ids =
            store.templates.map { it.userId } +
                store.overrides.map { it.userId } +
                store.categories.map { it.userId } +
                store.finance.incomeEvents.map { it.userId }
        return ids.firstOrNull { it.isNotBlank() && it != "demo" }
    }
}
