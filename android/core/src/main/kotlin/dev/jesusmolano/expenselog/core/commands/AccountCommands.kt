package dev.jesusmolano.expenselog.core.commands

import dev.jesusmolano.expenselog.core.domain.BalanceAccounts
import dev.jesusmolano.expenselog.core.domain.Calendar
import dev.jesusmolano.expenselog.core.model.BalanceAccount
import dev.jesusmolano.expenselog.core.model.BalanceAccountRole
import dev.jesusmolano.expenselog.core.model.BalanceCheckin
import dev.jesusmolano.expenselog.core.model.ExpenseStore
import dev.jesusmolano.expenselog.core.util.IsoTimestamps
import dev.jesusmolano.expenselog.core.util.MoneyMath
import java.time.Instant
import java.util.UUID

object AccountCommands {
    fun addAccount(
        store: ExpenseStore,
        name: String,
        role: BalanceAccountRole,
        now: Instant = Instant.now(),
        id: String = "account-${UUID.randomUUID()}",
    ): ExpenseStore {
        if (!BalanceAccounts.isBalanceAccountId(id) || id == BalanceAccounts.PRIMARY_ACCOUNT_ID || id in store.finance.balanceAccounts) {
            return store
        }
        val stamp = IsoTimestamps.format(now)
        val account =
            BalanceAccount(
                name = cleanName(name),
                role = role,
                order = BalanceAccounts.nextOrder(store.finance),
                createdAt = stamp,
                updatedAt = stamp,
            )
        return store.copy(finance = store.finance.copy(balanceAccounts = store.finance.balanceAccounts + (id to account)))
    }

    fun updateAccount(
        store: ExpenseStore,
        accountId: String,
        name: String? = null,
        role: BalanceAccountRole? = null,
        now: Instant = Instant.now(),
    ): ExpenseStore {
        val current = BalanceAccounts.storedBalanceAccount(store.finance, accountId) ?: return store
        if (current.deletedAt != null) return store
        val nextName = name?.let(::cleanName) ?: current.name
        val nextRole = role ?: current.role
        if (nextName == current.name && nextRole == current.role) return store
        val stamp = IsoTimestamps.after(current.updatedAt.ifEmpty { null }, now)
        val updated = current.copy(name = nextName, role = nextRole, createdAt = current.createdAt.ifEmpty { stamp }, updatedAt = stamp)
        return store.copy(finance = store.finance.copy(balanceAccounts = store.finance.balanceAccounts + (accountId to updated)))
    }

    fun deleteAccount(
        store: ExpenseStore,
        accountId: String,
        now: Instant = Instant.now(),
    ): ExpenseStore {
        val current = BalanceAccounts.storedBalanceAccount(store.finance, accountId) ?: return store
        if (current.deletedAt != null) return store
        val stamp = IsoTimestamps.after(current.updatedAt.ifEmpty { null }, now)
        val deletedAcc = current.copy(createdAt = current.createdAt.ifEmpty { stamp }, deletedAt = stamp, updatedAt = stamp)
        val nextAccounts = store.finance.balanceAccounts + (accountId to deletedAcc)
        return if (accountId == BalanceAccounts.PRIMARY_ACCOUNT_ID) {
            val nextCheckins =
                store.finance.balanceCheckins.mapValues { (_, c) ->
                    if (c.deletedAt != null) c else IsoTimestamps.after(c.updatedAt, now).let { c.copy(deletedAt = it, updatedAt = it) }
                }
            store.copy(finance = store.finance.copy(balanceAccounts = nextAccounts, balanceCheckins = nextCheckins))
        } else {
            val nextCheckins =
                store.finance.accountCheckins.mapValues { (key, c) ->
                    if (BalanceAccounts.parseAccountCheckinKey(key)?.first == accountId && c.deletedAt == null) {
                        val ts = IsoTimestamps.after(c.updatedAt, now)
                        c.copy(deletedAt = ts, updatedAt = ts)
                    } else {
                        c
                    }
                }
            store.copy(finance = store.finance.copy(balanceAccounts = nextAccounts, accountCheckins = nextCheckins))
        }
    }

    fun recordBalance(
        store: ExpenseStore,
        accountId: String,
        date: String,
        amount: Double,
        now: Instant = Instant.now(),
    ): ExpenseStore {
        if (!BalanceAccounts.isOpen(store.finance, accountId)) return store
        if (accountId == BalanceAccounts.PRIMARY_ACCOUNT_ID) return FinanceCommands.recordBalance(store, date, amount, now)
        val rounded = MoneyMath.roundCents(amount)
        if (!Calendar.isValidDateOnly(date) || !rounded.isFinite()) return store
        val key = BalanceAccounts.accountCheckinKey(accountId, date)
        val existing = store.finance.accountCheckins[key]
        return store.copy(
            finance =
                store.finance.copy(
                    accountCheckins =
                        store.finance.accountCheckins + (key to BalanceCheckin(rounded, IsoTimestamps.after(existing?.updatedAt, now))),
                ),
        )
    }

    fun deleteBalance(
        store: ExpenseStore,
        accountId: String,
        date: String,
        now: Instant = Instant.now(),
    ): ExpenseStore {
        if (accountId == BalanceAccounts.PRIMARY_ACCOUNT_ID) {
            val next = FinanceCommands.deleteBalance(store, date, now)
            if (next === store || accountId in store.finance.balanceAccounts) return next
            return next.copy(
                finance =
                    next.finance.copy(
                        balanceAccounts = next.finance.balanceAccounts + (accountId to BalanceAccounts.implicitPrimaryAccount()),
                    ),
            )
        }
        val key = BalanceAccounts.accountCheckinKey(accountId, date)
        val existing = store.finance.accountCheckins[key] ?: return store
        if (existing.deletedAt != null) return store
        val stamp = IsoTimestamps.after(existing.updatedAt, now)
        return store.copy(
            finance =
                store.finance.copy(
                    accountCheckins = store.finance.accountCheckins + (key to existing.copy(deletedAt = stamp, updatedAt = stamp)),
                ),
        )
    }

    private fun cleanName(name: String): String = name.trim().replace(Regex("\\s+"), " ").take(BalanceAccounts.ACCOUNT_NAME_MAX_LENGTH)
}
