package dev.jesusmolano.expenselog.data

import dev.jesusmolano.expenselog.BuildConfig
import dev.jesusmolano.expenselog.core.capture.CaptureIntent
import dev.jesusmolano.expenselog.core.capture.ResolvedCaptureCommand
import dev.jesusmolano.expenselog.core.commands.AccountCommands
import dev.jesusmolano.expenselog.core.commands.BackupCommands
import dev.jesusmolano.expenselog.core.commands.CategoryCommands
import dev.jesusmolano.expenselog.core.commands.ExpenseCommands
import dev.jesusmolano.expenselog.core.commands.FinanceCommands
import dev.jesusmolano.expenselog.core.commands.OccurrenceEditPatch
import dev.jesusmolano.expenselog.core.commands.SalaryScope
import dev.jesusmolano.expenselog.core.commands.SeriesAmountScope
import dev.jesusmolano.expenselog.core.commands.SeriesCommands
import dev.jesusmolano.expenselog.core.domain.BalanceAccounts
import dev.jesusmolano.expenselog.core.domain.BudgetCycles
import dev.jesusmolano.expenselog.core.domain.BudgetMonth
import dev.jesusmolano.expenselog.core.domain.Calendar
import dev.jesusmolano.expenselog.core.domain.CategoryInput
import dev.jesusmolano.expenselog.core.domain.Finance
import dev.jesusmolano.expenselog.core.model.BalanceAccountRole
import dev.jesusmolano.expenselog.core.model.BudgetCycleAnchor
import dev.jesusmolano.expenselog.core.model.CategoryTone
import dev.jesusmolano.expenselog.core.model.DraftExpense
import dev.jesusmolano.expenselog.core.model.ExpenseOccurrence
import dev.jesusmolano.expenselog.core.model.ExpensePause
import dev.jesusmolano.expenselog.core.model.ExpenseReminderSettings
import dev.jesusmolano.expenselog.core.model.ExpenseStore
import dev.jesusmolano.expenselog.core.model.ExpenseTemplate
import dev.jesusmolano.expenselog.core.model.OccurrenceStatus
import dev.jesusmolano.expenselog.core.model.ReminderPreferences
import dev.jesusmolano.expenselog.core.store.BackupScope
import dev.jesusmolano.expenselog.core.store.SnapshotMeta
import dev.jesusmolano.expenselog.core.store.SnapshotReason
import dev.jesusmolano.expenselog.core.store.StoreNormalization
import dev.jesusmolano.expenselog.core.util.IsoTimestamps
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.time.Instant
import java.time.LocalDate

/**
 * Resultado reversible de una mutación para alimentar `UndoBar` de forma consistente.
 */
data class UndoTicket(
    val message: String,
    val undo: () -> Unit,
)

/**
 * Borrador persistido en memoria mientras el usuario cierra/reabre la hoja de alta.
 */
data class AddExpenseDraftState(
    val amountText: String = "",
    val name: String = "",
    val dueDay: Int = LocalDate.now().dayOfMonth,
    val startDate: String = LocalDate.now().toString(),
    val categoryName: String = "General",
    val frequency: dev.jesusmolano.expenselog.core.model.RecurrenceFrequency =
        dev.jesusmolano.expenselog.core.model.RecurrenceFrequency.MONTHLY,
    val annualMonth: Int? = null,
    val interval: Int? = null,
    val unit: dev.jesusmolano.expenselog.core.model.CustomRecurrenceUnit? = null,
    val rrule: String? = null,
    val description: String = "",
    val reminderEnabled: Boolean = false,
    val reminderDaysBefore: Int = 3,
    val notes: String = "",
    val cancellationUrl: String = "",
    val commitmentEndDate: String = "",
    val quickCaptureText: String = "",
    val markInitialPaid: Boolean = false,
)

/**
 * Única puerta de escritura de la app: envuelve todos los comandos de `:core`, persiste de forma
 * atómica, crea instantáneas diarias, dispara `SyncEngine` y notifica avisos/widget.
 */
