package dev.jesusmolano.expenselog.core.commands

import dev.jesusmolano.expenselog.core.domain.BudgetCycles
import dev.jesusmolano.expenselog.core.domain.BudgetMonth
import dev.jesusmolano.expenselog.core.domain.Calendar
import dev.jesusmolano.expenselog.core.domain.Categories
import dev.jesusmolano.expenselog.core.domain.ExpenseDetailsHelper
import dev.jesusmolano.expenselog.core.domain.Finance
import dev.jesusmolano.expenselog.core.domain.OccurrenceKey
import dev.jesusmolano.expenselog.core.domain.Overrides
import dev.jesusmolano.expenselog.core.domain.Recurrence
import dev.jesusmolano.expenselog.core.domain.SeriesLifecycle
import dev.jesusmolano.expenselog.core.domain.toScheduleSpec
import dev.jesusmolano.expenselog.core.model.DraftExpense
import dev.jesusmolano.expenselog.core.model.ExpenseCategory
import dev.jesusmolano.expenselog.core.model.ExpenseOccurrence
import dev.jesusmolano.expenselog.core.model.ExpenseOccurrenceOverride
import dev.jesusmolano.expenselog.core.model.ExpenseReminderSettings
import dev.jesusmolano.expenselog.core.model.ExpenseStore
import dev.jesusmolano.expenselog.core.model.ExpenseTemplate
import dev.jesusmolano.expenselog.core.model.OccurrenceStatus
import dev.jesusmolano.expenselog.core.model.RecurrenceFrequency
import dev.jesusmolano.expenselog.core.util.IsoTimestamps
import dev.jesusmolano.expenselog.core.util.MoneyMath
import dev.jesusmolano.expenselog.core.util.TextFold
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

enum class SeriesAmountScope { CURRENT, NEXT }

/** Parche parcial de ocurrencia (Fase 2): mantiene el vínculo con la serie cuando el valor coincide con ella. */
data class OccurrenceEditPatch(
    val dueDate: String? = null,
    val name: String? = null,
    val amount: Double? = null,
    val categoryId: String? = null,
    val status: OccurrenceStatus? = null,
    val amountPaid: Double? = null,
    val paidAt: String? = null,
    val note: String? = null,
)

/** Instantánea sync-safe para Deshacer: al restaurar emite timestamps nuevos para ganar en `pickWinningOverride`. */
data class StoreUndoSnapshot(
    val template: ExpenseTemplate? = null,
    val overrides: List<ExpenseOccurrenceOverride> = emptyList(),
    val overrideKeysToNeutralize: List<OccurrenceKey> = emptyList(),
)

object ExpenseCommands {
    fun findCategoryByName(
        categories: List<ExpenseCategory>,
        name: String,
    ): ExpenseCategory? {
        val folded = TextFold.fold(name)
        if (folded.isEmpty()) return null
        return categories.firstOrNull { TextFold.fold(it.name) == folded }
    }

    fun findOrCreateCategory(
        store: ExpenseStore,
        categoryName: String,
        now: String = IsoTimestamps.now(),
    ): Pair<ExpenseStore, String> {
        findCategoryByName(store.categories, categoryName)?.let { return store to it.id }
        val preset = Categories.resolvePreset(categoryName)
        findCategoryByName(store.categories, preset.name)?.let { return store to it.id }
        val category =
            ExpenseCategory(
                id = "cat-${UUID.randomUUID()}",
                userId = "demo",
                name = preset.name,
                icon = preset.icon,
                tone = preset.tone,
                updatedAt = now,
            )
        return store.copy(categories = store.categories + category) to category.id
    }

