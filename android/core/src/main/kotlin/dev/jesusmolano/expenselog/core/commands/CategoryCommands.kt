package dev.jesusmolano.expenselog.core.commands

import dev.jesusmolano.expenselog.core.domain.Categories
import dev.jesusmolano.expenselog.core.domain.CategoryInput
import dev.jesusmolano.expenselog.core.domain.Finance
import dev.jesusmolano.expenselog.core.domain.Overrides
import dev.jesusmolano.expenselog.core.model.BudgetCycleAnchor
import dev.jesusmolano.expenselog.core.model.BudgetCycleSetting
import dev.jesusmolano.expenselog.core.model.CategoryTone
import dev.jesusmolano.expenselog.core.model.ExpenseCategory
import dev.jesusmolano.expenselog.core.model.ExpenseOccurrenceOverride
import dev.jesusmolano.expenselog.core.model.ExpenseStore
import dev.jesusmolano.expenselog.core.model.FinanceStore
import dev.jesusmolano.expenselog.core.model.OccurrenceStatus
import dev.jesusmolano.expenselog.core.store.BackupScope
import dev.jesusmolano.expenselog.core.store.StoreMerge
import dev.jesusmolano.expenselog.core.store.StoreNormalization
import dev.jesusmolano.expenselog.core.util.IsoTimestamps
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

object CategoryCommands {
    fun create(
        store: ExpenseStore,
        input: CategoryInput,
        now: String = IsoTimestamps.now(),
    ): Pair<ExpenseStore, String?> {
        val name = input.name.trim().take(Categories.CATEGORY_NAME_MAX_LENGTH)
        ExpenseCommands.findCategoryByName(store.categories, name)?.let { return store to it.id }
        if (Categories.validateName(store.categories, name) != null) return store to null
        val (resolvedName, icon, tone) = Categories.newCategoryFields(name, input.tone)
        val cat = ExpenseCategory("cat-${UUID.randomUUID()}", "demo", resolvedName, icon, tone, now)
        return store.copy(categories = store.categories + cat) to cat.id
    }

    fun update(
        store: ExpenseStore,
        categoryId: String,
        name: String? = null,
        tone: CategoryTone? = null,
        now: String = IsoTimestamps.now(),
    ): ExpenseStore {
        val prev = store.categories.firstOrNull { it.id == categoryId } ?: return store
        val nextName = name?.trim() ?: prev.name
        if (nextName != prev.name && Categories.validateName(store.categories, nextName, categoryId) != null) return store
        val nextTone = tone ?: prev.tone
        if (nextName == prev.name && nextTone == prev.tone) return store
        return store.copy(
            categories =
                store.categories.map {
                    if (it.id == categoryId) it.copy(name = nextName, tone = nextTone, updatedAt = now) else it
                },
        )
    }

    fun delete(
        store: ExpenseStore,
        categoryId: String,
        replacementName: String,
        now: String = IsoTimestamps.now(),
    ): ExpenseStore {
        if (store.categories.none { it.id == categoryId }) return store
        val without =
            store.copy(
                categories = store.categories.filter { it.id != categoryId },
                deleted = store.deleted.copy(categories = (store.deleted.categories + categoryId).distinct()),
            )
        val inUse =
            store.templates.any { it.categoryId == categoryId } ||
                store.overrides.any { it.categoryId == categoryId } ||
                store.occurrenceRecords.any { it.categoryId == categoryId }
        if (!inUse) return without
        val (withRepl, targetId) = ExpenseCommands.findOrCreateCategory(without, replacementName, now)
        val target = withRepl.categories.firstOrNull { it.id == targetId } ?: return store
        return withRepl.copy(
            templates =
                withRepl.templates.map {
                    if (it.categoryId ==
                        categoryId
                    ) {
                        it.copy(categoryId = target.id, updatedAt = now)
                    } else {
                        it
                    }
                },
            overrides =
                withRepl.overrides.map {
                    if (it.categoryId ==
                        categoryId
                    ) {
                        it.copy(categoryId = target.id, updatedAt = now)
                    } else {
                        it
                    }
                },
            occurrenceRecords =
                withRepl.occurrenceRecords.map {
                    if (it.categoryId == categoryId) it.copy(categoryId = target.id, categoryName = target.name, updatedAt = now) else it
                },
        )
    }
}

enum class ImportMode { MERGE, REPLACE }