class ExpenseRepository(
    private val localStorage: StoreLocalStorage,
    private val snapshotStore: LocalSnapshotStore,
    private val syncEngine: SyncEngine,
    private val currentUserIdProvider: () -> String?,
    private val onDataChanged: (ExpenseStore) -> Unit = {},
    private val todayProvider: () -> LocalDate = LocalDate::now,
    private val nowProvider: () -> Instant = Instant::now,
) {
    private val storeFlow = MutableStateFlow(ExpenseStore(schemaVersion = 3))
    val store: StateFlow<ExpenseStore> = storeFlow.asStateFlow()

    private val viewMonthFlow = MutableStateFlow(todayProvider().toString().take(7))
    val viewMonthId: StateFlow<String> = viewMonthFlow.asStateFlow()

    private val draftFlow = MutableStateFlow(AddExpenseDraftState())
    val addExpenseDraft: StateFlow<AddExpenseDraftState> = draftFlow.asStateFlow()

    private val recoveredCorruptFlow = MutableStateFlow<File?>(null)
    val recoveredCorruptFile: StateFlow<File?> = recoveredCorruptFlow.asStateFlow()

    private var currentOwnerId: String? = null
    private var currentRevision: Long? = null
    private var currentDirty: Boolean = false

    init {
        reloadFromDisk()
    }

    fun reloadFromDisk() {
        val today = todayProvider()
        when (val read = localStorage.read(today)) {
            is LocalStoreReadResult.Loaded -> {
                currentOwnerId = read.envelope.ownerId
                currentRevision = read.envelope.revision
                currentDirty = read.envelope.dirty
                storeFlow.value = read.envelope.store
                syncViewMonthToActive(read.envelope.store, today)
                snapshotStore.saveIfNeeded(read.envelope.store, SnapshotReason.DAILY, nowProvider(), today)
            }

            is LocalStoreReadResult.RecoveredFromCorrupt -> {
                recoveredCorruptFlow.value = read.quarantineFile
                currentOwnerId = null
                currentRevision = null
                currentDirty = false
                storeFlow.value = ExpenseStore(schemaVersion = 3)
                syncViewMonthToActive(storeFlow.value, today)
            }

            is LocalStoreReadResult.Empty -> {
                currentOwnerId = null
                currentRevision = null
                currentDirty = false
                storeFlow.value = ExpenseStore(schemaVersion = 3)
                syncViewMonthToActive(storeFlow.value, today)
            }
        }
    }

    fun applySyncedEnvelope(envelope: LocalStoreEnvelope) {
        currentOwnerId = envelope.ownerId
        currentRevision = envelope.revision
        currentDirty = envelope.dirty
        storeFlow.value = envelope.store
        onDataChanged(envelope.store)
    }

    fun dismissCorruptNotice() {
        recoveredCorruptFlow.value = null
    }

    fun setViewMonth(monthId: String) {
        viewMonthFlow.value = monthId
    }

    fun stepViewMonth(delta: Int) {
        viewMonthFlow.value = BudgetCycles.addMonthId(viewMonthFlow.value, delta)
    }

    fun resetViewMonthToActive() {
        syncViewMonthToActive(storeFlow.value, todayProvider())
    }

    fun updateDraft(transform: (AddExpenseDraftState) -> AddExpenseDraftState) {
        draftFlow.value = transform(draftFlow.value)
    }

    fun clearDraft() {
        draftFlow.value =
            AddExpenseDraftState(
                dueDay = todayProvider().dayOfMonth,
                startDate = todayProvider().toString(),
            )
    }

    // --- Comandos de cobros y series ---

    fun togglePaid(occurrence: ExpenseOccurrence): UndoTicket {
        val current = storeFlow.value
        val snapshot = ExpenseCommands.captureUndoSnapshot(current, occurrence)
        val next = ExpenseCommands.togglePaid(current, occurrence, nowProvider())
        commit(next)
        val label =
            if (occurrence.status == OccurrenceStatus.PAID) {
                "Marcado pendiente: ${occurrence.template.name}"
            } else {
                "Pagado: ${occurrence.template.name}"
            }
        return UndoTicket(label) { restoreUndoSnapshot(snapshot) }
    }

    fun payOccurrence(
        occurrence: ExpenseOccurrence,
        amountPaid: Double,
        paidAt: String? = null,
    ): UndoTicket {
        val current = storeFlow.value
        val snapshot = ExpenseCommands.captureUndoSnapshot(current, occurrence)
        val next = ExpenseCommands.payOccurrence(current, occurrence, amountPaid, paidAt, nowProvider())
        commit(next)
        return UndoTicket("Pago guardado: ${occurrence.template.name}") { restoreUndoSnapshot(snapshot) }
    }

    fun skipOccurrence(occurrence: ExpenseOccurrence): UndoTicket {
        val current = storeFlow.value
        val snapshot = ExpenseCommands.captureUndoSnapshot(current, occurrence)
        val next = ExpenseCommands.skipOccurrence(current, occurrence, IsoTimestamps.format(nowProvider()))
        commit(next)
        return UndoTicket("Saltado: ${occurrence.template.name}") { restoreUndoSnapshot(snapshot) }
    }

    fun restoreOccurrence(occurrence: ExpenseOccurrence): UndoTicket {
        val current = storeFlow.value
        val snapshot = ExpenseCommands.captureUndoSnapshot(current, occurrence)
        val next = ExpenseCommands.restoreOccurrence(current, occurrence, IsoTimestamps.format(nowProvider()))
        commit(next)
        return UndoTicket("Restaurado: ${occurrence.template.name}") { restoreUndoSnapshot(snapshot) }
    }

    fun dismissOccurrenceReminder(occurrence: ExpenseOccurrence): UndoTicket {
        val current = storeFlow.value
        val snapshot = ExpenseCommands.captureUndoSnapshot(current, occurrence)
        val next = ExpenseCommands.dismissLastChanceReminder(current, occurrence, IsoTimestamps.format(nowProvider()))
        commit(next)
        return UndoTicket("Aviso silenciado: ${occurrence.template.name}") { restoreUndoSnapshot(snapshot) }
    }

    fun editOccurrence(
        occurrence: ExpenseOccurrence,
        patch: OccurrenceEditPatch,
    ): UndoTicket {
        val current = storeFlow.value
        val snapshot = ExpenseCommands.captureUndoSnapshot(current, occurrence)
        val next =
            ExpenseCommands.editOccurrence(
                store = current,
                occurrence = occurrence,
                patch = patch,
                today = todayProvider().toString(),
                now = nowProvider(),
            )
        commit(next)
        return UndoTicket("Cobro actualizado: ${occurrence.template.name}") { restoreUndoSnapshot(snapshot) }
    }

    fun moveOccurrenceSeries(
        occurrence: ExpenseOccurrence,
        dueDate: String,
    ): UndoTicket {
        val current = storeFlow.value
        val snapshot = ExpenseCommands.captureUndoSnapshot(current, occurrence)
        val next = ExpenseCommands.moveOccurrenceSeries(current, occurrence, dueDate, todayProvider())
        commit(next)
        return UndoTicket("Serie movida: ${occurrence.template.name}") { restoreUndoSnapshot(snapshot) }
    }

    fun addExpense(
        draft: DraftExpense,
        initialStatus: OccurrenceStatus = OccurrenceStatus.DUE,
    ): UndoTicket {
        val current = storeFlow.value
        val next =
            ExpenseCommands.addExpense(
                store = current,
                draft = draft,
                initialStatus = initialStatus,
                today = todayProvider(),
                now = IsoTimestamps.format(nowProvider()),
            )
        val createdTemplateId = next.templates.firstOrNull { t -> current.templates.none { it.id == t.id } }?.id
        commit(next)
        return UndoTicket("Gasto añadido: ${draft.name}") {
            createdTemplateId?.let { commit(ExpenseCommands.deleteExpense(storeFlow.value, it)) }
        }
    }

    fun addExpensesBatch(
        drafts: List<DraftExpense>,
        initialStatus: OccurrenceStatus = OccurrenceStatus.DUE,
    ): UndoTicket {
        if (drafts.isEmpty()) return UndoTicket("Sin gastos nuevos") {}
        val current = storeFlow.value
        val existingIds = current.templates.map { it.id }.toSet()
        val nowIso = IsoTimestamps.format(nowProvider())
        var next = current
        for (draft in drafts) {
            next =
                ExpenseCommands.addExpense(
                    store = next,
                    draft = draft,
                    initialStatus = initialStatus,
                    today = todayProvider(),
                    now = nowIso,
                )
        }
        val createdIds = next.templates.map { it.id }.filter { it !in existingIds }
        commit(next)
        val label = if (drafts.size == 1) "Gasto añadido: ${drafts.first().name}" else "${drafts.size} gastos añadidos"
        return UndoTicket(label) {
            var after = storeFlow.value
            createdIds.forEach { after = ExpenseCommands.deleteExpense(after, it) }
            commit(after)
        }
    }

    fun executeCaptureCommand(
        resolved: ResolvedCaptureCommand,
        moveSeries: Boolean = false,
    ): UndoTicket? {
        val occ = resolved.occurrence ?: return null
        if (resolved.issue != null) return null
        return when (resolved.command.intent) {
            CaptureIntent.PAY -> {
                val amount = resolved.amount ?: occ.template.amount
                payOccurrence(occ, amount, null)
            }

            CaptureIntent.SKIP -> {
                skipOccurrence(occ)
            }

            CaptureIntent.MOVE -> {
                val target = resolved.newDueDate ?: return null
                if (moveSeries && resolved.canMoveSeries) {
                    moveOccurrenceSeries(occ, target)
                } else {
                    editOccurrence(occ, OccurrenceEditPatch(dueDate = target))
                }
            }

            else -> {
                null
            }
        }
    }

    fun updateTemplate(
        templateId: String,
        amountScope: SeriesAmountScope? = null,
        nextAmount: Double? = null,
        transform: (ExpenseTemplate) -> ExpenseTemplate,
    ): UndoTicket {
        val current = storeFlow.value
        val snapshot = ExpenseCommands.captureUndoSnapshot(current, templateId = templateId)
        val next = SeriesCommands.updateSeries(current, templateId, amountScope, nextAmount, todayProvider(), transform)
        commit(next)
        val name = next.templates.firstOrNull { it.id == templateId }?.name ?: "Serie"
        return UndoTicket("Serie actualizada: $name") { restoreUndoSnapshot(snapshot) }
    }

    fun setTemplateReminder(
        templateId: String,
        reminder: ExpenseReminderSettings?,
    ) {
        commit(ExpenseCommands.setTemplateReminder(storeFlow.value, templateId, reminder, todayProvider()))
    }

    fun pauseSeries(
        templateId: String,
        from: String,
        to: String?,
    ): UndoTicket {
        val current = storeFlow.value
        val snapshot = ExpenseCommands.captureUndoSnapshot(current, templateId = templateId)
        val next = SeriesCommands.pauseSeries(current, templateId, ExpensePause(from, to), todayProvider())
        commit(next)
        return UndoTicket("Serie pausada") { restoreUndoSnapshot(snapshot) }
    }

    fun resumeSeries(templateId: String): UndoTicket {
        val current = storeFlow.value
        val snapshot = ExpenseCommands.captureUndoSnapshot(current, templateId = templateId)
        val next = SeriesCommands.resumeSeries(current, templateId, todayProvider())
        commit(next)
        return UndoTicket("Serie reanudada") { restoreUndoSnapshot(snapshot) }
    }

    fun endSeries(
        templateId: String,
        endDate: String?,
    ): UndoTicket {
        val current = storeFlow.value
        val snapshot = ExpenseCommands.captureUndoSnapshot(current, templateId = templateId)
        val next =
            if (endDate != null) {
                SeriesCommands.endSeries(current, templateId, endDate, todayProvider())
            } else {
                SeriesCommands.reactivateSeries(current, templateId, todayProvider())
            }
        commit(next)
        return UndoTicket(if (endDate != null) "Serie finalizada" else "Fin de serie quitado") {
            restoreUndoSnapshot(snapshot)
        }
    }

    fun deleteTemplate(templateId: String): UndoTicket {
        val current = storeFlow.value
        val snapshot = ExpenseCommands.captureUndoSnapshot(current, templateId = templateId)
        val name = current.templates.firstOrNull { it.id == templateId }?.name ?: "Serie"
        commit(ExpenseCommands.deleteExpense(current, templateId))
        return UndoTicket("Serie eliminada: $name") { restoreUndoSnapshot(snapshot) }
    }

    // --- Comandos de ahorro, plan y cuentas ---

    fun addSavingsEntry(
        monthId: String,
        date: String,
        amount: Double,
        note: String?,
    ): UndoTicket {
        val current = storeFlow.value
        val next = FinanceCommands.addSavingsEntry(current, monthId, date, amount, note, now = nowProvider())
        val createdId =
            next.finance.savingsEntries.keys
                .firstOrNull { it !in current.finance.savingsEntries.keys }
        commit(next)
        val label = if (amount < 0) "Retirada registrada" else "Ahorro apuntado"
        return UndoTicket(label) {
            createdId?.let { commit(FinanceCommands.deleteSavingsEntry(storeFlow.value, it, nowProvider())) }
        }
    }

    fun updateSavingsEntry(
        entryId: String,
        date: String,
        amount: Double,
        note: String?,
    ): UndoTicket {
        val current = storeFlow.value
        val previous = current.finance.savingsEntries[entryId]
        val next = FinanceCommands.updateSavingsEntry(current, entryId, date, amount, note, nowProvider())
        val createdId = next.finance.savingsEntries.keys.firstOrNull { it !in current.finance.savingsEntries.keys }
        commit(next)
        return UndoTicket(if (createdId != null) "Apunte movido de mes" else "Apunte actualizado") {
            previous?.let { prev ->
                val undoNow = nowProvider()
                var after = FinanceCommands.restoreSavingsEntry(storeFlow.value, prev, undoNow)
                if (createdId != null) {
                    after = FinanceCommands.deleteSavingsEntry(after, createdId, undoNow)
                }
                commit(after)
            }
        }
    }

    fun deleteSavingsEntry(entryId: String): UndoTicket {
        val previous = storeFlow.value.finance.savingsEntries[entryId]
        val next = FinanceCommands.deleteSavingsEntry(storeFlow.value, entryId, nowProvider())
        commit(next)
        return UndoTicket("Apunte eliminado") {
            previous?.let { commit(FinanceCommands.restoreSavingsEntry(storeFlow.value, it, nowProvider())) }
        }
    }

    fun updateMonthlySalary(
        monthId: String,
        amount: Double,
        dayOfMonth: Int,
        scope: SalaryScope = SalaryScope.FROM_MONTH,
    ) {
        commit(FinanceCommands.updateMonthlySalary(storeFlow.value, monthId, amount, dayOfMonth, scope, nowProvider()))
    }

    fun updateSavingsTarget(
        monthId: String,
        target: Double,
    ): UndoTicket {
        val current = storeFlow.value
        val normalized = Finance.toMonthId(monthId)
        val previous = Finance.getMonthlySavingsTarget(current.finance, normalized)
        val stampNow = nowProvider()
        commit(FinanceCommands.updateSavingsTarget(current, normalized, target, stampNow))
        return UndoTicket("Objetivo guardado") {
            val undoNow = nowProvider().let { if (!it.isAfter(stampNow)) stampNow.plusMillis(1) else it }
            commit(FinanceCommands.updateSavingsTarget(storeFlow.value, normalized, previous, undoNow))
        }
    }

    fun updateSalaryExtraPay(
        monthId: String,
        months: List<Int>,
        amount: Double?,
    ) {
        commit(FinanceCommands.updateSalaryExtraPay(storeFlow.value, monthId, months, amount, nowProvider()))
    }

    fun recordSalaryReceipt(
        monthId: String,
        amount: Double,
        receivedOn: String,
    ): UndoTicket {
        commit(FinanceCommands.recordSalaryReceipt(storeFlow.value, monthId, amount, receivedOn, nowProvider()))
        return UndoTicket("Nómina registrada") {
            commit(FinanceCommands.undoSalaryReceipt(storeFlow.value, monthId, nowProvider()))
        }
    }

    fun updateBudgetCycle(anchor: BudgetCycleAnchor) {
        commit(FinanceCommands.updateBudgetCycle(storeFlow.value, anchor, nowProvider()))
    }

    fun closeMonth(monthId: String): UndoTicket {
        val next = FinanceCommands.closeMonth(storeFlow.value, monthId, nowProvider())
        commit(next)
        syncViewMonthToActive(next, todayProvider())
        return UndoTicket("Mes cerrado") {
            val reopened = FinanceCommands.reopenMonth(storeFlow.value, monthId, nowProvider())
            commit(reopened)
            viewMonthFlow.value = monthId
        }
    }

    fun closeMonthWithSavings(
        monthId: String,
        savingsDate: String? = null,
        savingsAmount: Double? = null,
        savingsNote: String? = "Cierre de mes",
    ): UndoTicket {
        if (savingsDate == null || savingsAmount == null || savingsAmount <= 0.0) {
            return closeMonth(monthId)
        }
        val current = storeFlow.value
        val now = nowProvider()
        val withSavings = FinanceCommands.addSavingsEntry(current, monthId, savingsDate, savingsAmount, savingsNote, now = now)
        val createdId = withSavings.finance.savingsEntries.keys.firstOrNull { it !in current.finance.savingsEntries.keys }
        val next = FinanceCommands.closeMonth(withSavings, monthId, now)
        commit(next)
        syncViewMonthToActive(next, todayProvider())
        return UndoTicket("Mes cerrado y ahorro apuntado") {
            val undoNow = nowProvider()
            var reverted = FinanceCommands.reopenMonth(storeFlow.value, monthId, undoNow)
            if (createdId != null) {
                reverted = FinanceCommands.deleteSavingsEntry(reverted, createdId, undoNow)
            }
            commit(reverted)
            viewMonthFlow.value = monthId
        }
    }

    fun reopenMonth(monthId: String) {
        commit(FinanceCommands.reopenMonth(storeFlow.value, monthId, nowProvider()))
        viewMonthFlow.value = monthId
    }

    fun recordPrimaryBalance(
        date: String,
        amount: Double,
    ): UndoTicket = recordAccountBalance(BalanceAccounts.PRIMARY_ACCOUNT_ID, date, amount)

    fun deletePrimaryBalance(date: String): UndoTicket = deleteAccountBalance(BalanceAccounts.PRIMARY_ACCOUNT_ID, date)

    fun addBalanceAccount(
        name: String,
        role: BalanceAccountRole,
    ): UndoTicket {
        val current = storeFlow.value
        val next = AccountCommands.addAccount(current, name, role, nowProvider())
        val createdId = next.finance.balanceAccounts.keys.firstOrNull { it !in current.finance.balanceAccounts.keys }
        commit(next)
        return UndoTicket("Cuenta creada") {
            createdId?.let { commit(AccountCommands.deleteAccount(storeFlow.value, it, nowProvider())) }
        }
    }

    fun updateBalanceAccount(
        accountId: String,
        name: String? = null,
        role: BalanceAccountRole? = null,
    ): UndoTicket {
        val current = storeFlow.value
        val previous = BalanceAccounts.storedBalanceAccount(current.finance, accountId)
        val next = AccountCommands.updateAccount(current, accountId, name, role, nowProvider())
        commit(next)
        return UndoTicket("Cuenta actualizada") {
            previous?.let {
                commit(AccountCommands.updateAccount(storeFlow.value, accountId, it.name, it.role, nowProvider()))
            }
        }
    }

    fun recordAccountBalance(
        accountId: String,
        date: String,
        amount: Double,
    ): UndoTicket {
        val current = storeFlow.value
        val previous = BalanceAccounts.checkinsOf(current.finance, accountId)[date]?.takeIf { it.deletedAt == null }
        val next = AccountCommands.recordBalance(current, accountId, date, amount, nowProvider())
        commit(next)
        return UndoTicket("Saldo actualizado") {
            if (previous != null) {
                commit(AccountCommands.recordBalance(storeFlow.value, accountId, date, previous.amount, nowProvider()))
            } else {
                commit(AccountCommands.deleteBalance(storeFlow.value, accountId, date, nowProvider()))
            }
        }
    }

    fun deleteAccountBalance(
        accountId: String,
        date: String,
    ): UndoTicket {
        val current = storeFlow.value
        val previous = BalanceAccounts.checkinsOf(current.finance, accountId)[date]?.takeIf { it.deletedAt == null }
        val next = AccountCommands.deleteBalance(current, accountId, date, nowProvider())
        commit(next)
        return UndoTicket("Saldo eliminado") {
            previous?.let {
                commit(AccountCommands.recordBalance(storeFlow.value, accountId, date, it.amount, nowProvider()))
            }
        }
    }

    fun deleteBalanceAccount(accountId: String) {
        commit(AccountCommands.deleteAccount(storeFlow.value, accountId, nowProvider()))
    }

    fun addIncomeEvent(
        name: String,
        amount: Double,
        receivedAt: String,
        note: String? = null,
    ): UndoTicket {
        val current = storeFlow.value
        val existingIds = current.finance.incomeEvents.map { it.id }.toSet()
        val next = FinanceCommands.addIncomeEvent(current, name, amount, receivedAt, note)
        val createdId = next.finance.incomeEvents.firstOrNull { it.id !in existingIds }?.id
        commit(next)
        return UndoTicket("Ingreso añadido: $name") {
            createdId?.let { commit(FinanceCommands.deleteIncomeEvent(storeFlow.value, it)) }
        }
    }

    fun updateIncomeEvent(
        eventId: String,
        name: String,
        amount: Double,
        receivedAt: String,
        note: String? = null,
    ): UndoTicket {
        val previous = storeFlow.value.finance.incomeEvents.firstOrNull { it.id == eventId }
        val next = FinanceCommands.updateIncomeEvent(storeFlow.value, eventId, name, amount, receivedAt, note, nowProvider())
        commit(next)
        return UndoTicket("Ingreso actualizado: $name") {
            previous?.let { commit(FinanceCommands.restoreIncomeEvent(storeFlow.value, it, nowProvider())) }
        }
    }

    fun deleteIncomeEvent(eventId: String): UndoTicket {
        val previous = storeFlow.value.finance.incomeEvents.firstOrNull { it.id == eventId }
        commit(FinanceCommands.deleteIncomeEvent(storeFlow.value, eventId))
        return UndoTicket("Ingreso eliminado") {
            previous?.let { commit(FinanceCommands.restoreIncomeEvent(storeFlow.value, it, nowProvider())) }
        }
    }

    fun addCategory(
        name: String,
        tone: CategoryTone,
        icon: String? = null,
    ): UndoTicket {
        val nowIso = IsoTimestamps.format(nowProvider())
        val (next, createdId) =
            CategoryCommands.create(
                storeFlow.value,
                CategoryInput(name = name, tone = tone, icon = icon),
                nowIso,
            )
        commit(next)
        return UndoTicket("Categoría creada: $name") {
            createdId?.let { id ->
                commit(CategoryCommands.delete(storeFlow.value, id, "General", IsoTimestamps.format(nowProvider())))
            }
        }
    }

    fun updateCategory(
        categoryId: String,
        name: String?,
        tone: CategoryTone?,
        icon: String? = null,
    ): UndoTicket {
        val previous = storeFlow.value.categories.firstOrNull { it.id == categoryId }
        val nowIso = IsoTimestamps.format(nowProvider())
        commit(CategoryCommands.update(storeFlow.value, categoryId, name, tone, icon, nowIso))
        return UndoTicket("Categoría actualizada") {
            previous?.let {
                commit(CategoryCommands.update(storeFlow.value, it.id, it.name, it.tone, it.icon, IsoTimestamps.format(nowProvider())))
            }
        }
    }

    fun setPresetCategoryTone(
        presetName: String,
        tone: CategoryTone,
        icon: String? = null,
    ): UndoTicket {
        val current = storeFlow.value
        val nowIso = IsoTimestamps.format(nowProvider())
        val (withCat, id) = ExpenseCommands.findOrCreateCategory(current, presetName, nowIso)
        val previous = withCat.categories.firstOrNull { it.id == id }
        val updated = CategoryCommands.update(withCat, id, name = null, tone = tone, icon = icon, now = nowIso)
        commit(updated)
        return UndoTicket("Categoría actualizada") {
            if (previous != null) {
                commit(
                    CategoryCommands.update(
                        storeFlow.value,
                        id,
                        name = null,
                        tone = previous.tone,
                        icon = previous.icon,
                        now = IsoTimestamps.format(nowProvider()),
                    ),
                )
            }
        }
    }

    fun deleteCategory(
        categoryId: String,
        replacementName: String = "General",
    ): UndoTicket {
        val before = storeFlow.value
        val name = before.categories.firstOrNull { it.id == categoryId }?.name ?: "Categoría"
        commit(
            CategoryCommands.delete(
                before,
                categoryId,
                replacementName,
                IsoTimestamps.format(nowProvider()),
            ),
        )
        return UndoTicket("Categoría eliminada: $name") {
            commit(before)
        }
    }

    fun updateReminderPreferences(transform: (ReminderPreferences) -> ReminderPreferences) {
        val current = storeFlow.value
        val existing =
            current.preferences.reminders
                ?: dev.jesusmolano.expenselog.core.domain.ReminderSchedule.DEFAULT_PREFERENCES
        val updated = transform(existing).copy(updatedAt = IsoTimestamps.after(existing.updatedAt, nowProvider()))
        commit(current.copy(preferences = current.preferences.copy(reminders = updated)))
    }

    // --- Copias, instantáneas y datos de prueba ---

    fun listSnapshots(): List<SnapshotMeta> = snapshotStore.list()

    fun createManualSnapshot(): SnapshotMeta? = snapshotStore.saveIfNeeded(storeFlow.value, SnapshotReason.MANUAL, nowProvider(), todayProvider())

    fun restoreSnapshot(snapshotId: String): Boolean {
        val target = snapshotStore.read(snapshotId, todayProvider()) ?: return false
        snapshotStore.saveIfNeeded(storeFlow.value, SnapshotReason.BEFORE_RESTORE, nowProvider(), todayProvider())
        val replaced =
            BackupCommands.replaceStoreContents(
                current = storeFlow.value,
                file = target,
                scope = BackupScope.ALL,
                now = nowProvider(),
                today = todayProvider(),
            )
        commit(replaced)
        return true
    }

    fun applyImport(
        preview: BackupImportPreview,
        replace: Boolean,
    ) {
        snapshotStore.saveIfNeeded(storeFlow.value, SnapshotReason.BEFORE_IMPORT, nowProvider(), todayProvider())
        val next =
            if (replace) {
                BackupCommands.replaceStoreContents(
                    current = storeFlow.value,
                    file = preview.incomingStore,
                    scope = BackupScope.ALL,
                    now = nowProvider(),
                    today = todayProvider(),
                )
            } else {
                BackupTransferManager.mergeImported(storeFlow.value, preview.incomingStore, todayProvider())
            }
        commit(next)
    }

    fun wipeLocalData() {
        snapshotStore.saveIfNeeded(storeFlow.value, SnapshotReason.BEFORE_CLEAR, nowProvider(), todayProvider())
        localStorage.clear()
        currentOwnerId = null
        currentRevision = null
        currentDirty = false
        val empty = ExpenseStore(schemaVersion = 3)
        storeFlow.value = empty
        syncViewMonthToActive(empty, todayProvider())
        onDataChanged(empty)
    }

    fun loadDebugDemoData() {
        if (!BuildConfig.DEBUG) return
        val demo = DebugDemoSeed.build(todayProvider())
        commit(demo)
        syncViewMonthToActive(demo, todayProvider())
    }

    private fun restoreUndoSnapshot(snapshot: dev.jesusmolano.expenselog.core.commands.StoreUndoSnapshot) {
        val restored = ExpenseCommands.applyUndoSnapshot(storeFlow.value, snapshot, nowProvider())
        commit(restored)
    }

    private fun syncViewMonthToActive(
        store: ExpenseStore,
        today: LocalDate,
    ) {
        val active = BudgetMonth.activeBudgetMonth(store.finance, today.toString())
        viewMonthFlow.value = active.monthId
    }

    private fun commit(nextStore: ExpenseStore) {
        val today = todayProvider()
        val normalized = StoreNormalization.normalize(nextStore, today, migrateSavingsToEntries = true)
        val userId = currentUserIdProvider()
        val isForeign =
            !userId.isNullOrBlank() &&
                StoreLocalStorage.localIsForeign(currentOwnerId, storeFlow.value, userId)
        val owned =
            if (!userId.isNullOrBlank() && !isForeign) {
                StoreNormalization.assignOwner(normalized, userId)
            } else {
                normalized
            }
        if (!userId.isNullOrBlank() && !isForeign) {
            currentOwnerId = userId
        }
        // Siempre marca dirty (H2): cambios antes del login o desde notificaciones se subirán al sincronizar.
        currentDirty = true
        storeFlow.value = owned
        localStorage.write(
            LocalStoreEnvelope(
                store = owned,
                ownerId = currentOwnerId,
                dirty = currentDirty,
                revision = currentRevision,
            ),
        )
        snapshotStore.saveIfNeeded(owned, SnapshotReason.DAILY, nowProvider(), today)
        onDataChanged(owned)
        if (!userId.isNullOrBlank() && !isForeign) {
            syncEngine.schedulePush(userId)
        }
    }
}