    fun addExpense(
        store: ExpenseStore,
        draft: DraftExpense,
        initialStatus: OccurrenceStatus = OccurrenceStatus.DUE,
        previousCharges: OccurrenceStatus? = null,
        today: LocalDate = LocalDate.now(),
        now: String = IsoTimestamps.now(),
    ): ExpenseStore {
        val (withCat, categoryId) = findOrCreateCategory(store, draft.categoryName, now)
        val todayStr = today.toString()
        val startDate = Calendar.normalizeDateOnly(draft.startDate) ?: "${todayStr.take(7)}-01"
        val recurrence =
            if (draft.recurrence.frequency == RecurrenceFrequency.YEARLY && draft.recurrence.annualMonth == null) {
                draft.recurrence.copy(annualMonth = Calendar.parseDate(startDate).monthValue)
            } else {
                draft.recurrence
            }
        val details =
            ExpenseDetailsHelper.sanitize(
                draft.notes,
                draft.cancellationUrl,
                draft.commitmentEndDate,
                draft.paymentMethod,
                draft.paymentMethodDetail,
            )
        val template =
            ExpenseTemplate(
                id = "exp-${UUID.randomUUID()}",
                userId = "demo",
                name = draft.name.trim().ifEmpty { "Nuevo gasto" },
                description = draft.description.trim(),
                amount = MoneyMath.roundCents(draft.amount),
                currency = "EUR",
                categoryId = categoryId,
                startDate = startDate,
                endDate = draft.endDate?.takeIf { it.isNotBlank() },
                dueDay = draft.dueDay.coerceIn(1, 31),
                recurrence = recurrence,
                reminder = draft.reminder,
                active = true,
                createdAt = now,
                updatedAt = now,
                notes = details.notes,
                cancellationUrl = details.cancellationUrl,
                commitmentEndDate = details.commitmentEndDate,
                paymentMethod = details.paymentMethod,
                paymentMethodDetail = details.paymentMethodDetail,
            )
        val occurrenceDate =
            Recurrence.passedChargeThisMonth(template.toScheduleSpec(), todayStr)
                ?: Recurrence.firstOccurrenceDate(template)
                ?: startDate
        val initialOverrides =
            if (initialStatus == OccurrenceStatus.PAID) {
                listOf(
                    ExpenseOccurrenceOverride(
                        id = Overrides.overrideIdFor(template.id, occurrenceDate),
                        userId = "demo",
                        templateId = template.id,
                        occurrenceDate = occurrenceDate,
                        status = OccurrenceStatus.PAID,
                        paidAt = now,
                        amountPaid = Recurrence.templateAmountOn(template, occurrenceDate),
                        updatedAt = now,
                        statusUpdatedAt = now,
                    ),
                )
            } else {
                emptyList()
            }
        val created =
            withCat.copy(
                templates = withCat.templates + template,
                overrides = withCat.overrides + initialOverrides,
            )
        if (previousCharges == null) return created
        val prevDates = Recurrence.previousMonthsChargeDates(template.toScheduleSpec(), todayStr)
        if (prevDates.isEmpty()) return created
        val prevOccurrences =
            Recurrence.generateOccurrences(
                listOf(template),
                created.overrides,
                prevDates.first(),
                prevDates.last(),
                created.preferences.language,
            )
        return when (previousCharges) {
            OccurrenceStatus.PAID -> markOccurrencesPaid(created, prevOccurrences, now) { "${it.estimatedChargeDate}T12:00:00.000Z" }
            OccurrenceStatus.SKIPPED -> skipOccurrences(created, prevOccurrences, now)
            else -> created
        }
    }

    fun addExpenses(
        store: ExpenseStore,
        drafts: List<DraftExpense>,
        initialStatus: OccurrenceStatus = OccurrenceStatus.DUE,
        previousCharges: OccurrenceStatus? = null,
        today: LocalDate = LocalDate.now(),
        now: String = IsoTimestamps.now(),
    ): ExpenseStore {
        val todayStr = today.toString()
        return drafts
            .filter { it.amount.isFinite() && it.amount > 0.0 }
            .fold(store) { acc, draft ->
                val status =
                    if (initialStatus == OccurrenceStatus.PAID && Recurrence.firstChargeAlreadyPassed(draft, todayStr)) {
                        OccurrenceStatus.PAID
                    } else {
                        OccurrenceStatus.DUE
                    }
                addExpense(acc, draft, status, previousCharges, today, now)
            }
    }

