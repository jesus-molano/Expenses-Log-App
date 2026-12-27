package dev.jesusmolano.expenselog.core.model

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject

enum class RecurrenceFrequency(
    val wire: String,
) {
    ONCE("once"),
    MONTHLY("monthly"),
    QUARTERLY("quarterly"),
    YEARLY("yearly"),
    CUSTOM("custom"),
    RRULE("rrule"),
    ;

    companion object {
        fun fromWire(value: String?): RecurrenceFrequency? = entries.firstOrNull { it.wire == value }
    }
}

enum class CustomRecurrenceUnit(
    val wire: String,
) {
    DAY("day"),
    WEEK("week"),
    MONTH("month"),
    YEAR("year"),
    ;

    companion object {
        fun fromWire(value: String?): CustomRecurrenceUnit? = entries.firstOrNull { it.wire == value }
    }
}

enum class OccurrenceStatus(
    val wire: String,
) {
    DUE("due"),
    PAID("paid"),
    SKIPPED("skipped"),
    ;

    companion object {
        fun fromWire(value: String?): OccurrenceStatus? = entries.firstOrNull { it.wire == value }
    }
}

enum class CategoryTone(
    val wire: String,
) {
    BLUE("blue"),
    GREEN("green"),
    ORANGE("orange"),
    ROSE("rose"),
    VIOLET("violet"),
    SLATE("slate"),
    ;

    companion object {
        fun fromWire(value: String?): CategoryTone? = entries.firstOrNull { it.wire == value }
    }
}

enum class PaymentMethod(
    val wire: String,
) {
    CARD("card"),
    DIRECT_DEBIT("direct_debit"),
    TRANSFER("transfer"),
    CASH("cash"),
    BIZUM("bizum"),
    PAYPAL("paypal"),
    OTHER("other"),
    ;

    companion object {
        fun fromWire(value: String?): PaymentMethod? = entries.firstOrNull { it.wire == value }
    }
}

enum class AppLanguage(
    val wire: String,
) {
    ES("es"),
    EN("en"),
    ;

    companion object {
        fun normalize(value: String?): AppLanguage = if (value == "en") EN else ES
    }
}

enum class BalanceAccountRole(
    val wire: String,
) {
    BILLS("bills"),
    SAVINGS("savings"),
    SPENDING("spending"),
    ;

    companion object {
        fun fromWire(value: String?): BalanceAccountRole? = entries.firstOrNull { it.wire == value }
    }
}

enum class BudgetCycleAnchor(
    val wire: String,
) {
    CALENDAR("calendar"),
    PAYDAY("payday"),
    ;

    companion object {
        fun fromWire(value: String?): BudgetCycleAnchor? = entries.firstOrNull { it.wire == value }
    }
}

data class ExpenseCategory(
    val id: String,
    val userId: String,
    val name: String,
    val icon: String,
    val tone: CategoryTone,
    val updatedAt: String? = null,
    val extras: JsonObject = EmptyJsonObject,
)

data class RecurrenceRule(
    val frequency: RecurrenceFrequency,
    val interval: Int? = null,
    val unit: CustomRecurrenceUnit? = null,
    val rrule: String? = null,
    val annualMonth: Int? = null,
)

data class ExpenseAmountChange(
    val from: String,
    val amount: Double,
)

data class ExpensePause(
    val from: String,
    val to: String? = null,
)

data class ExpenseReminderSettings(
    val enabled: Boolean,
    val daysBeforeCharge: Int,
)

data class ExpenseDetails(
    val notes: String? = null,
    val cancellationUrl: String? = null,
    val commitmentEndDate: String? = null,
    val paymentMethod: PaymentMethod? = null,
    val paymentMethodDetail: String? = null,
)

data class ExpenseTemplate(
    val id: String,
    val userId: String,
    val name: String,
    val description: String,
    val amount: Double,
    val currency: String = "EUR",
    val categoryId: String,
    val startDate: String,
    val endDate: String? = null,
    val dueDay: Int,
    val recurrence: RecurrenceRule,
    val reminder: ExpenseReminderSettings? = null,
    val amountChanges: List<ExpenseAmountChange>? = null,
    val pauses: List<ExpensePause>? = null,
    val active: Boolean = true,
    val createdAt: String,
    val updatedAt: String,
    val notes: String? = null,
    val cancellationUrl: String? = null,
    val commitmentEndDate: String? = null,
    val paymentMethod: PaymentMethod? = null,
    val paymentMethodDetail: String? = null,
    val extras: JsonObject = EmptyJsonObject,
) {
    val details: ExpenseDetails
        get() = ExpenseDetails(notes, cancellationUrl, commitmentEndDate, paymentMethod, paymentMethodDetail)
}

