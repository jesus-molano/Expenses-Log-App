package dev.jesusmolano.expenselog.core.domain

import dev.jesusmolano.expenselog.core.model.BalanceAccount
import dev.jesusmolano.expenselog.core.model.BalanceAccountRole
import dev.jesusmolano.expenselog.core.model.BalanceCheckin
import dev.jesusmolano.expenselog.core.model.FinanceStore
import dev.jesusmolano.expenselog.core.util.IsoTimestamps

data class BalanceAccountView(
    val id: String,
    val name: String,
    val role: BalanceAccountRole,
    val order: Int,
)

data class BalanceEntry(
    val date: String,
    val amount: Double,
)

data class BalanceTrend(
    val latest: BalanceEntry,
    val previous: BalanceEntry?,
    val delta: Double,
)

object BalanceAccounts {
    const val PRIMARY_ACCOUNT_ID = "primary"
    const val ACCOUNT_NAME_MAX_LENGTH = 40
    const val ACCOUNT_ID_MAX_LENGTH = 80

    private val accountIdPattern = Regex("^[A-Za-z0-9_-]{1,$ACCOUNT_ID_MAX_LENGTH}$")
    private val checkinKeyPattern = Regex("^([A-Za-z0-9_-]{1,$ACCOUNT_ID_MAX_LENGTH}):(\\d{4}-\\d{2}-\\d{2})$")
    private val forbiddenIds = setOf("__proto__", "constructor", "prototype", "toString", "valueOf", "hasOwnProperty")

    fun isBalanceAccountId(value: String?): Boolean = value != null && accountIdPattern.matches(value) && value !in forbiddenIds

    fun accountCheckinKey(
        accountId: String,
        date: String,
    ): String = "$accountId:$date"

    fun parseAccountCheckinKey(key: String): Pair<String, String>? {
        val match = checkinKeyPattern.matchEntire(key) ?: return null
        val accountId = match.groupValues[1]
        val date = match.groupValues[2]
        if (!isBalanceAccountId(accountId) || !Calendar.isValidDateOnly(date)) return null
        return accountId to date
    }

    fun storedBalanceAccount(
        finance: FinanceStore,
        accountId: String,
    ): BalanceAccount? {
        finance.balanceAccounts[accountId]?.let { return it }
        if (accountId != PRIMARY_ACCOUNT_ID) return null
        return BalanceAccount(name = "", role = BalanceAccountRole.BILLS, order = 0, createdAt = "", updatedAt = "")
    }

    fun implicitPrimaryAccount(): BalanceAccount =
        BalanceAccount(
            name = "",
            role = BalanceAccountRole.BILLS,
            order = 0,
            createdAt = IsoTimestamps.EPOCH,
            updatedAt = IsoTimestamps.EPOCH,
        )

    fun isOpen(
        finance: FinanceStore,
        accountId: String,
    ): Boolean {
        val account = storedBalanceAccount(finance, accountId) ?: return false
        return account.deletedAt == null
    }

    fun checkinsOf(
        finance: FinanceStore,
        accountId: String,
    ): Map<String, BalanceCheckin> {
        if (accountId == PRIMARY_ACCOUNT_ID) return finance.balanceCheckins
        return buildMap {
            for ((key, checkin) in finance.accountCheckins) {
                val parsed = parseAccountCheckinKey(key) ?: continue
                if (parsed.first == accountId) put(parsed.second, checkin)
            }
        }
    }

    fun activeEntries(
        finance: FinanceStore,
        accountId: String = PRIMARY_ACCOUNT_ID,
    ): List<BalanceEntry> =
        checkinsOf(finance, accountId)
            .filterValues { it.deletedAt == null }
            .map { (date, checkin) -> BalanceEntry(date, checkin.amount) }
            .sortedBy { it.date }

    fun trend(entries: List<BalanceEntry>): BalanceTrend? {
        val latest = entries.lastOrNull() ?: return null
        val previous = entries.dropLast(1).lastOrNull()
        val delta =
            previous?.let {
                dev.jesusmolano.expenselog.core.util.MoneyMath
                    .roundCents(latest.amount - it.amount)
            } ?: 0.0
        return BalanceTrend(latest, previous, delta)
    }

    fun listAccounts(finance: FinanceStore): List<BalanceAccountView> {
        val list =
            finance.balanceAccounts
                .filterValues { it.deletedAt == null }
                .map { (id, acc) -> id to acc }
                .toMutableList()
        if (PRIMARY_ACCOUNT_ID !in finance.balanceAccounts && finance.balanceCheckins.values.any { it.deletedAt == null }) {
            storedBalanceAccount(finance, PRIMARY_ACCOUNT_ID)?.let { list += PRIMARY_ACCOUNT_ID to it }
        }
        return list
            .sortedWith(compareBy({ it.second.order }, { it.second.createdAt }, { it.first }))
            .map { (id, acc) -> BalanceAccountView(id, acc.name, acc.role, acc.order) }
    }

    fun nextOrder(finance: FinanceStore): Int = maxOf(finance.balanceAccounts.values.maxOfOrNull { it.order } ?: 0, 0) + 1

    fun roleLabel(role: BalanceAccountRole): String =
        when (role) {
            BalanceAccountRole.BILLS -> "Recibos"
            BalanceAccountRole.SAVINGS -> "Ahorro"
            BalanceAccountRole.SPENDING -> "Día a día"
        }

    fun displayName(account: BalanceAccountView): String =
        account.name.ifBlank {
            when (account.role) {
                BalanceAccountRole.BILLS -> "Cuenta de recibos"
                BalanceAccountRole.SAVINGS -> "Cuenta de ahorro"
                BalanceAccountRole.SPENDING -> "Cuenta del día a día"
            }
        }
}