    fun deleteExpense(
        store: ExpenseStore,
        templateId: String,
    ): ExpenseStore {
        val ovrIds = store.overrides.filter { it.templateId == templateId }.map { it.id }
        return store.copy(
            templates = store.templates.filter { it.id != templateId },
            overrides = store.overrides.filter { it.templateId != templateId },
            deleted =
            store.deleted.copy(
                templates = (store.deleted.templates + templateId).distinct(),
                overrides = (store.deleted.overrides + ovrIds).distinct(),
            ),
        )
    }

    fun clearExpenses(store: ExpenseStore): ExpenseStore = store.copy(
        categories = emptyList(),
        templates = emptyList(),
        overrides = emptyList(),
        deleted =
        store.deleted.copy(
            categories = (store.deleted.categories + store.categories.map { it.id }).distinct(),
            templates = (store.deleted.templates + store.templates.map { it.id }).distinct(),
            overrides = (store.deleted.overrides + store.overrides.map { it.id }).distinct(),
        ),
    )

    fun captureUndoSnapshot(
        store: ExpenseStore,
        occurrence: ExpenseOccurrence? = null,
        templateId: String? = occurrence?.template?.id,
    ): StoreUndoSnapshot {
        val template = templateId?.let { id -> store.templates.firstOrNull { it.id == id } }
        val key = occurrence?.let { OccurrenceKey(it.template.id, it.occurrenceDate) }
        val existingOverrides =
            if (key != null) {
                store.overrides.filter { Overrides.occurrenceKeyOf(it) == Overrides.occurrenceKeyOf(key) }
            } else {
                store.overrides.filter { it.templateId == templateId }
            }
        val toNeutralize = if (key != null && existingOverrides.isEmpty()) listOf(key) else emptyList()
        return StoreUndoSnapshot(template = template, overrides = existingOverrides, overrideKeysToNeutralize = toNeutralize)
    }

    fun applyUndoSnapshot(
        store: ExpenseStore,
        snapshot: StoreUndoSnapshot,
        now: Instant = Instant.now(),
    ): ExpenseStore {
        var result = store
        var templateIdRemap: Pair<String, String>? = null
        snapshot.template?.let { previousTemplate ->
            val currentTemplate = result.templates.firstOrNull { it.id == previousTemplate.id }
            val nextStamp = IsoTimestamps.after(currentTemplate?.updatedAt, now)
            if (currentTemplate == null && previousTemplate.id in result.deleted.templates) {
                // La lápida antigua pudo subirse ya a la nube: restaurar con ID nuevo evita re-borrado en StoreMerge.
                val freshId = "exp-${UUID.randomUUID()}"
                templateIdRemap = previousTemplate.id to freshId
                result = result.copy(
                    templates = result.templates + previousTemplate.copy(id = freshId, updatedAt = nextStamp),
                )
            } else {
                result =
                    result.copy(
                        templates =
                        if (currentTemplate != null) {
                            result.templates.map {
                                if (it.id == previousTemplate.id) previousTemplate.copy(updatedAt = nextStamp) else it
                            }
                        } else {
                            result.templates + previousTemplate.copy(updatedAt = nextStamp)
                        },
                        deleted = result.deleted.copy(templates = result.deleted.templates.filter { it != previousTemplate.id }),
                    )
            }
        }
        for (previousOvr in snapshot.overrides) {
            val targetTplId =
                if (templateIdRemap != null && previousOvr.templateId == templateIdRemap!!.first) {
                    templateIdRemap!!.second
                } else {
                    previousOvr.templateId
                }
            val key = OccurrenceKey(targetTplId, previousOvr.occurrenceDate)
            val current = result.overrides.firstOrNull { Overrides.occurrenceKeyOf(it) == Overrides.occurrenceKeyOf(key) }
            val nextUpdated = IsoTimestamps.after(current?.updatedAt, now)
            val nextStatusUpdated = IsoTimestamps.after(current?.statusUpdatedAt ?: current?.updatedAt, now)
            val overrideId = Overrides.overrideIdFor(key)
            val restored = previousOvr.copy(
                id = overrideId,
                templateId = targetTplId,
                updatedAt = nextUpdated,
                statusUpdatedAt = nextStatusUpdated,
            )
            result =
                result.copy(
                    overrides = result.overrides.filter { Overrides.occurrenceKeyOf(it) != Overrides.occurrenceKeyOf(key) } + restored,
                    deleted =
                    result.deleted.copy(
                        overrides = result.deleted.overrides.filter { it != previousOvr.id && it != overrideId },
                    ),
                )
        }
        for (key in snapshot.overrideKeysToNeutralize) {
            val current = result.overrides.firstOrNull { Overrides.occurrenceKeyOf(it) == Overrides.occurrenceKeyOf(key) }
            val nextUpdated = IsoTimestamps.after(current?.updatedAt, now)
            val nextStatusUpdated = IsoTimestamps.after(current?.statusUpdatedAt ?: current?.updatedAt, now)
            val overrideId = Overrides.overrideIdFor(key)
            val neutral =
                ExpenseOccurrenceOverride(
                    id = overrideId,
                    userId = current?.userId ?: "demo",
                    templateId = key.templateId,
                    occurrenceDate = key.occurrenceDate,
                    status = OccurrenceStatus.DUE,
                    updatedAt = nextUpdated,
                    statusUpdatedAt = nextStatusUpdated,
                )
            result =
                result.copy(
                    overrides = result.overrides.filter { Overrides.occurrenceKeyOf(it) != Overrides.occurrenceKeyOf(key) } + neutral,
                    deleted =
                    result.deleted.copy(
                        overrides = result.deleted.overrides.filter { it != overrideId && it != current?.id },
                    ),
                )
        }
        return result
    }

