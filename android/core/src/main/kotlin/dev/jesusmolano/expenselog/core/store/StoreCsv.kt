package dev.jesusmolano.expenselog.core.store

import dev.jesusmolano.expenselog.core.domain.Calendar
import dev.jesusmolano.expenselog.core.domain.Categories
import dev.jesusmolano.expenselog.core.domain.ExpenseDetailsHelper
import dev.jesusmolano.expenselog.core.domain.Finance
import dev.jesusmolano.expenselog.core.domain.Overrides
import dev.jesusmolano.expenselog.core.domain.Recurrence
import dev.jesusmolano.expenselog.core.domain.ReminderSchedule
import dev.jesusmolano.expenselog.core.model.AppLanguage
import dev.jesusmolano.expenselog.core.model.CategoryTone
import dev.jesusmolano.expenselog.core.model.CustomRecurrenceUnit
import dev.jesusmolano.expenselog.core.model.ExpenseAmountChange
import dev.jesusmolano.expenselog.core.model.ExpenseCategory
import dev.jesusmolano.expenselog.core.model.ExpenseOccurrenceOverride
import dev.jesusmolano.expenselog.core.model.ExpenseOccurrenceRecord
import dev.jesusmolano.expenselog.core.model.ExpensePause
import dev.jesusmolano.expenselog.core.model.ExpenseReminderSettings
import dev.jesusmolano.expenselog.core.model.ExpenseStore
import dev.jesusmolano.expenselog.core.model.ExpenseTemplate
import dev.jesusmolano.expenselog.core.model.OccurrenceStatus
import dev.jesusmolano.expenselog.core.model.PaymentMethod
import dev.jesusmolano.expenselog.core.model.RecurrenceFrequency
import dev.jesusmolano.expenselog.core.model.RecurrenceRule
import dev.jesusmolano.expenselog.core.util.IsoTimestamps
import dev.jesusmolano.expenselog.core.util.MoneyMath
import dev.jesusmolano.expenselog.core.util.TextFold
import java.time.LocalDate
import java.util.Locale
import java.util.UUID

data class CsvImportResult(
    val store: ExpenseStore,
    val skippedRows: Int,
)

object StoreCsv {
    const val CSV_BOM = "\uFEFF"
    private val formulaStart = Regex("^[=+\\-@\\t\\r]")

    val COLUMNS =
        listOf(
            "type",
            "expense_id",
            "name",
            "category",
            "amount",
            "currency",
            "frequency",
            "interval",
            "unit",
            "annual_month",
            "rrule",
            "start_date",
            "end_date",
            "pauses",
            "price_changes",
            "due_day",
            "active",
            "reminder_days",
            "description",
            "occurrence_date",
            "due_date",
            "status",
            "paid_at",
            "amount_paid",
            "updated_at",
            "category_tone",
            "notes",
            "cancellation_url",
            "commitment_end_date",
            "payment_method",
            "payment_method_detail",
        )

    fun protectSpreadsheetText(value: String): String = if (formulaStart.containsMatchIn(value)) "'$value" else value

    fun unprotectSpreadsheetText(value: String): String =
        if (value.startsWith("'") && formulaStart.containsMatchIn(value.drop(1))) value.drop(1) else value

