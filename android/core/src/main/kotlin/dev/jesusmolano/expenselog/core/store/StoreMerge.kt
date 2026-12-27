package dev.jesusmolano.expenselog.core.store

import dev.jesusmolano.expenselog.core.domain.Finance
import dev.jesusmolano.expenselog.core.domain.Overrides
import dev.jesusmolano.expenselog.core.model.BalanceAccount
import dev.jesusmolano.expenselog.core.model.DeletedIds
import dev.jesusmolano.expenselog.core.model.ExpenseStore
import dev.jesusmolano.expenselog.core.model.MonthlySavingsContribution
import dev.jesusmolano.expenselog.core.model.SavingsEntry
import dev.jesusmolano.expenselog.core.util.MoneyMath
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.time.LocalDate

object StoreMerge {
    fun <T> latestUpdated(
        base: T?,
        incoming: T,
        updatedAtOf: (T) -> String?,
    ): T {
        if (base == null) return incoming
        val baseStamp = updatedAtOf(base)
        val incStamp = updatedAtOf(incoming)
        if (incStamp == null) return if (baseStamp != null) base else incoming
        if (baseStamp == null) return incoming
        return if (incStamp >= baseStamp) incoming else base
    }

    fun <T> mergeLatestById(
        base: List<T>,
        incoming: List<T>,
        deletedIds: Collection<String> = emptyList(),
        idOf: (T) -> String,
        updatedAtOf: (T) -> String?,
    ): List<T> {
        val deleted = deletedIds.toSet()
        val map = LinkedHashMap<String, T>()
        for (item in base) {
            val id = idOf(item)
            if (id !in deleted) map[id] = item
        }
        for (item in incoming) {
            val id = idOf(item)
            if (id in deleted) continue
            map[id] = latestUpdated(map[id], item, updatedAtOf)
        }
        return map.values.toList()
    }

    fun merge(
        localStore: ExpenseStore,
        cloudStore: ExpenseStore?,
        today: LocalDate = LocalDate.now(),
        migrateSavingsToEntries: Boolean = false,
    ): ExpenseStore {
        if (cloudStore == null) return localStore
        val local = StoreNormalization.normalize(localStore, today, migrateSavingsToEntries)
        val cloud = StoreNormalization.normalize(cloudStore, today, migrateSavingsToEntries)
        val deleted = mergeDeleted(cloud.deleted, local.deleted)

        val mergedSavingsEntries = mergeSavingsEntries(cloud.finance.savingsEntries, local.finance.savingsEntries)
        val rawMergedContributions =
            mergeContributions(
                cloud.finance.monthlySavingsContributions,
                local.finance.monthlySavingsContributions,
                deleted.savingsContributions,
            )
        val finalSavingsEntries =
            if (migrateSavingsToEntries) {
                StoreNormalization.migrateSavingsEntries(rawMergedContributions, mergedSavingsEntries)
            } else {
                mergedSavingsEntries
            }
        val (mergedContributions, finalDeletedSavingsIds) =
            reconcileDerivedContributions(
                finalSavingsEntries,
                rawMergedContributions,
                deleted.savingsContributions,
            )
        val finalDeleted = deleted.copy(savingsContributions = finalDeletedSavingsIds)

        val merged =
            ExpenseStore(
                schemaVersion = 3,
                categories = mergeLatestById(cloud.categories, local.categories, finalDeleted.categories, { it.id }, { it.updatedAt }),
                templates = mergeLatestById(cloud.templates, local.templates, finalDeleted.templates, { it.id }, { it.updatedAt }),
                overrides = Overrides.dedupeOverrides(cloud.overrides + local.overrides, finalDeleted.overrides),
                occurrenceRecords =
                    mergeLatestById(cloud.occurrenceRecords, local.occurrenceRecords, finalDeleted.occurrenceRecords, {
                        it.id
                    }, { it.updatedAt }),
                finance =
                    cloud.finance.copy(
                        incomeEvents =
                            mergeLatestById(cloud.finance.incomeEvents, local.finance.incomeEvents, finalDeleted.incomeEvents, {
                                it.id
                            }, { it.updatedAt }),
                        monthlySalary =
                            mergeMonthlyMap(cloud.finance.monthlySalary, local.finance.monthlySalary) { it.updatedAt }
                                .filterNot { (monthId, salary) ->
                                    Finance.isSalaryCleared(finalDeleted.monthlySalary, monthId, salary.updatedAt.orEmpty())
                                },
                        monthlySavingsTargets =
                            mergeMonthlyMap(
                                cloud.finance.monthlySavingsTargets,
                                local.finance.monthlySavingsTargets,
                            ) { it.updatedAt },
                        monthlySavingsContributions = mergedContributions,
                        savingsEntries = finalSavingsEntries,
                        monthClosures = mergeMonthlyMap(cloud.finance.monthClosures, local.finance.monthClosures) { it.updatedAt },
                        budgetCycle =
                            local.finance.budgetCycle?.let { latestUpdated(cloud.finance.budgetCycle, it) { bc -> bc.updatedAt } }
                                ?: cloud.finance.budgetCycle,
                        balanceCheckins = mergeMonthlyMap(cloud.finance.balanceCheckins, local.finance.balanceCheckins) { it.updatedAt },
                        balanceAccounts = mergeAccounts(cloud.finance.balanceAccounts, local.finance.balanceAccounts),
                        accountCheckins = mergeMonthlyMap(cloud.finance.accountCheckins, local.finance.accountCheckins) { it.updatedAt },
                        salaryExtraPays = mergeMonthlyMap(cloud.finance.salaryExtraPays, local.finance.salaryExtraPays) { it.updatedAt },
                        salaryReceipts = mergeMonthlyMap(cloud.finance.salaryReceipts, local.finance.salaryReceipts) { it.updatedAt },
                        extras = mergeJsonExtras(cloud.finance.extras, local.finance.extras),
                    ),
                deleted = finalDeleted,
                preferences =
                    local.preferences.copy(
                        reminders =
                            local.preferences.reminders?.let {
                                latestUpdated(cloud.preferences.reminders, it) { r -> r.updatedAt }
                            } ?: cloud.preferences.reminders,
                        extras = mergeJsonExtras(cloud.preferences.extras, local.preferences.extras),
                    ),
                extras = mergeJsonExtras(cloud.extras, local.extras),
            )
        return merged
    }