    /** Paga un cobro con importe y fecha real opcional (`paidAt`). Permite corregir cobros ya pagados sin desmarcar. */
    fun payOccurrence(
        store: ExpenseStore,
        occurrence: ExpenseOccurrence,
        amountPaid: Double,
        paidAt: String? = null,
        now: Instant = Instant.now(),
    ): ExpenseStore {
        if (!amountPaid.isFinite() || amountPaid <= 0.0) return store
        val key = OccurrenceKey(occurrence.template.id, occurrence.occurrenceDate)
        val existing = store.overrides.firstOrNull { Overrides.occurrenceKeyOf(it) == Overrides.occurrenceKeyOf(key) }
        val previousPaidAt =
            when {
                existing?.status == OccurrenceStatus.PAID -> existing.paidAt
                existing == null && occurrence.record?.status == OccurrenceStatus.PAID -> occurrence.record.paidAt
                else -> null
            }
        val effectivePaidAt =
            paidAt?.takeIf { IsoTimestamps.isValid(it) }
                ?: paidAt?.let { Calendar.normalizeDateOnly(it)?.let { d -> "${d}T12:00:00.000Z" } }
                ?: previousPaidAt
                ?: IsoTimestamps.format(now)
        return OccurrenceOverrides.upsert(
            store,
            key,
            OverridePatch(
                setStatus = true,
                status = OccurrenceStatus.PAID,
                setPaidAt = true,
                paidAt = effectivePaidAt,
                setAmountPaid = true,
                amountPaid = MoneyMath.roundCents(amountPaid),
            ),
            now = IsoTimestamps.after(existing?.updatedAt, now),
        )
    }

    fun togglePaid(
        store: ExpenseStore,
        occurrence: ExpenseOccurrence,
        now: Instant = Instant.now(),
    ): ExpenseStore {
        val stamp = IsoTimestamps.format(now)
        val key = OccurrenceKey(occurrence.template.id, occurrence.occurrenceDate)
        return if (occurrence.status == OccurrenceStatus.PAID) {
            OccurrenceOverrides.upsert(
                store,
                key,
                OverridePatch(
                    setStatus = true,
                    status = OccurrenceStatus.DUE,
                    setPaidAt = true,
                    paidAt = null,
                    setAmountPaid = true,
                    amountPaid = null,
                ),
                now = stamp,
            )
        } else {
            OccurrenceOverrides.upsert(
                store,
                key,
                OverridePatch(
                    setStatus = true,
                    status = OccurrenceStatus.PAID,
                    setPaidAt = true,
                    paidAt = stamp,
                    setAmountPaid = true,
                    amountPaid = occurrence.template.amount,
                ),
                now = stamp,
            )
        }
    }