object BackupCommands {
    fun importStore(
        current: ExpenseStore,
        imported: ExpenseStore,
        mode: ImportMode,
        scope: BackupScope,
        now: Instant = Instant.now(),
        today: LocalDate = LocalDate.now(),
    ): ExpenseStore {
        if (mode == ImportMode.MERGE) {
            val incoming =
                if (scope ==
                    BackupScope.ALL
                ) {
                    imported
                } else {
                    imported.copy(finance = FinanceStore(), preferences = current.preferences)
                }
            return StoreMerge.merge(current, incoming, today, migrateSavingsToEntries = true)
        }
        return replaceStoreContents(current, imported, scope, now, today)
    }

    fun replaceStoreContents(
        current: ExpenseStore,
        file: ExpenseStore,
        scope: BackupScope,
        now: Instant = Instant.now(),
        today: LocalDate = LocalDate.now(),
    ): ExpenseStore {
        val stamp = IsoTimestamps.format(now)
        val suffix = "-r${now.toEpochMilli().toString(36)}"
        val blockedCategories =
            (
                current.deleted.categories +
                    if (scope ==
                        BackupScope.ALL
                    ) {
                        file.deleted.categories
                    } else {
                        emptyList()
                    }
            ).toSet()
        val blockedTemplates = (current.deleted.templates + if (scope == BackupScope.ALL) file.deleted.templates else emptyList()).toSet()
        val blockedRecords =
            (
                current.deleted.occurrenceRecords +
                    if (scope == BackupScope.ALL) file.deleted.occurrenceRecords else emptyList()
            ).toSet()
        val blockedIncome =
            (
                current.deleted.incomeEvents +
                    if (scope ==
                        BackupScope.ALL
                    ) {
                        file.deleted.incomeEvents
                    } else {
                        emptyList()
                    }
            ).toSet()

        val catRemap = file.categories.filter { it.id in blockedCategories }.associate { it.id to "${it.id}$suffix" }
        val tplRemap =
            file.templates
                .filter { it.id in blockedTemplates }
                .associate { it.id to "${it.id}$suffix" }
                .toMutableMap()
        val fileTplIds = file.templates.map { it.id }.toSet()
        for (rec in file.occurrenceRecords) {
            if (rec.templateId !in fileTplIds && rec.id in blockedRecords) {
                tplRemap[rec.templateId] = "${rec.templateId}$suffix"
            }
        }
        val incRemap =
            if (scope == BackupScope.ALL) {
                file.finance.incomeEvents
                    .filter { it.id in blockedIncome }
                    .associate { it.id to "${it.id}$suffix" }
            } else {
                emptyMap()
            }

        val categories = file.categories.map { c -> c.copy(id = catRemap[c.id] ?: c.id, updatedAt = stamp) }
        val templates =
            file.templates.map { t ->
                t.copy(id = tplRemap[t.id] ?: t.id, categoryId = catRemap[t.categoryId] ?: t.categoryId, updatedAt = stamp)
            }
        val templateIds = templates.map { it.id }.toSet()
        val importedOverrides =
            file.overrides.map { o ->
                val nextTpl = tplRemap[o.templateId] ?: o.templateId
                o.copy(
                    id = Overrides.overrideIdFor(nextTpl, o.occurrenceDate),
                    templateId = nextTpl,
                    categoryId = o.categoryId?.let { catRemap[it] ?: it },
                    updatedAt = stamp,
                    statusUpdatedAt = stamp,
                )
            }
        val importedKeys = importedOverrides.map { Overrides.occurrenceKeyOf(it) }.toSet()
        val neutralOverrides =
            current.overrides
                .filter { it.templateId in templateIds && Overrides.occurrenceKeyOf(it) !in importedKeys }
                .map {
                    ExpenseOccurrenceOverride(
                        id = Overrides.overrideIdFor(it.templateId, it.occurrenceDate),
                        userId = it.userId,
                        templateId = it.templateId,
                        occurrenceDate = it.occurrenceDate,
                        status = OccurrenceStatus.DUE,
                        updatedAt = stamp,
                        statusUpdatedAt = stamp,
                    )
                }

        val finance =
            if (scope == BackupScope.ALL) {
                val base = file.finance
                base.copy(
                    incomeEvents = base.incomeEvents.map { it.copy(id = incRemap[it.id] ?: it.id, updatedAt = stamp) },
                    monthlySalary = base.monthlySalary.mapValues { it.value.copy(updatedAt = stamp) },
                    monthlySavingsTargets = base.monthlySavingsTargets.mapValues { it.value.copy(updatedAt = stamp) },
                    monthlySavingsContributions = base.monthlySavingsContributions.mapValues { it.value.copy(updatedAt = stamp) },
                    savingsEntries = base.savingsEntries.mapValues { it.value.copy(updatedAt = stamp) },
                    monthClosures =
                        current.finance.monthClosures
                            .filterKeys { it !in base.monthClosures }
                            .mapValues { it.value.copy(reopenedAt = stamp, updatedAt = stamp) } +
                            base.monthClosures.mapValues { it.value.copy(updatedAt = stamp) },
                    budgetCycle =
                        base.budgetCycle?.copy(updatedAt = stamp)
                            ?: current.finance.budgetCycle?.let { BudgetCycleSetting(BudgetCycleAnchor.CALENDAR, stamp) },
                    balanceCheckins =
                        current.finance.balanceCheckins
                            .filterKeys { it !in base.balanceCheckins }
                            .mapValues { it.value.copy(deletedAt = stamp, updatedAt = stamp) } +
                            base.balanceCheckins.mapValues { it.value.copy(updatedAt = stamp) },
                    accountCheckins =
                        current.finance.accountCheckins
                            .filterKeys { it !in base.accountCheckins }
                            .mapValues { it.value.copy(deletedAt = stamp, updatedAt = stamp) } +
                            base.accountCheckins.mapValues { it.value.copy(updatedAt = stamp) },
                    balanceAccounts =
                        current.finance.balanceAccounts
                            .filterKeys { it !in base.balanceAccounts }
                            .mapValues { (_, acc) -> if (acc.deletedAt != null) acc else acc.copy(deletedAt = stamp, updatedAt = stamp) } +
                            base.balanceAccounts.mapValues { it.value.copy(updatedAt = stamp) },
                    salaryExtraPays = base.salaryExtraPays.mapValues { it.value.copy(updatedAt = stamp) },
                    salaryReceipts =
                        current.finance.salaryReceipts
                            .filterKeys { it !in base.salaryReceipts }
                            .mapValues { it.value.copy(undone = true, updatedAt = stamp) } +
                            base.salaryReceipts.mapValues { it.value.copy(updatedAt = stamp) },
                )
            } else {
                current.finance
            }

        val prefs =
            if (scope == BackupScope.ALL && file.preferences.reminders != null) {
                current.preferences.copy(reminders = file.preferences.reminders.copy(updatedAt = stamp))
            } else {
                current.preferences
            }

        val base =
            ExpenseStore(
                schemaVersion = 3,
                categories = categories,
                templates = templates,
                overrides = importedOverrides + neutralOverrides,
                occurrenceRecords =
                    file.occurrenceRecords.map { r ->
                        val nextTpl = tplRemap[r.templateId] ?: r.templateId
                        r.copy(
                            id = Finance.occurrenceRecordId(nextTpl, r.occurrenceDate),
                            templateId = nextTpl,
                            categoryId = catRemap[r.categoryId] ?: r.categoryId,
                            updatedAt = stamp,
                        )
                    },
                finance = finance,
                deleted = current.deleted,
                preferences = prefs,
            )
        val materialized = Finance.materializeClosedOccurrenceRecords(base, today)
        val records = materialized.occurrenceRecords.map { it.copy(updatedAt = stamp) }
        val keptCat = categories.map { it.id }.toSet()
        val keptTpl = templateIds
        val keptOvr = (importedOverrides + neutralOverrides).map { it.id }.toSet()
        val keptRec = records.map { it.id }.toSet()
        val keptInc = finance.incomeEvents.map { it.id }.toSet()
        val currentRecIds = Finance.materializeClosedOccurrenceRecords(current, today).occurrenceRecords.map { it.id }

        val deleted =
            current.deleted.copy(
                categories = (current.deleted.categories + current.categories.map { it.id }).distinct().filter { it !in keptCat },
                templates = (current.deleted.templates + current.templates.map { it.id }).distinct().filter { it !in keptTpl },
                overrides =
                    (current.deleted.overrides + current.overrides.filter { it.templateId !in keptTpl }.map { it.id }).distinct().filter {
                        it !in
                            keptOvr
                    },
                occurrenceRecords = (current.deleted.occurrenceRecords + currentRecIds).distinct().filter { it !in keptRec },
                incomeEvents =
                    if (scope == BackupScope.ALL) {
                        (current.deleted.incomeEvents + current.finance.incomeEvents.map { it.id }).distinct().filter { it !in keptInc }
                    } else {
                        current.deleted.incomeEvents
                    },
                monthlySalary =
                    if (scope == BackupScope.ALL) {
                        (
                            current.deleted.monthlySalary +
                                current.finance.monthlySalary.keys
                                    .filter { it !in finance.monthlySalary }
                                    .map { Finance.salaryClearedTombstone(stamp, it) }
                        ).distinct()
                    } else {
                        current.deleted.monthlySalary
                    },
            )
        return StoreNormalization.normalize(
            base.copy(occurrenceRecords = records, deleted = deleted),
            today,
            migrateSavingsToEntries = true,
        )
    }
}