    private fun mergeDeleted(
        cloud: DeletedIds,
        local: DeletedIds,
    ): DeletedIds =
        DeletedIds(
            categories = (cloud.categories + local.categories).distinct(),
            templates = (cloud.templates + local.templates).distinct(),
            overrides = (cloud.overrides + local.overrides).distinct(),
            incomeEvents = (cloud.incomeEvents + local.incomeEvents).distinct(),
            occurrenceRecords = (cloud.occurrenceRecords + local.occurrenceRecords).distinct(),
            savingsContributions = (cloud.savingsContributions + local.savingsContributions).distinct(),
            monthlySalary = (cloud.monthlySalary + local.monthlySalary).distinct(),
            extras = mergeJsonExtras(cloud.extras, local.extras),
        )

    private fun <T> mergeMonthlyMap(
        cloud: Map<String, T>,
        local: Map<String, T>,
        updatedAtOf: (T) -> String?,
    ): Map<String, T> {
        val result = LinkedHashMap<String, T>(cloud)
        for ((key, value) in local) {
            result[key] = latestUpdated(result[key], value, updatedAtOf)
        }
        return result
    }

    private fun mergeContributions(
        cloud: Map<String, dev.jesusmolano.expenselog.core.model.MonthlySavingsContribution>,
        local: Map<String, dev.jesusmolano.expenselog.core.model.MonthlySavingsContribution>,
        deletedIds: List<String>,
    ): Map<String, dev.jesusmolano.expenselog.core.model.MonthlySavingsContribution> {
        val deleted = deletedIds.toSet()
        return mergeMonthlyMap(cloud, local) { it.updatedAt }.filterValues { it.id !in deleted }
    }

    private fun mergeSavingsEntries(
        cloud: Map<String, SavingsEntry>,
        local: Map<String, SavingsEntry>,
    ): Map<String, SavingsEntry> = mergeMonthlyMap(cloud, local) { it.updatedAt }