    fun markOccurrencesPaid(
        store: ExpenseStore,
        occurrences: List<ExpenseOccurrence>,
        now: String = IsoTimestamps.now(),
        paidAtFor: (ExpenseOccurrence) -> String = { now },
    ): ExpenseStore = occurrences
        .filter { it.status != OccurrenceStatus.PAID }
        .fold(store) { acc, occ ->
            OccurrenceOverrides.upsert(
                acc,
                OccurrenceKey(occ.template.id, occ.occurrenceDate),
                OverridePatch(
                    setStatus = true,
                    status = OccurrenceStatus.PAID,
                    setPaidAt = true,
                    paidAt = paidAtFor(occ),
                    setAmountPaid = true,
                    amountPaid = occ.template.amount,
                ),
                now = now,
            )
        }

    fun skipOccurrences(
        store: ExpenseStore,
        occurrences: List<ExpenseOccurrence>,
        now: String = IsoTimestamps.now(),
    ): ExpenseStore = occurrences
        .filter { it.status != OccurrenceStatus.SKIPPED }
        .fold(store) { acc, occ ->
            OccurrenceOverrides.upsert(
                acc,
                OccurrenceKey(occ.template.id, occ.occurrenceDate),
                OverridePatch(setStatus = true, status = OccurrenceStatus.SKIPPED),
                now = now,
            )
        }

    fun skipOccurrence(
        store: ExpenseStore,
        occurrence: ExpenseOccurrence,
        now: String = IsoTimestamps.now(),
    ): ExpenseStore = OccurrenceOverrides.upsert(
        store,
        OccurrenceKey(occurrence.template.id, occurrence.occurrenceDate),
        OverridePatch(setStatus = true, status = OccurrenceStatus.SKIPPED),
        now = now,
    )

    fun restoreOccurrence(
        store: ExpenseStore,
        occurrence: ExpenseOccurrence,
        now: String = IsoTimestamps.now(),
    ): ExpenseStore = OccurrenceOverrides.upsert(
        store,
        OccurrenceKey(occurrence.template.id, occurrence.occurrenceDate),
        OverridePatch(setStatus = true, status = OccurrenceStatus.DUE),
        now = now,
    )

    fun moveOccurrence(
        store: ExpenseStore,
        occurrence: ExpenseOccurrence,
        dueDate: String,
        today: String = Calendar.todayString(),
        now: String = IsoTimestamps.now(),
    ): ExpenseStore {
        val active = BudgetMonth.activeBudgetMonth(store.finance, today)
        val openMonthId = maxOf(active.monthId, today.take(7))
        val range = BudgetMonth.occurrenceMoveRange(openMonthId, active.cycle, today)
        if (!BudgetMonth.canMoveOccurrence(occurrence, openMonthId, active.cycle, today)) return store
        if (dueDate < range.min || dueDate > range.max) return store
        return OccurrenceOverrides.upsert(
            store,
            OccurrenceKey(occurrence.template.id, occurrence.occurrenceDate),
            OverridePatch(setDueDate = true, dueDate = dueDate.takeIf { it != occurrence.occurrenceDate }),
            defaultStatus = occurrence.status,
            now = now,
        )
    }