data class ReminderPreferences(
    val defaultEnabled: Boolean = false,
    val defaultDaysBefore: Int = 3,
    val longCycleDaysBefore: Int = 14,
    val onChargeDay: Boolean = true,
    val askIfCharged: Boolean = true,
    val monthClose: Boolean = false,
    val payday: Boolean = false,
    val pushHour: Int = 8,
    val timeZone: String = "Atlantic/Canary",
    val updatedAt: String = "1970-01-01T00:00:00.000Z",
    val extras: JsonObject = EmptyJsonObject,
)

data class ExpenseOccurrenceOverride(
    val id: String,
    val userId: String,
    val templateId: String,
    val occurrenceDate: String,
    val dueDate: String? = null,
    val sortOrder: Int? = null,
    val status: OccurrenceStatus = OccurrenceStatus.DUE,
    val name: String? = null,
    val amount: Double? = null,
    val categoryId: String? = null,
    val paidAt: String? = null,
    val amountPaid: Double? = null,
    val note: String? = null,
    val reminderDismissedAt: String? = null,
    val reminderDismissedChargeDate: String? = null,
    val updatedAt: String? = null,
    val statusUpdatedAt: String? = null,
    val extras: JsonObject = EmptyJsonObject,
)

data class ExpenseOccurrenceRecord(
    val id: String,
    val userId: String,
    val templateId: String,
    val occurrenceDate: String,
    val monthId: String,
    val dueDate: String,
    val name: String,
    val description: String,
    val plannedAmount: Double,
    val currency: String = "EUR",
    val categoryId: String,
    val categoryName: String,
    val status: OccurrenceStatus,
    val sortOrder: Int = 0,
    val paidAt: String? = null,
    val amountPaid: Double? = null,
    val source: String = "native",
    val createdAt: String,
    val updatedAt: String,
    val extras: JsonObject = EmptyJsonObject,
)

data class ExpenseOccurrence(
    val id: String,
    val template: ExpenseTemplate,
    val occurrenceDate: String,
    val dueDate: String,
    val estimatedChargeDate: String,
    val estimatedChargeLabel: String,
    val status: OccurrenceStatus,
    val sortOrder: Int,
    val override: ExpenseOccurrenceOverride? = null,
    val record: ExpenseOccurrenceRecord? = null,
)

data class DraftExpense(
    val name: String,
    val description: String = "",
    val amount: Double,
    val categoryName: String = "General",
    val startDate: String? = null,
    val dueDay: Int = 1,
    val endDate: String? = null,
    val recurrence: RecurrenceRule = RecurrenceRule(RecurrenceFrequency.MONTHLY),
    val reminder: ExpenseReminderSettings? = null,
    val notes: String? = null,
    val cancellationUrl: String? = null,
    val commitmentEndDate: String? = null,
    val paymentMethod: PaymentMethod? = null,
    val paymentMethodDetail: String? = null,
)

data class IncomeEvent(
    val id: String,
    val userId: String,
    val name: String,
    val amount: Double,
    val currency: String = "EUR",
    val receivedAt: String,
    val note: String? = null,
    val createdAt: String,
    val updatedAt: String,
    val extras: JsonObject = EmptyJsonObject,
)

data class MonthlySalarySettings(
    val amount: Double,
    val dayOfMonth: Int,
    val updatedAt: String? = null,
    val onlyThisMonth: Boolean? = null,
)

data class SalaryExtraPaySettings(
    val months: List<Int>,
    val amount: Double? = null,
    val updatedAt: String,
)

data class SalaryReceipt(
    val amount: Double,
    val receivedOn: String,
    val updatedAt: String,
    val undone: Boolean? = null,
)

data class MonthlySavingsTarget(
    val amount: Double,
    val updatedAt: String,
)

data class MonthlySavingsContribution(
    val id: String,
    val userId: String,
    val monthId: String,
    val amount: Double,
    val transferredAt: String? = null,
    val source: String = "manual",
    val createdAt: String,
    val updatedAt: String,
)

/** Apunte incremental de ahorro (Fase 2); `amount < 0` representa una retirada. */
data class SavingsEntry(
    val id: String,
    val monthId: String,
    val date: String,
    val amount: Double,
    val note: String? = null,
    val createdAt: String,
    val updatedAt: String,
    val deletedAt: String? = null,
    val extras: JsonObject = EmptyJsonObject,
)