    // Mantiene la suma derivada al día cuando dos dispositivos crean apuntes en el mismo mes.
    private fun reconcileDerivedContributions(
        entries: Map<String, SavingsEntry>,
        contributions: Map<String, MonthlySavingsContribution>,
        deletedIds: List<String>,
    ): Pair<Map<String, MonthlySavingsContribution>, List<String>> {
        if (entries.isEmpty()) return contributions to deletedIds
        val nextContributions = contributions.toMutableMap()
        val nextDeletedIds = deletedIds.toMutableList()
        for ((monthId, monthEntries) in entries.values.groupBy { it.monthId }) {
            val maxEntryUpdatedAt = monthEntries.maxOf { it.updatedAt }
            val existing = nextContributions[monthId]
            if (maxEntryUpdatedAt < (existing?.updatedAt ?: "")) continue

            val active = monthEntries.filter { it.deletedAt == null }
            val total = MoneyMath.roundCents(active.sumOf { it.amount }).coerceAtLeast(0.0)
            if (total > 0.0) {
                val id = existing?.id ?: "saving:$monthId"
                val latestDate = active.maxByOrNull { it.date }?.date ?: maxEntryUpdatedAt.take(10)
                val createdAt = existing?.createdAt ?: active.minOf { it.createdAt }
                nextContributions[monthId] =
                    MonthlySavingsContribution(
                        id = id,
                        userId = existing?.userId ?: "demo",
                        monthId = monthId,
                        amount = total,
                        transferredAt = latestDate,
                        source = "manual",
                        createdAt = createdAt,
                        updatedAt = maxEntryUpdatedAt,
                    )
                nextDeletedIds.remove(id)
            } else {
                nextContributions.remove(monthId)
                existing?.id?.let { if (it !in nextDeletedIds) nextDeletedIds += it }
            }
        }
        return nextContributions to nextDeletedIds
    }

    private fun mergeAccounts(
        cloud: Map<String, BalanceAccount>,
        local: Map<String, BalanceAccount>,
    ): Map<String, BalanceAccount> {
        val result = LinkedHashMap<String, BalanceAccount>(cloud)
        for ((id, account) in local) {
            val existing = result[id]
            result[id] =
                when {
                    existing != null && (existing.deletedAt != null) != (account.deletedAt != null) -> {
                        if (existing.deletedAt != null) existing else account
                    }

                    else -> {
                        latestUpdated(existing, account) { it.updatedAt }
                    }
                }
        }
        return result
    }

    /** Misma regla que `mergeUnknownEntries` de TS: mapas por `updatedAt`, listas de strings por unión, escalares gana local. */
    fun mergeJsonExtras(
        cloud: JsonObject,
        local: JsonObject,
    ): JsonObject {
        if (cloud.isEmpty()) return local
        if (local.isEmpty()) return cloud
        return buildJsonObject {
            for ((k, v) in cloud) put(k, v)
            for ((k, value) in local) {
                val existing = cloud[k]
                put(
                    k,
                    when {
                        existing is JsonObject && value is JsonObject -> {
                            buildJsonObject {
                                for ((ek, ev) in existing) put(ek, ev)
                                for ((lk, lv) in value) {
                                    val prev = existing[lk]
                                    val prevStamp = (prev as? JsonObject)?.get("updatedAt")?.jsonPrimitive?.contentOrNull
                                    val nextStamp = (lv as? JsonObject)?.get("updatedAt")?.jsonPrimitive?.contentOrNull
                                    put(lk, latestUpdated(prev, lv) { if (it === prev) prevStamp else nextStamp })
                                }
                            }
                        }

                        existing is JsonArray && value is JsonArray &&
                            existing.all { it is JsonPrimitive && it.isString } &&
                            value.all { it is JsonPrimitive && it.isString } -> {
                            buildJsonArray {
                                (existing.map { it.jsonPrimitive.content } + value.map { it.jsonPrimitive.content })
                                    .distinct()
                                    .forEach { add(JsonPrimitive(it)) }
                            }
                        }

                        else -> {
                            value
                        }
                    },
                )
            }
        }
    }
}