    /**
     * Edición parcial de un cobro (Corrección #2 y #3):
     * - Valida la fecha contra `occurrenceMoveRange` / `canMoveOccurrence`.
     * - Si un valor coincide con la serie original (`name`, `amount`, `categoryId`, `dueDate`), guarda `null`
     *   en el override para NO desvincular el cobro de futuros cambios de precio/nombre de la serie.
     */
    fun editOccurrence(
        store: ExpenseStore,
        occurrence: ExpenseOccurrence,
        patch: OccurrenceEditPatch,
        today: String = Calendar.todayString(),
        now: Instant = Instant.now(),
    ): ExpenseStore {
        val baseTemplate = store.templates.firstOrNull { it.id == occurrence.template.id }
        val seriesAmount =
            baseTemplate?.let { Recurrence.templateAmountOn(it, occurrence.occurrenceDate) }
                ?: occurrence.template.amount
        val seriesName = baseTemplate?.name ?: occurrence.template.name
        val seriesCatId = baseTemplate?.categoryId ?: occurrence.template.categoryId

        val active = BudgetMonth.activeBudgetMonth(store.finance, today)
        val openMonthId = maxOf(active.monthId, today.take(7))
        val moveRange = BudgetMonth.occurrenceMoveRange(openMonthId, active.cycle, today)
        val nextDueDate =
            patch.dueDate?.let { target ->
                if (!Calendar.isValidDateOnly(target)) return store
                if (target != occurrence.dueDate) {
                    if (!BudgetMonth.canMoveOccurrence(occurrence, openMonthId, active.cycle, today)) return store
                    if (target < moveRange.min || target > moveRange.max) return store
                }
                target.takeIf { it != occurrence.occurrenceDate }
            }
        val effectiveStatus = patch.status ?: occurrence.status
        val nextAmount =
            patch.amount?.let { amt ->
                if (!amt.isFinite() || amt <= 0.0) return store
                MoneyMath.roundCents(amt).takeIf { it != seriesAmount }
            }
        val nextName = patch.name?.trim()?.let { clean -> clean.takeIf { it.isNotEmpty() && it != seriesName } }
        val nextCatId = patch.categoryId?.takeIf { it != seriesCatId }
        val paidAtResolved =
            patch.paidAt?.let { raw ->
                if (IsoTimestamps.isValid(raw)) raw else Calendar.normalizeDateOnly(raw)?.let { "${it}T12:00:00.000Z" }
            }

        val overridePatch =
            OverridePatch(
                setDueDate = patch.dueDate != null,
                dueDate = nextDueDate,
                setName = patch.name != null,
                name = nextName,
                setAmount = patch.amount != null,
                amount = nextAmount,
                setCategoryId = patch.categoryId != null,
                categoryId = nextCatId,
                setStatus = patch.status != null,
                status = effectiveStatus,
                setAmountPaid = patch.amountPaid != null || patch.status == OccurrenceStatus.DUE,
                amountPaid =
                when {
                    effectiveStatus != OccurrenceStatus.PAID -> null
                    patch.amountPaid != null -> MoneyMath.roundCents(patch.amountPaid)
                    else -> occurrence.override?.amountPaid
                },
                setPaidAt = patch.paidAt != null || patch.status == OccurrenceStatus.DUE,
                paidAt =
                when {
                    effectiveStatus != OccurrenceStatus.PAID -> null
                    paidAtResolved != null -> paidAtResolved
                    else -> occurrence.override?.paidAt ?: IsoTimestamps.format(now)
                },
                setNote = patch.note != null,
                note = patch.note?.trim()?.takeIf { it.isNotEmpty() },
            )
        return OccurrenceOverrides.upsert(
            store,
            OccurrenceKey(occurrence.template.id, occurrence.occurrenceDate),
            overridePatch,
            defaultStatus = occurrence.status,
            now = IsoTimestamps.format(now),
        )
    }

    fun hasActiveTemplate(
        store: ExpenseStore,
        occurrence: ExpenseOccurrence,
    ): Boolean = store.templates.any { it.id == occurrence.template.id }

    fun dismissLastChanceReminder(
        store: ExpenseStore,
        occurrence: ExpenseOccurrence,
        now: String = IsoTimestamps.now(),
    ): ExpenseStore = OccurrenceOverrides.upsert(
        store,
        OccurrenceKey(occurrence.template.id, occurrence.occurrenceDate),
        OverridePatch(
            setReminderDismissedAt = true,
            reminderDismissedAt = now,
            setReminderDismissedChargeDate = true,
            reminderDismissedChargeDate = occurrence.estimatedChargeDate,
        ),
        defaultStatus = occurrence.status,
        now = now,
    )