    private fun escapeField(
        value: String,
        delimiter: Char,
    ): String =
        if (value.contains(delimiter) || value.any { it == '"' || it == '\r' || it == '\n' } || value != value.trim()) {
            "\"${value.replace("\"", "\"\"")}\""
        } else {
            value
        }

    fun serializeCsv(
        rows: List<List<String>>,
        delimiter: Char = ',',
    ): String = rows.joinToString("\r\n") { row -> row.joinToString(delimiter.toString()) { escapeField(it, delimiter) } }

    fun parseCsv(text: String): List<List<String>> {
        val source = text.removePrefix(CSV_BOM)
        val delimiter = detectDelimiter(source)
        val rows = mutableListOf<List<String>>()
        val row = mutableListOf<String>()
        val field = StringBuilder()
        var quoted = false
        var i = 0
        while (i < source.length) {
            val ch = source[i]
            if (quoted) {
                if (ch == '"' && source.getOrNull(i + 1) == '"') {
                    field.append('"')
                    i += 1
                } else if (ch == '"') {
                    quoted = false
                } else {
                    field.append(ch)
                }
            } else {
                when {
                    ch == '"' && field.isEmpty() -> {
                        quoted = true
                    }

                    ch == delimiter -> {
                        row += field.toString()
                        field.clear()
                    }

                    ch == '\n' || ch == '\r' -> {
                        if (ch == '\r' && source.getOrNull(i + 1) == '\n') i += 1
                        row += field.toString()
                        field.clear()
                        rows += row.toList()
                        row.clear()
                    }

                    else -> {
                        field.append(ch)
                    }
                }
            }
            i += 1
        }
        if (field.isNotEmpty() || row.isNotEmpty()) {
            row += field.toString()
            rows += row.toList()
        }
        return rows.filter { r -> r.any { it.isNotBlank() } }
    }

    private fun detectDelimiter(text: String): Char {
        var commas = 0
        var semicolons = 0
        var quoted = false
        for (ch in text) {
            when {
                ch == '"' -> quoted = !quoted
                !quoted && (ch == '\n' || ch == '\r') -> break
                !quoted && ch == ',' -> commas += 1
                !quoted && ch == ';' -> semicolons += 1
            }
        }
        return if (semicolons > commas) ';' else ','
    }

    private fun formatAmount(amount: Double): String = String.format(Locale.US, "%.2f", amount)

    fun storeToCsv(
        store: ExpenseStore,
        today: LocalDate = LocalDate.now(),
        language: AppLanguage = AppLanguage.ES,
    ): String {
        val cats = store.categories.associateBy { it.id }

        fun catLabel(
            id: String,
            fallback: String = "General",
        ) = Categories.label(cats[id]?.name ?: fallback, language)

        fun catTone(id: String) = cats[id]?.tone?.wire.orEmpty()

        val expenseRows =
            store.templates.map { t ->
                toCells(
                    mapOf(
                        "type" to "expense",
                        "expense_id" to t.id,
                        "name" to protectSpreadsheetText(t.name),
                        "category" to protectSpreadsheetText(catLabel(t.categoryId)),
                        "category_tone" to catTone(t.categoryId),
                        "amount" to formatAmount(t.amount),
                        "currency" to t.currency,
                        "frequency" to t.recurrence.frequency.wire,
                        "interval" to
                            if (t.recurrence.frequency == RecurrenceFrequency.CUSTOM) {
                                (t.recurrence.interval ?: 1).toString()
                            } else {
                                ""
                            },
                        "unit" to
                            if (t.recurrence.frequency == RecurrenceFrequency.CUSTOM) {
                                t.recurrence.unit?.wire ?: "month"
                            } else {
                                ""
                            },
                        "annual_month" to
                            if (t.recurrence.frequency == RecurrenceFrequency.YEARLY) {
                                t.recurrence.annualMonth
                                    ?.toString()
                                    .orEmpty()
                            } else {
                                ""
                            },
                        "rrule" to
                            if (t.recurrence.frequency == RecurrenceFrequency.RRULE) {
                                t.recurrence.rrule.orEmpty()
                            } else {
                                ""
                            },
                        "start_date" to t.startDate,
                        "end_date" to t.endDate.orEmpty(),
                        "pauses" to t.pauses.orEmpty().joinToString(" ") { "${it.from}/${it.to.orEmpty()}" },
                        "price_changes" to t.amountChanges.orEmpty().joinToString(" ") { "${it.from}=${formatAmount(it.amount)}" },
                        "due_day" to t.dueDay.toString(),
                        "active" to if (t.active) "true" else "false",
                        "reminder_days" to (t.reminder?.let { if (it.enabled) it.daysBeforeCharge.toString() else "off" }.orEmpty()),
                        "description" to protectSpreadsheetText(t.description),
                        "updated_at" to t.updatedAt,
                        "notes" to protectSpreadsheetText(t.notes.orEmpty()),
                        "cancellation_url" to t.cancellationUrl.orEmpty(),
                        "commitment_end_date" to t.commitmentEndDate.orEmpty(),
                        "payment_method" to t.paymentMethod?.wire.orEmpty(),
                        "payment_method_detail" to protectSpreadsheetText(t.paymentMethodDetail.orEmpty()),
                    ),
                )
            }

        val first = Finance.earliestOccurrenceDate(store)
        val occRows =
            if (first != null && Calendar.normalizeDateOnly(first) != null) {
                val monthEnd = today.withDayOfMonth(today.lengthOfMonth()).toString()
                val last =
                    store.overrides
                        .flatMap { listOfNotNull(it.occurrenceDate, it.dueDate) }
                        .filter { Calendar.normalizeDateOnly(it) == it }
                        .fold(monthEnd) { acc, d -> if (d > acc) d else acc }
                Finance
                    .generateStoreOccurrences(store, first, last, language)
                    .filter { it.occurrenceDate <= monthEnd || it.override != null || it.record != null }
                    .map { occ ->
                        toCells(
                            mapOf(
                                "type" to "occurrence",
                                "expense_id" to occ.template.id,
                                "name" to protectSpreadsheetText(occ.template.name),
                                "category" to
                                    protectSpreadsheetText(catLabel(occ.template.categoryId, occ.record?.categoryName ?: "General")),
                                "category_tone" to catTone(occ.template.categoryId),
                                "amount" to formatAmount(occ.template.amount),
                                "currency" to occ.template.currency,
                                "occurrence_date" to occ.occurrenceDate,
                                "due_date" to occ.dueDate,
                                "status" to occ.status.wire,
                                "paid_at" to (occ.override?.paidAt ?: occ.record?.paidAt).orEmpty(),
                                "amount_paid" to ((occ.override?.amountPaid ?: occ.record?.amountPaid)?.let(::formatAmount).orEmpty()),
                                "updated_at" to (occ.override?.updatedAt ?: occ.record?.updatedAt).orEmpty(),
                            ),
                        )
                    }
            } else {
                emptyList()
            }

        return CSV_BOM + serializeCsv(listOf(COLUMNS) + expenseRows + occRows)
    }

    private fun toCells(row: Map<String, String>): List<String> = COLUMNS.map { row[it].orEmpty() }

    fun csvToStore(
        text: String,
        today: LocalDate = LocalDate.now(),
        nowIso: String = IsoTimestamps.now(),
        current: ExpenseStore? = null,
    ): CsvImportResult {
        if (text.isBlank()) throw BackupException(BackupError.EMPTY)
        val parsed = parseCsv(text)
        val header = parsed.firstOrNull() ?: throw BackupException(BackupError.EMPTY)
        val columns = header.map { TextFold.fold(it).replace(Regex("[\\s-]+"), "_") }
        if ("name" !in columns || "amount" !in columns) throw BackupException(BackupError.CSV_COLUMNS)

        val rows =
            parsed.drop(1).map { cells ->
                columns.mapIndexed { idx, col -> col to cells.getOrElse(idx) { "" }.trim() }.toMap()
            }
        val hasType = "type" in columns
        val currentMonthId = today.toString().take(7)
        val byName =
            current
                ?.categories
                .orEmpty()
                .associateBy { TextFold.fold(it.name) }
                .toMutableMap()
        val usedCats = LinkedHashMap<String, ExpenseCategory>()

        fun resolveCat(
            label: String,
            tone: CategoryTone?,
        ): String = Categories.resolveCategoryName(label, byName.values.map { it.name }, aliases = tone == null)

        fun catIdFor(
            label: String,
            tone: CategoryTone?,
        ): String {
            val resolved = resolveCat(label, tone)
            val key = TextFold.fold(resolved)
            val existing = byName[key]
            val cat =
                existing ?: run {
                    val (n, icon, t) = Categories.newCategoryFields(resolved, tone)
                    ExpenseCategory("cat-${UUID.randomUUID()}", "demo", n, icon, t, nowIso).also { byName[key] = it }
                }
            usedCats[cat.id] = cat
            return cat.id
        }

        val templates = LinkedHashMap<String, ExpenseTemplate>()
        var skipped = 0
        for (row in rows) {
            val type = if (hasType) TextFold.fold(row["type"].orEmpty()) else "expense"
            if (type != "expense") continue
            val name = unprotectSpreadsheetText(row["name"].orEmpty()).trim()
            val amount = MoneyMath.parseMoneyInput(row["amount"].orEmpty())
            if (name.isEmpty() || amount == null || amount <= 0.0) {
                skipped += 1
                continue
            }
            val startDate = Calendar.normalizeDateOnly(row["start_date"]) ?: today.toString()
            val endDate = Calendar.normalizeDateOnly(row["end_date"])?.takeIf { it >= startDate }
            val updatedAt = row["updated_at"]?.takeIf { IsoTimestamps.isValid(it) } ?: nowIso
            val tone = CategoryTone.fromWire(TextFold.fold(row["category_tone"].orEmpty()))
            val freqWire = TextFold.fold(row["frequency"].orEmpty())
            val recurrence =
                when {
                    freqWire == "custom" -> {
                        RecurrenceRule(
                            RecurrenceFrequency.CUSTOM,
                            interval = row["interval"]?.toIntOrNull()?.coerceIn(1, 999) ?: 1,
                            unit = CustomRecurrenceUnit.fromWire(TextFold.fold(row["unit"].orEmpty())) ?: CustomRecurrenceUnit.MONTH,
                        )
                    }

                    freqWire == "yearly" -> {
                        RecurrenceRule(
                            RecurrenceFrequency.YEARLY,
                            annualMonth = row["annual_month"]?.toIntOrNull()?.coerceIn(1, 12) ?: startDate.substring(5, 7).toInt(),
                        )
                    }

                    freqWire == "rrule" && !row["rrule"].isNullOrBlank() -> {
                        RecurrenceRule(RecurrenceFrequency.RRULE, rrule = row["rrule"])
                    }

                    else -> {
                        RecurrenceRule(RecurrenceFrequency.fromWire(freqWire) ?: RecurrenceFrequency.MONTHLY)
                    }
                }
            val reminder =
                row["reminder_days"]?.takeIf { it.isNotBlank() }?.let { raw ->
                    if (Regex("^(off|false|no|n)$", RegexOption.IGNORE_CASE).matches(raw)) {
                        ExpenseReminderSettings(false, ReminderSchedule.DEFAULT_PREFERENCES.defaultDaysBefore)
                    } else {
                        raw.toIntOrNull()?.takeIf { it in 0..30 }?.let { ExpenseReminderSettings(true, it) }
                    }
                }
            val pauses =
                row["pauses"]
                    ?.split(Regex("[\\s;]+"))
                    ?.filter { it.isNotBlank() }
                    ?.mapNotNull { entry ->
                        val parts = entry.split("/")
                        val from = Calendar.normalizeDateOnly(parts.getOrNull(0)) ?: return@mapNotNull null
                        val toRaw = parts.getOrNull(1)?.takeIf { it.isNotBlank() }
                        if (toRaw == null) {
                            ExpensePause(from, null)
                        } else {
                            Calendar.normalizeDateOnly(toRaw)?.takeIf { it >= from }?.let { ExpensePause(from, it) }
                        }
                    }?.takeIf { it.isNotEmpty() }
            val changes =
                row["price_changes"]
                    ?.split(Regex("[\\s;]+"))
                    ?.filter { it.isNotBlank() }
                    ?.mapNotNull { entry ->
                        val parts = entry.split("=")
                        val from = Calendar.normalizeDateOnly(parts.getOrNull(0)) ?: return@mapNotNull null
                        val amt = MoneyMath.parseMoneyInput(parts.getOrNull(1).orEmpty())?.takeIf { it > 0.0 } ?: return@mapNotNull null
                        ExpenseAmountChange(from, amt)
                    }?.takeIf { it.isNotEmpty() }
            val details =
                ExpenseDetailsHelper.sanitize(
                    notes = unprotectSpreadsheetText(row["notes"].orEmpty()),
                    cancellationUrl = row["cancellation_url"],
                    commitmentEndDate = row["commitment_end_date"],
                    paymentMethod = PaymentMethod.fromWire(TextFold.fold(row["payment_method"].orEmpty())),
                    paymentMethodDetail = unprotectSpreadsheetText(row["payment_method_detail"].orEmpty()),
                )
            val id = row["expense_id"]?.takeIf { it.isNotBlank() } ?: "exp-${UUID.randomUUID()}"
            templates[id] =
                ExpenseTemplate(
                    id = id,
                    userId = "demo",
                    name = name,
                    description = unprotectSpreadsheetText(row["description"].orEmpty()).trim(),
                    amount = amount,
                    currency = "EUR",
                    categoryId = catIdFor(unprotectSpreadsheetText(row["category"].orEmpty()).trim(), tone),
                    startDate = startDate,
                    endDate = endDate,
                    dueDay = row["due_day"]?.toIntOrNull()?.coerceIn(1, 31) ?: startDate.takeLast(2).toInt(),
                    recurrence = recurrence,
                    reminder = reminder,
                    amountChanges = changes,
                    pauses = pauses,
                    active = !Regex("^(false|0|no|n)$", RegexOption.IGNORE_CASE).matches(row["active"].orEmpty()),
                    createdAt = updatedAt,
                    updatedAt = updatedAt,
                    notes = details.notes,
                    cancellationUrl = details.cancellationUrl,
                    commitmentEndDate = details.commitmentEndDate,
                    paymentMethod = details.paymentMethod,
                    paymentMethodDetail = details.paymentMethodDetail,
                )
        }

        val knownTemplates = current?.templates.orEmpty().associateBy { it.id } + templates
        val overrides = mutableListOf<ExpenseOccurrenceOverride>()
        val records = mutableListOf<ExpenseOccurrenceRecord>()

        for (row in rows) {
            val type = if (hasType) TextFold.fold(row["type"].orEmpty()) else "expense"
            if (type == "expense") continue
            if (type != "occurrence") {
                skipped += 1
                continue
            }
            val templateId = row["expense_id"].orEmpty()
            val occDate = Calendar.normalizeDateOnly(row["occurrence_date"])
            if (templateId.isEmpty() || occDate == null) {
                skipped += 1
                continue
            }
            val status = OccurrenceStatus.fromWire(TextFold.fold(row["status"].orEmpty())) ?: OccurrenceStatus.DUE
            val dueDate = Calendar.normalizeDateOnly(row["due_date"]) ?: occDate
            val updatedAt = row["updated_at"]?.takeIf { IsoTimestamps.isValid(it) } ?: nowIso
            val paidAt = if (status == OccurrenceStatus.PAID) row["paid_at"]?.takeIf { IsoTimestamps.isValid(it) } else null
            val amountPaid = if (status == OccurrenceStatus.PAID) MoneyMath.parseMoneyInput(row["amount_paid"].orEmpty()) else null
            val plannedAmount = MoneyMath.parseMoneyInput(row["amount"].orEmpty())
            val name = unprotectSpreadsheetText(row["name"].orEmpty()).trim().takeIf { it.isNotEmpty() }
            val tone = CategoryTone.fromWire(TextFold.fold(row["category_tone"].orEmpty()))
            val catName = row["category"]?.takeIf { it.isNotBlank() }?.let { resolveCat(unprotectSpreadsheetText(it), tone) }
            val tpl = knownTemplates[templateId]

            val closed = occDate.take(7) < currentMonthId && dueDate.take(7) < currentMonthId
            if (closed) {
                val recName = name ?: tpl?.name
                val recAmount = plannedAmount ?: tpl?.let { Recurrence.templateAmountOn(it, occDate) } ?: amountPaid
                if (recName == null || recAmount == null || recAmount <= 0.0) {
                    skipped += 1
                    continue
                }
                val finalCat = catName ?: tpl?.let { byName.values.firstOrNull { c -> c.id == it.categoryId }?.name } ?: "General"
                records +=
                    ExpenseOccurrenceRecord(
                        id = Finance.occurrenceRecordId(templateId, occDate),
                        userId = "demo",
                        templateId = templateId,
                        occurrenceDate = occDate,
                        monthId = dueDate.take(7),
                        dueDate = dueDate,
                        name = recName,
                        description = tpl?.description.orEmpty(),
                        plannedAmount = recAmount,
                        currency = "EUR",
                        categoryId = catIdFor(finalCat, tone),
                        categoryName = finalCat,
                        status = status,
                        sortOrder = 0,
                        paidAt = paidAt,
                        amountPaid = amountPaid,
                        source = "native",
                        createdAt = updatedAt,
                        updatedAt = updatedAt,
                    )
            } else if (tpl != null) {
                val catId = catName?.let { catIdFor(it, tone) }
                val ovrDue = dueDate.takeIf { it != occDate }
                val ovrAmt = plannedAmount?.takeIf { it > 0.0 && it != Recurrence.templateAmountOn(tpl, occDate) }
                val ovrName = name?.takeIf { it != tpl.name }
                val ovrCat = catId?.takeIf { it != tpl.categoryId }
                if (status != OccurrenceStatus.DUE || ovrDue != null || ovrAmt != null || ovrName != null || ovrCat != null ||
                    paidAt != null ||
                    amountPaid != null
                ) {
                    overrides +=
                        ExpenseOccurrenceOverride(
                            id = Overrides.overrideIdFor(templateId, occDate),
                            userId = "demo",
                            templateId = templateId,
                            occurrenceDate = occDate,
                            dueDate = ovrDue,
                            status = status,
                            name = ovrName,
                            amount = ovrAmt,
                            categoryId = ovrCat,
                            paidAt = paidAt,
                            amountPaid = amountPaid,
                            updatedAt = updatedAt,
                            statusUpdatedAt = updatedAt,
                        )
                }
            } else {
                skipped += 1
            }
        }

        if (templates.isEmpty() && overrides.isEmpty() && records.isEmpty()) {
            throw BackupException(BackupError.CSV_NO_ROWS)
        }
        val normalized =
            StoreNormalization.normalize(
                ExpenseStore(
                    schemaVersion = 3,
                    categories = usedCats.values.toList(),
                    templates = templates.values.toList(),
                    overrides = overrides,
                    occurrenceRecords = records,
                    preferences = current?.preferences ?: ExpenseStore().preferences,
                ),
                today = today,
            )
        return CsvImportResult(normalized, skipped)
    }
}