data class MonthClosure(
    val closedAt: String,
    val updatedAt: String,
    val reopenedAt: String? = null,
)

data class BudgetCycleSetting(
    val anchor: BudgetCycleAnchor,
    val updatedAt: String,
)

data class BalanceCheckin(
    val amount: Double,
    val updatedAt: String,
    val deletedAt: String? = null,
)

data class BalanceAccount(
    val name: String,
    val role: BalanceAccountRole,
    val order: Int,
    val createdAt: String,
    val updatedAt: String,
    val deletedAt: String? = null,
    val extras: JsonObject = EmptyJsonObject,
)

data class FinanceStore(
    val incomeEvents: List<IncomeEvent> = emptyList(),
    val monthlySalary: Map<String, MonthlySalarySettings> = emptyMap(),
    val monthlySavingsTargets: Map<String, MonthlySavingsTarget> = emptyMap(),
    val monthlySavingsContributions: Map<String, MonthlySavingsContribution> = emptyMap(),
    val savingsEntries: Map<String, SavingsEntry> = emptyMap(),
    val monthClosures: Map<String, MonthClosure> = emptyMap(),
    val budgetCycle: BudgetCycleSetting? = null,
    val balanceCheckins: Map<String, BalanceCheckin> = emptyMap(),
    val balanceAccounts: Map<String, BalanceAccount> = emptyMap(),
    val accountCheckins: Map<String, BalanceCheckin> = emptyMap(),
    val salaryExtraPays: Map<String, SalaryExtraPaySettings> = emptyMap(),
    val salaryReceipts: Map<String, SalaryReceipt> = emptyMap(),
    val extras: JsonObject = EmptyJsonObject,
)

data class DeletedIds(
    val categories: List<String> = emptyList(),
    val templates: List<String> = emptyList(),
    val overrides: List<String> = emptyList(),
    val incomeEvents: List<String> = emptyList(),
    val occurrenceRecords: List<String> = emptyList(),
    val savingsContributions: List<String> = emptyList(),
    val monthlySalary: List<String> = emptyList(),
    val extras: JsonObject = EmptyJsonObject,
)

data class StorePreferences(
    val themeRaw: String = AppTheme.LEGACY_WEB_DEFAULT_ID,
    val language: AppLanguage = AppLanguage.ES,
    val reminders: ReminderPreferences? = null,
    val extras: JsonObject = EmptyJsonObject,
)

data class ExpenseStore(
    val schemaVersion: Int = 3,
    val categories: List<ExpenseCategory> = emptyList(),
    val templates: List<ExpenseTemplate> = emptyList(),
    val overrides: List<ExpenseOccurrenceOverride> = emptyList(),
    val occurrenceRecords: List<ExpenseOccurrenceRecord> = emptyList(),
    val finance: FinanceStore = FinanceStore(),
    val deleted: DeletedIds = DeletedIds(),
    val preferences: StorePreferences = StorePreferences(),
    val extras: JsonObject = EmptyJsonObject,
)

enum class PlanPhase(
    val wire: String,
) {
    REGISTERED("registered"),
    CURRENT("current"),
    PROJECTED("projected"),
}

data class NextPendingOccurrence(
    val id: String,
    val name: String,
    val dueDate: String,
    val amount: Double,
    val overdue: Boolean,
)

data class MonthlyMoneyPlan(
    val month: String,
    val phase: PlanPhase,
    val plannedIncomeTotal: Double,
    val incomeTotal: Double,
    val fixedIncomeTotal: Double,
    val salaryIncomeTotal: Double,
    val salaryExtraPayTotal: Double,
    val salaryReceipt: SalaryReceipt? = null,
    val extraIncomeTotal: Double,
    val plannedExpensesTotal: Double,
    val paidExpensesTotal: Double,
    val pendingExpensesTotal: Double,
    val expectedExpensesTotal: Double,
    val plannedExpenseCount: Int,
    val paidExpenseCount: Int,
    val pendingExpenseCount: Int,
    val savingsTarget: Double,
    val savingsActual: Double,
    val savingsReserved: Double,
    val savingsGoalRemaining: Double,
    val maxSavingsCapacity: Double,
    val freeAccordingToPlan: Double,
    val rawFreeAccordingToPlan: Double = freeAccordingToPlan,
    val billsShortfall: Double,
    val savingsGoalShortfall: Double,
    val nextPending: NextPendingOccurrence? = null,
)

val EmptyJsonObject: JsonObject = buildJsonObject {}