    fun moveOccurrenceSeries(
        store: ExpenseStore,
        occurrence: ExpenseOccurrence,
        dueDate: String,
        today: LocalDate = LocalDate.now(),
    ): ExpenseStore {
        if (occurrence.record != null) return moveOccurrence(store, occurrence, dueDate, today.toString())
        val day = Calendar.parseDate(dueDate).dayOfMonth
        val moved = updateTemplate(store, occurrence.template.id, today) { it.copy(dueDay = day) }
        val key = OccurrenceKey(occurrence.template.id, dueDate)
        val landed = moved.overrides.firstOrNull { Overrides.occurrenceKeyOf(it) == Overrides.occurrenceKeyOf(key) }
        return if (landed?.dueDate != null) {
            OccurrenceOverrides.upsert(moved, key, OverridePatch(setDueDate = true, dueDate = null))
        } else {
            moved
        }
    }

    fun keepAmountBeforeSeriesChange(
        store: ExpenseStore,
        templateId: String,
        nextAmount: Double,
        scope: SeriesAmountScope = SeriesAmountScope.CURRENT,
        today: LocalDate = LocalDate.now(),
    ): ExpenseStore {
        if (store.templates.none { it.id == templateId }) return store
        val todayId = today.toString()
        val active = BudgetMonth.activeBudgetMonth(store.finance, todayId)
        val from = "${todayId.take(7)}-01"
        val to = BudgetCycles.periodRange(BudgetCycles.addMonthId(active.monthId, 1), active.cycle).end
        val now = IsoTimestamps.now()

        return Finance
            .generateStoreOccurrences(store, from, to)
            .filter { occ ->
                occ.template.id == templateId &&
                    occ.record == null &&
                    occ.override?.amount == null &&
                    occ.template.amount != nextAmount
            }.filter { occ ->
                val monthId = BudgetCycles.periodIdOf(occ.dueDate, active.cycle)
                occ.status == OccurrenceStatus.PAID ||
                    monthId < active.monthId ||
                    (scope == SeriesAmountScope.NEXT && monthId == active.monthId)
            }.fold(store) { acc, occ ->
                OccurrenceOverrides.upsert(
                    acc,
                    OccurrenceKey(occ.template.id, occ.occurrenceDate),
                    OverridePatch(setAmount = true, amount = occ.template.amount),
                    defaultStatus = occ.status,
                    now = now,
                )
            }
    }

    fun updateTemplate(
        store: ExpenseStore,
        templateId: String,
        today: LocalDate = LocalDate.now(),
        transform: (ExpenseTemplate) -> ExpenseTemplate,
    ): ExpenseStore {
        val previous = store.templates.firstOrNull { it.id == templateId } ?: return store
        val rawNext = transform(previous).copy(updatedAt = IsoTimestamps.after(previous.updatedAt))
        val next =
            if (OccurrenceOverrides.scheduleChanged(previous, rawNext)) {
                val (reanchoredEnd, reanchoredPauses) = SeriesLifecycle.reanchorLifecycleForSchedule(previous, rawNext)
                rawNext.copy(
                    endDate = if (rawNext.endDate == previous.endDate) reanchoredEnd else rawNext.endDate,
                    pauses = if (rawNext.pauses == previous.pauses) reanchoredPauses else rawNext.pauses,
                )
            } else {
                rawNext
            }
        val updated = store.copy(templates = store.templates.map { if (it.id == templateId) next else it })
        return OccurrenceOverrides.rekeyOverridesForTemplateChange(updated, previous, next, today)
    }

    fun setTemplateReminder(
        store: ExpenseStore,
        templateId: String,
        reminder: ExpenseReminderSettings?,
        today: LocalDate = LocalDate.now(),
    ): ExpenseStore = updateTemplate(store, templateId, today) { it.copy(reminder = reminder) }
}
