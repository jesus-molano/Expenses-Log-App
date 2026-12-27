package dev.jesusmolano.expenselog.core.store

import dev.jesusmolano.expenselog.core.model.AppLanguage
import dev.jesusmolano.expenselog.core.model.AppTheme
import dev.jesusmolano.expenselog.core.model.BalanceAccount
import dev.jesusmolano.expenselog.core.model.BalanceAccountRole
import dev.jesusmolano.expenselog.core.model.BalanceCheckin
import dev.jesusmolano.expenselog.core.model.BudgetCycleAnchor
import dev.jesusmolano.expenselog.core.model.BudgetCycleSetting
import dev.jesusmolano.expenselog.core.model.CategoryTone
import dev.jesusmolano.expenselog.core.model.CustomRecurrenceUnit
import dev.jesusmolano.expenselog.core.model.DeletedIds
import dev.jesusmolano.expenselog.core.model.EmptyJsonObject
import dev.jesusmolano.expenselog.core.model.ExpenseAmountChange
import dev.jesusmolano.expenselog.core.model.ExpenseCategory
import dev.jesusmolano.expenselog.core.model.ExpenseOccurrenceOverride
import dev.jesusmolano.expenselog.core.model.ExpenseOccurrenceRecord
import dev.jesusmolano.expenselog.core.model.ExpensePause
import dev.jesusmolano.expenselog.core.model.ExpenseReminderSettings
import dev.jesusmolano.expenselog.core.model.ExpenseStore
import dev.jesusmolano.expenselog.core.model.ExpenseTemplate
import dev.jesusmolano.expenselog.core.model.FinanceStore
import dev.jesusmolano.expenselog.core.model.IncomeEvent
import dev.jesusmolano.expenselog.core.model.MonthClosure
import dev.jesusmolano.expenselog.core.model.MonthlySalarySettings
import dev.jesusmolano.expenselog.core.model.MonthlySavingsContribution
import dev.jesusmolano.expenselog.core.model.MonthlySavingsTarget
import dev.jesusmolano.expenselog.core.model.OccurrenceStatus
import dev.jesusmolano.expenselog.core.model.PaymentMethod
import dev.jesusmolano.expenselog.core.model.RecurrenceFrequency
import dev.jesusmolano.expenselog.core.model.RecurrenceRule
import dev.jesusmolano.expenselog.core.model.ReminderPreferences
import dev.jesusmolano.expenselog.core.model.SalaryExtraPaySettings
import dev.jesusmolano.expenselog.core.model.SalaryReceipt
import dev.jesusmolano.expenselog.core.model.SavingsEntry
import dev.jesusmolano.expenselog.core.model.StorePreferences
import dev.jesusmolano.expenselog.core.util.IsoTimestamps
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/**
 * Codec JSON manual sobre `JsonObject` para garantizar preservación exacta de claves desconocidas
 * (v3 passthrough, p. ej. `bankSource`, `cardLast4` o futuras propiedades) y compatibilidad 100 %
 * con el JSONB de `public.app_stores`.
 */
object StoreCodec {
    val json =
        Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
            explicitNulls = false
        }

    val prettyJson =
        Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
            explicitNulls = false
            prettyPrint = true
        }

    val STORE_KEYS =
        setOf("categories", "schemaVersion", "templates", "overrides", "occurrenceRecords", "finance", "deleted", "preferences")
    val FINANCE_KEYS =
        setOf(
            "incomeEvents",
            "monthlySalary",
            "monthlySavingsTargets",
            "monthlySavingsContributions",
            "savingsEntries",
            "monthClosures",
            "budgetCycle",
            "balanceCheckins",
            "balanceAccounts",
            "accountCheckins",
            "salaryExtraPays",
            "salaryReceipts",
        )
    val DELETED_KEYS =
        setOf("categories", "templates", "overrides", "incomeEvents", "occurrenceRecords", "savingsContributions", "monthlySalary")
    val PREFERENCE_KEYS = setOf("theme", "language", "reminders")
    val RETIRED_KEYS = setOf("bankMovements", "bankMerchantAliases", "accounts", "allocation", "incomeSources", "purposes")

    private val CATEGORY_KEYS = setOf("id", "userId", "name", "icon", "tone", "updatedAt")
    private val TEMPLATE_KEYS =
        setOf(
            "id",
            "userId",
            "name",
            "description",
            "amount",
            "currency",
            "categoryId",
            "startDate",
            "endDate",
            "dueDay",
            "recurrence",
            "reminder",
            "amountChanges",
            "pauses",
            "active",
            "createdAt",
            "updatedAt",
            "notes",
            "cancellationUrl",
            "commitmentEndDate",
            "paymentMethod",
            "paymentMethodDetail",
        )
    private val OVERRIDE_KEYS =
        setOf(
            "id",
            "userId",
            "templateId",
            "occurrenceDate",
            "dueDate",
            "sortOrder",
            "status",
            "name",
            "amount",
            "categoryId",
            "paidAt",
            "amountPaid",
            "note",
            "reminderDismissedAt",
            "reminderDismissedChargeDate",
            "updatedAt",
            "statusUpdatedAt",
        )
    private val RECORD_KEYS =
        setOf(
            "id",
            "userId",
            "templateId",
            "occurrenceDate",
            "monthId",
            "dueDate",
            "name",
            "description",
            "plannedAmount",
            "currency",
            "categoryId",
            "categoryName",
            "status",
            "sortOrder",
            "paidAt",
            "amountPaid",
            "source",
            "createdAt",
            "updatedAt",
        )
    private val INCOME_KEYS = setOf("id", "userId", "name", "amount", "currency", "receivedAt", "note", "createdAt", "updatedAt")
    private val ACCOUNT_KEYS = setOf("name", "role", "order", "createdAt", "updatedAt", "deletedAt")
    private val REMINDER_KEYS =
        setOf(
            "defaultEnabled",
            "defaultDaysBefore",
            "longCycleDaysBefore",
            "onChargeDay",
            "askIfCharged",
            "monthClose",
            "payday",
            "pushHour",
            "timeZone",
            "updatedAt",
        )
    private val SAVINGS_ENTRY_KEYS = setOf("id", "monthId", "date", "amount", "note", "createdAt", "updatedAt", "deletedAt")
    private val FORBIDDEN_KEYS = setOf("__proto__", "constructor", "prototype", "toString", "valueOf", "hasOwnProperty")

    fun decodeJsonObject(raw: String): JsonObject = json.parseToJsonElement(raw).jsonObject

    fun encodeStore(
        store: ExpenseStore,
        pretty: Boolean = false,
    ): String {
        val obj = toJsonObject(store)
        return if (pretty) prettyJson.encodeToString(JsonObject.serializer(), obj) else json.encodeToString(JsonObject.serializer(), obj)
    }

    fun decodeStore(raw: String): ExpenseStore = fromJsonObject(decodeJsonObject(raw))

    fun unknownEntries(
        obj: JsonObject?,
        known: Set<String>,
    ): JsonObject {
        if (obj == null) return EmptyJsonObject
        return buildJsonObject {
            for ((k, v) in obj) {
                if (k !in known && k !in RETIRED_KEYS && k !in FORBIDDEN_KEYS) put(k, v)
            }
        }
    }

    fun toJsonObject(store: ExpenseStore): JsonObject =
        buildJsonObject {
            for ((k, v) in store.extras) put(k, v)
            put("schemaVersion", store.schemaVersion)
            put("categories", buildJsonArray { store.categories.forEach { add(encodeCategory(it)) } })
            put("templates", buildJsonArray { store.templates.forEach { add(encodeTemplate(it)) } })
            put("overrides", buildJsonArray { store.overrides.forEach { add(encodeOverride(it)) } })
            put("occurrenceRecords", buildJsonArray { store.occurrenceRecords.forEach { add(encodeRecord(it)) } })
            put("finance", encodeFinance(store.finance))
            put("deleted", encodeDeleted(store.deleted))
            put("preferences", encodePreferences(store.preferences))
        }

    private fun encodeCategory(cat: ExpenseCategory): JsonObject =
        buildJsonObject {
            for ((k, v) in cat.extras) put(k, v)
            put("id", cat.id)
            put("userId", cat.userId)
            put("name", cat.name)
            put("icon", cat.icon)
            put("tone", cat.tone.wire)
            cat.updatedAt?.let { put("updatedAt", it) }
        }

    private fun encodeTemplate(t: ExpenseTemplate): JsonObject =
        buildJsonObject {
            for ((k, v) in t.extras) put(k, v)
            put("id", t.id)
            put("userId", t.userId)
            put("name", t.name)
            put("description", t.description)
            put("amount", t.amount)
            put("currency", t.currency)
            put("categoryId", t.categoryId)
            put("startDate", t.startDate)
            t.endDate?.let { put("endDate", it) }
            put("dueDay", t.dueDay)
            put(
                "recurrence",
                buildJsonObject {
                    put("frequency", t.recurrence.frequency.wire)
                    t.recurrence.interval?.let { put("interval", it) }
                    t.recurrence.unit?.let { put("unit", it.wire) }
                    t.recurrence.rrule?.let { put("rrule", it) }
                    t.recurrence.annualMonth?.let { put("annualMonth", it) }
                },
            )
            t.reminder?.let { r ->
                put(
                    "reminder",
                    buildJsonObject {
                        put("enabled", r.enabled)
                        put("daysBeforeCharge", r.daysBeforeCharge)
                    },
                )
            }
            t.amountChanges?.takeIf { it.isNotEmpty() }?.let { list ->
                put(
                    "amountChanges",
                    buildJsonArray {
                        list.forEach { ch ->
                            add(
                                buildJsonObject {
                                    put("from", ch.from)
                                    put("amount", ch.amount)
                                },
                            )
                        }
                    },
                )
            }
            t.pauses?.takeIf { it.isNotEmpty() }?.let { list ->
                put(
                    "pauses",
                    buildJsonArray {
                        list.forEach { p ->
                            add(
                                buildJsonObject {
                                    put("from", p.from)
                                    p.to?.let { put("to", it) }
                                },
                            )
                        }
                    },
                )
            }
            put("active", t.active)
            t.notes?.let { put("notes", it) }
            t.cancellationUrl?.let { put("cancellationUrl", it) }
            t.commitmentEndDate?.let { put("commitmentEndDate", it) }
            t.paymentMethod?.let { put("paymentMethod", it.wire) }
            t.paymentMethodDetail?.let { put("paymentMethodDetail", it) }
            put("createdAt", t.createdAt)
            put("updatedAt", t.updatedAt)
        }

    private fun encodeOverride(o: ExpenseOccurrenceOverride): JsonObject =
        buildJsonObject {
            for ((k, v) in o.extras) put(k, v)
            put("id", o.id)
            put("userId", o.userId)
            put("templateId", o.templateId)
            put("occurrenceDate", o.occurrenceDate)
            o.dueDate?.let { put("dueDate", it) }
            o.sortOrder?.let { put("sortOrder", it) }
            put("status", o.status.wire)
            o.name?.let { put("name", it) }
            o.amount?.let { put("amount", it) }
            o.categoryId?.let { put("categoryId", it) }
            o.paidAt?.let { put("paidAt", it) }
            o.amountPaid?.let { put("amountPaid", it) }
            o.note?.let { put("note", it) }
            o.reminderDismissedAt?.let { put("reminderDismissedAt", it) }
            o.reminderDismissedChargeDate?.let { put("reminderDismissedChargeDate", it) }
            o.updatedAt?.let { put("updatedAt", it) }
            o.statusUpdatedAt?.let { put("statusUpdatedAt", it) }
        }

    private fun encodeRecord(r: ExpenseOccurrenceRecord): JsonObject =
        buildJsonObject {
            for ((k, v) in r.extras) put(k, v)
            put("id", r.id)
            put("userId", r.userId)
            put("templateId", r.templateId)
            put("occurrenceDate", r.occurrenceDate)
            put("monthId", r.monthId)
            put("dueDate", r.dueDate)
            put("name", r.name)
            put("description", r.description)
            put("plannedAmount", r.plannedAmount)
            put("currency", r.currency)
            put("categoryId", r.categoryId)
            put("categoryName", r.categoryName)
            put("status", r.status.wire)
            put("sortOrder", r.sortOrder)
            r.paidAt?.let { put("paidAt", it) }
            r.amountPaid?.let { put("amountPaid", it) }
            put("source", r.source)
            put("createdAt", r.createdAt)
            put("updatedAt", r.updatedAt)
        }

    private fun encodeFinance(f: FinanceStore): JsonObject =
        buildJsonObject {
            for ((k, v) in f.extras) put(k, v)
            put(
                "incomeEvents",
                buildJsonArray {
                    f.incomeEvents.forEach { ev ->
                        add(
                            buildJsonObject {
                                for ((k, v) in ev.extras) put(k, v)
                                put("id", ev.id)
                                put("userId", ev.userId)
                                put("name", ev.name)
                                put("amount", ev.amount)
                                put("currency", ev.currency)
                                put("receivedAt", ev.receivedAt)
                                ev.note?.let { put("note", it) }
                                put("createdAt", ev.createdAt)
                                put("updatedAt", ev.updatedAt)
                            },
                        )
                    }
                },
            )
            put(
                "monthlySalary",
                buildJsonObject {
                    for ((monthId, s) in f.monthlySalary) {
                        put(
                            monthId,
                            buildJsonObject {
                                put("amount", s.amount)
                                put("dayOfMonth", s.dayOfMonth)
                                s.updatedAt?.let { put("updatedAt", it) }
                                if (s.onlyThisMonth == true) put("onlyThisMonth", true)
                            },
                        )
                    }
                },
            )
            put(
                "monthlySavingsTargets",
                buildJsonObject {
                    for ((monthId, t) in f.monthlySavingsTargets) {
                        put(
                            monthId,
                            buildJsonObject {
                                put("amount", t.amount)
                                put("updatedAt", t.updatedAt)
                            },
                        )
                    }
                },
            )
            put(
                "monthlySavingsContributions",
                buildJsonObject {
                    for ((monthId, c) in f.monthlySavingsContributions) {
                        put(
                            monthId,
                            buildJsonObject {
                                put("id", c.id)
                                put("userId", c.userId)
                                put("monthId", c.monthId)
                                put("amount", c.amount)
                                c.transferredAt?.let { put("transferredAt", it) }
                                put("source", c.source)
                                put("createdAt", c.createdAt)
                                put("updatedAt", c.updatedAt)
                            },
                        )
                    }
                },
            )
            if (f.savingsEntries.isNotEmpty()) {
                put(
                    "savingsEntries",
                    buildJsonObject {
                        for ((id, e) in f.savingsEntries) {
                            put(
                                id,
                                buildJsonObject {
                                    for ((k, v) in e.extras) put(k, v)
                                    put("id", e.id)
                                    put("monthId", e.monthId)
                                    put("date", e.date)
                                    put("amount", e.amount)
                                    e.note?.let { put("note", it) }
                                    put("createdAt", e.createdAt)
                                    put("updatedAt", e.updatedAt)
                                    e.deletedAt?.let { put("deletedAt", it) }
                                },
                            )
                        }
                    },
                )
            }
            if (f.monthClosures.isNotEmpty()) {
                put(
                    "monthClosures",
                    buildJsonObject {
                        for ((m, c) in f.monthClosures) {
                            put(
                                m,
                                buildJsonObject {
                                    put("closedAt", c.closedAt)
                                    put("updatedAt", c.updatedAt)
                                    c.reopenedAt?.let { put("reopenedAt", it) }
                                },
                            )
                        }
                    },
                )
            }
            f.budgetCycle?.let { bc ->
                put(
                    "budgetCycle",
                    buildJsonObject {
                        put("anchor", bc.anchor.wire)
                        put("updatedAt", bc.updatedAt)
                    },
                )
            }
            if (f.balanceCheckins.isNotEmpty()) put("balanceCheckins", encodeCheckins(f.balanceCheckins))
            if (f.balanceAccounts.isNotEmpty()) {
                put(
                    "balanceAccounts",
                    buildJsonObject {
                        for ((id, a) in f.balanceAccounts) {
                            put(
                                id,
                                buildJsonObject {
                                    for ((k, v) in a.extras) put(k, v)
                                    put("name", a.name)
                                    put("role", a.role.wire)
                                    put("order", a.order)
                                    put("createdAt", a.createdAt)
                                    put("updatedAt", a.updatedAt)
                                    a.deletedAt?.let { put("deletedAt", it) }
                                },
                            )
                        }
                    },
                )
            }
            if (f.accountCheckins.isNotEmpty()) put("accountCheckins", encodeCheckins(f.accountCheckins))
            if (f.salaryExtraPays.isNotEmpty()) {
                put(
                    "salaryExtraPays",
                    buildJsonObject {
                        for ((m, ep) in f.salaryExtraPays) {
                            put(
                                m,
                                buildJsonObject {
                                    put("months", buildJsonArray { ep.months.forEach { add(JsonPrimitive(it)) } })
                                    ep.amount?.let { put("amount", it) }
                                    put("updatedAt", ep.updatedAt)
                                },
                            )
                        }
                    },
                )
            }
            if (f.salaryReceipts.isNotEmpty()) {
                put(
                    "salaryReceipts",
                    buildJsonObject {
                        for ((m, sr) in f.salaryReceipts) {
                            put(
                                m,
                                buildJsonObject {
                                    put("amount", sr.amount)
                                    put("receivedOn", sr.receivedOn)
                                    put("updatedAt", sr.updatedAt)
                                    if (sr.undone == true) put("undone", true)
                                },
                            )
                        }
                    },
                )
            }
        }

    private fun encodeCheckins(map: Map<String, BalanceCheckin>): JsonObject =
        buildJsonObject {
            for ((key, c) in map) {
                put(
                    key,
                    buildJsonObject {
                        put("amount", c.amount)
                        put("updatedAt", c.updatedAt)
                        c.deletedAt?.let { put("deletedAt", it) }
                    },
                )
            }
        }

    private fun encodeDeleted(d: DeletedIds): JsonObject =
        buildJsonObject {
            for ((k, v) in d.extras) put(k, v)
            put("categories", buildJsonArray { d.categories.forEach { add(JsonPrimitive(it)) } })
            put("templates", buildJsonArray { d.templates.forEach { add(JsonPrimitive(it)) } })
            put("overrides", buildJsonArray { d.overrides.forEach { add(JsonPrimitive(it)) } })
            put("incomeEvents", buildJsonArray { d.incomeEvents.forEach { add(JsonPrimitive(it)) } })
            put("occurrenceRecords", buildJsonArray { d.occurrenceRecords.forEach { add(JsonPrimitive(it)) } })
            put("savingsContributions", buildJsonArray { d.savingsContributions.forEach { add(JsonPrimitive(it)) } })
            put("monthlySalary", buildJsonArray { d.monthlySalary.forEach { add(JsonPrimitive(it)) } })
        }

    private fun encodePreferences(p: StorePreferences): JsonObject =
        buildJsonObject {
            for ((k, v) in p.extras) put(k, v)
            put("theme", p.themeRaw)
            put("language", p.language.wire)
            p.reminders?.let { r ->
                put(
                    "reminders",
                    buildJsonObject {
                        for ((k, v) in r.extras) put(k, v)
                        put("defaultEnabled", r.defaultEnabled)
                        put("defaultDaysBefore", r.defaultDaysBefore)
                        put("longCycleDaysBefore", r.longCycleDaysBefore)
                        put("onChargeDay", r.onChargeDay)
                        put("askIfCharged", r.askIfCharged)
                        put("monthClose", r.monthClose)
                        put("payday", r.payday)
                        put("pushHour", r.pushHour)
                        put("timeZone", r.timeZone)
                        put("updatedAt", r.updatedAt)
                    },
                )
            }
        }

    fun fromJsonObject(obj: JsonObject): ExpenseStore {
        val schemaVersion = obj.int("schemaVersion") ?: 1
        val keepUnknown = schemaVersion >= 3
        val categories =
            (obj["categories"] as? JsonArray)?.mapNotNull { decodeCategory(it as? JsonObject ?: return@mapNotNull null, keepUnknown) }
                ?: emptyList()
        val templates =
            (obj["templates"] as? JsonArray)?.mapNotNull { decodeTemplate(it as? JsonObject ?: return@mapNotNull null, keepUnknown) }
                ?: emptyList()
        val overrides =
            (obj["overrides"] as? JsonArray)?.mapNotNull { decodeOverride(it as? JsonObject ?: return@mapNotNull null, keepUnknown) }
                ?: emptyList()
        val records =
            (obj["occurrenceRecords"] as? JsonArray)?.mapNotNull { decodeRecord(it as? JsonObject ?: return@mapNotNull null, keepUnknown) }
                ?: emptyList()
        val finance = decodeFinance(obj["finance"] as? JsonObject, keepUnknown)
        val deleted = decodeDeleted(obj["deleted"] as? JsonObject, keepUnknown)
        val preferences = decodePreferences(obj["preferences"] as? JsonObject, keepUnknown)
        return ExpenseStore(
            schemaVersion = schemaVersion,
            categories = categories,
            templates = templates,
            overrides = overrides,
            occurrenceRecords = records,
            finance = finance,
            deleted = deleted,
            preferences = preferences,
            extras = if (keepUnknown) unknownEntries(obj, STORE_KEYS) else EmptyJsonObject,
        )
    }

    private fun decodeCategory(
        obj: JsonObject,
        keepUnknown: Boolean,
    ): ExpenseCategory? {
        val id = obj.str("id")?.takeIf { it.isNotEmpty() } ?: return null
        return ExpenseCategory(
            id = id,
            userId = obj.str("userId") ?: "demo",
            name = obj.str("name") ?: "General",
            icon = obj.str("icon") ?: "Tag",
            tone = CategoryTone.fromWire(obj.str("tone")) ?: CategoryTone.SLATE,
            updatedAt = obj.str("updatedAt"),
            extras = if (keepUnknown) unknownEntries(obj, CATEGORY_KEYS) else EmptyJsonObject,
        )
    }

    private fun decodeTemplate(
        obj: JsonObject,
        keepUnknown: Boolean,
    ): ExpenseTemplate? {
        val id = obj.str("id")?.takeIf { it.isNotEmpty() } ?: return null
        val recObj = obj["recurrence"] as? JsonObject
        val recurrence =
            RecurrenceRule(
                frequency = RecurrenceFrequency.fromWire(recObj?.str("frequency")) ?: RecurrenceFrequency.MONTHLY,
                interval = recObj?.int("interval"),
                unit = CustomRecurrenceUnit.fromWire(recObj?.str("unit")),
                rrule = recObj?.str("rrule"),
                annualMonth = recObj?.int("annualMonth"),
            )
        val reminderObj = obj["reminder"] as? JsonObject
        val reminder =
            reminderObj?.let {
                ExpenseReminderSettings(
                    enabled = it.bool("enabled") ?: false,
                    daysBeforeCharge = it.int("daysBeforeCharge") ?: 3,
                )
            }
        val changes =
            (obj["amountChanges"] as? JsonArray)?.mapNotNull { el ->
                val o = el as? JsonObject ?: return@mapNotNull null
                val from = o.str("from") ?: return@mapNotNull null
                val amount = o.double("amount") ?: return@mapNotNull null
                ExpenseAmountChange(from, amount)
            }
        val pauses =
            (obj["pauses"] as? JsonArray)?.mapNotNull { el ->
                val o = el as? JsonObject ?: return@mapNotNull null
                val from = o.str("from") ?: return@mapNotNull null
                ExpensePause(from, o.str("to"))
            }
        return ExpenseTemplate(
            id = id,
            userId = obj.str("userId") ?: "demo",
            name = obj.str("name") ?: "",
            description = obj.str("description") ?: "",
            amount = obj.double("amount") ?: 0.0,
            currency = obj.str("currency") ?: "EUR",
            categoryId = obj.str("categoryId") ?: "",
            startDate = obj.str("startDate") ?: "",
            endDate = obj.str("endDate"),
            dueDay = obj.int("dueDay") ?: 1,
            recurrence = recurrence,
            reminder = reminder,
            amountChanges = changes?.takeIf { it.isNotEmpty() },
            pauses = pauses?.takeIf { it.isNotEmpty() },
            active = obj.bool("active") ?: true,
            createdAt = obj.str("createdAt") ?: IsoTimestamps.EPOCH,
            updatedAt = obj.str("updatedAt") ?: IsoTimestamps.EPOCH,
            notes = obj.str("notes"),
            cancellationUrl = obj.str("cancellationUrl"),
            commitmentEndDate = obj.str("commitmentEndDate"),
            paymentMethod = PaymentMethod.fromWire(obj.str("paymentMethod")),
            paymentMethodDetail = obj.str("paymentMethodDetail"),
            extras = if (keepUnknown) unknownEntries(obj, TEMPLATE_KEYS) else EmptyJsonObject,
        )
    }

    private fun decodeOverride(
        obj: JsonObject,
        keepUnknown: Boolean,
    ): ExpenseOccurrenceOverride? {
        val templateId = obj.str("templateId") ?: return null
        val occurrenceDate = obj.str("occurrenceDate") ?: return null
        return ExpenseOccurrenceOverride(
            id = obj.str("id") ?: "ovr:$templateId:$occurrenceDate",
            userId = obj.str("userId") ?: "demo",
            templateId = templateId,
            occurrenceDate = occurrenceDate,
            dueDate = obj.str("dueDate"),
            sortOrder = obj.int("sortOrder"),
            status = OccurrenceStatus.fromWire(obj.str("status")) ?: OccurrenceStatus.DUE,
            name = obj.str("name"),
            amount = obj.double("amount"),
            categoryId = obj.str("categoryId"),
            paidAt = obj.str("paidAt"),
            amountPaid = obj.double("amountPaid"),
            note = obj.str("note"),
            reminderDismissedAt = obj.str("reminderDismissedAt"),
            reminderDismissedChargeDate = obj.str("reminderDismissedChargeDate"),
            updatedAt = obj.str("updatedAt"),
            statusUpdatedAt = obj.str("statusUpdatedAt"),
            extras = if (keepUnknown) unknownEntries(obj, OVERRIDE_KEYS) else EmptyJsonObject,
        )
    }

    private fun decodeRecord(
        obj: JsonObject,
        keepUnknown: Boolean,
    ): ExpenseOccurrenceRecord? {
        val id = obj.str("id") ?: return null
        val templateId = obj.str("templateId") ?: return null
        val occDate = obj.str("occurrenceDate") ?: return null
        val dueDate = obj.str("dueDate") ?: occDate
        return ExpenseOccurrenceRecord(
            id = id,
            userId = obj.str("userId") ?: "demo",
            templateId = templateId,
            occurrenceDate = occDate,
            monthId = obj.str("monthId") ?: dueDate.take(7),
            dueDate = dueDate,
            name = obj.str("name") ?: "",
            description = obj.str("description") ?: "",
            plannedAmount = obj.double("plannedAmount") ?: 0.0,
            currency = obj.str("currency") ?: "EUR",
            categoryId = obj.str("categoryId") ?: "",
            categoryName = obj.str("categoryName") ?: "General",
            status = OccurrenceStatus.fromWire(obj.str("status")) ?: OccurrenceStatus.DUE,
            sortOrder = obj.int("sortOrder") ?: 0,
            paidAt = obj.str("paidAt"),
            amountPaid = obj.double("amountPaid"),
            source = if (obj.str("source") == "native") "native" else "legacy-derived",
            createdAt = obj.str("createdAt") ?: IsoTimestamps.EPOCH,
            updatedAt = obj.str("updatedAt") ?: IsoTimestamps.EPOCH,
            extras = if (keepUnknown) unknownEntries(obj, RECORD_KEYS) else EmptyJsonObject,
        )
    }

    private fun decodeFinance(
        obj: JsonObject?,
        keepUnknown: Boolean,
    ): FinanceStore {
        if (obj == null) return FinanceStore()
        val incomeEvents =
            (obj["incomeEvents"] as? JsonArray)?.mapNotNull { el ->
                val o = el as? JsonObject ?: return@mapNotNull null
                val id = o.str("id") ?: return@mapNotNull null
                val amount = o.double("amount") ?: return@mapNotNull null
                val receivedAt = o.str("receivedAt") ?: return@mapNotNull null
                IncomeEvent(
                    id = id,
                    userId = o.str("userId") ?: "demo",
                    name = o.str("name") ?: "Ingreso extra",
                    amount = amount,
                    currency = o.str("currency") ?: "EUR",
                    receivedAt = receivedAt,
                    note = o.str("note"),
                    createdAt = o.str("createdAt") ?: IsoTimestamps.EPOCH,
                    updatedAt = o.str("updatedAt") ?: IsoTimestamps.EPOCH,
                    extras = if (keepUnknown) unknownEntries(o, INCOME_KEYS) else EmptyJsonObject,
                )
            } ?: emptyList()

        val salary =
            buildMap {
                (obj["monthlySalary"] as? JsonObject)?.forEach { (monthId, el) ->
                    val o = el as? JsonObject ?: return@forEach
                    put(
                        monthId,
                        MonthlySalarySettings(
                            amount = maxOf(o.double("amount") ?: 0.0, 0.0),
                            dayOfMonth = (o.int("dayOfMonth") ?: 28).coerceIn(1, 31),
                            updatedAt = o.str("updatedAt") ?: "$monthId-01T00:00:00.000Z",
                            onlyThisMonth = if (o.bool("onlyThisMonth") == true) true else null,
                        ),
                    )
                }
            }

        val targets =
            buildMap {
                (obj["monthlySavingsTargets"] as? JsonObject)?.forEach { (monthId, el) ->
                    when (el) {
                        is JsonPrimitive -> {
                            el.doubleOrNull?.let { put(monthId, MonthlySavingsTarget(maxOf(it, 0.0), "$monthId-01T00:00:00.000Z")) }
                        }

                        is JsonObject -> {
                            put(
                                monthId,
                                MonthlySavingsTarget(
                                    maxOf(el.double("amount") ?: 0.0, 0.0),
                                    el.str("updatedAt") ?: "$monthId-01T00:00:00.000Z",
                                ),
                            )
                        }

                        else -> {
                            Unit
                        }
                    }
                }
            }

        val contributions =
            buildMap {
                (obj["monthlySavingsContributions"] as? JsonObject)?.forEach { (monthId, el) ->
                    val o = el as? JsonObject ?: return@forEach
                    val ts = o.str("updatedAt") ?: "$monthId-01T00:00:00.000Z"
                    put(
                        monthId,
                        MonthlySavingsContribution(
                            id = o.str("id") ?: "saving:$monthId",
                            userId = o.str("userId") ?: "demo",
                            monthId = monthId,
                            amount = maxOf(o.double("amount") ?: 0.0, 0.0),
                            transferredAt = o.str("transferredAt"),
                            source = if (o.str("source") == "legacy") "legacy" else "manual",
                            createdAt = o.str("createdAt") ?: ts,
                            updatedAt = ts,
                        ),
                    )
                }
            }

        val savingsEntries =
            buildMap {
                (obj["savingsEntries"] as? JsonObject)?.forEach { (id, el) ->
                    val o = el as? JsonObject ?: return@forEach
                    val monthId = o.str("monthId") ?: return@forEach
                    val date = o.str("date") ?: return@forEach
                    val amount = o.double("amount") ?: return@forEach
                    val updatedAt = o.str("updatedAt") ?: return@forEach
                    put(
                        id,
                        SavingsEntry(
                            id = o.str("id") ?: id,
                            monthId = monthId,
                            date = date,
                            amount = amount,
                            note = o.str("note"),
                            createdAt = o.str("createdAt") ?: updatedAt,
                            updatedAt = updatedAt,
                            deletedAt = o.str("deletedAt"),
                            extras = if (keepUnknown) unknownEntries(o, SAVINGS_ENTRY_KEYS) else EmptyJsonObject,
                        ),
                    )
                }
            }

        val closures =
            buildMap {
                (obj["monthClosures"] as? JsonObject)?.forEach { (m, el) ->
                    val o = el as? JsonObject ?: return@forEach
                    val closedAt = o.str("closedAt") ?: return@forEach
                    put(m, MonthClosure(closedAt, o.str("updatedAt") ?: closedAt, o.str("reopenedAt")))
                }
            }

        val budgetCycle =
            (obj["budgetCycle"] as? JsonObject)?.let { o ->
                val anchor = BudgetCycleAnchor.fromWire(o.str("anchor")) ?: return@let null
                val updatedAt = o.str("updatedAt") ?: return@let null
                BudgetCycleSetting(anchor, updatedAt)
            }

        val balanceCheckins = decodeCheckins(obj["balanceCheckins"] as? JsonObject)
        val accountCheckins = decodeCheckins(obj["accountCheckins"] as? JsonObject)
        val balanceAccounts =
            buildMap {
                (obj["balanceAccounts"] as? JsonObject)?.forEach { (id, el) ->
                    val o = el as? JsonObject ?: return@forEach
                    val role = BalanceAccountRole.fromWire(o.str("role")) ?: return@forEach
                    val updatedAt = o.str("updatedAt") ?: return@forEach
                    put(
                        id,
                        BalanceAccount(
                            name = o.str("name") ?: "",
                            role = role,
                            order = o.int("order") ?: 0,
                            createdAt = o.str("createdAt") ?: updatedAt,
                            updatedAt = updatedAt,
                            deletedAt = o.str("deletedAt"),
                            // bankSource y cardLast4 pasan aquí como extras sin pérdida.
                            extras = if (keepUnknown) unknownEntries(o, ACCOUNT_KEYS) else EmptyJsonObject,
                        ),
                    )
                }
            }

        val extraPays =
            buildMap {
                (obj["salaryExtraPays"] as? JsonObject)?.forEach { (m, el) ->
                    val o = el as? JsonObject ?: return@forEach
                    val months = (o["months"] as? JsonArray)?.mapNotNull { it.jsonPrimitive.intOrNull } ?: emptyList()
                    put(m, SalaryExtraPaySettings(months, o.double("amount"), o.str("updatedAt") ?: "$m-01T00:00:00.000Z"))
                }
            }

        val receipts =
            buildMap {
                (obj["salaryReceipts"] as? JsonObject)?.forEach { (m, el) ->
                    val o = el as? JsonObject ?: return@forEach
                    val amount = o.double("amount") ?: return@forEach
                    val receivedOn = o.str("receivedOn") ?: return@forEach
                    put(
                        m,
                        SalaryReceipt(
                            amount,
                            receivedOn,
                            o.str("updatedAt") ?: "$m-01T00:00:00.000Z",
                            if (o.bool("undone") ==
                                true
                            ) {
                                true
                            } else {
                                null
                            },
                        ),
                    )
                }
            }

        return FinanceStore(
            incomeEvents = incomeEvents,
            monthlySalary = salary,
            monthlySavingsTargets = targets,
            monthlySavingsContributions = contributions,
            savingsEntries = savingsEntries,
            monthClosures = closures,
            budgetCycle = budgetCycle,
            balanceCheckins = balanceCheckins,
            balanceAccounts = balanceAccounts,
            accountCheckins = accountCheckins,
            salaryExtraPays = extraPays,
            salaryReceipts = receipts,
            extras = if (keepUnknown) unknownEntries(obj, FINANCE_KEYS) else EmptyJsonObject,
        )
    }

    private fun decodeCheckins(obj: JsonObject?): Map<String, BalanceCheckin> =
        buildMap {
            obj?.forEach { (key, el) ->
                val o = el as? JsonObject ?: return@forEach
                val amount = o.double("amount") ?: return@forEach
                val updatedAt = o.str("updatedAt") ?: return@forEach
                put(key, BalanceCheckin(amount, updatedAt, o.str("deletedAt")))
            }
        }

    private fun decodeDeleted(
        obj: JsonObject?,
        keepUnknown: Boolean,
    ): DeletedIds {
        if (obj == null) return DeletedIds()

        fun list(key: String) = (obj[key] as? JsonArray)?.mapNotNull { it.jsonPrimitive.contentOrNull }?.distinct() ?: emptyList()
        return DeletedIds(
            categories = list("categories"),
            templates = list("templates"),
            overrides = list("overrides"),
            incomeEvents = list("incomeEvents"),
            occurrenceRecords = list("occurrenceRecords"),
            savingsContributions = list("savingsContributions"),
            monthlySalary = list("monthlySalary"),
            extras = if (keepUnknown) unknownEntries(obj, DELETED_KEYS) else EmptyJsonObject,
        )
    }

    private fun decodePreferences(
        obj: JsonObject?,
        keepUnknown: Boolean,
    ): StorePreferences {
        if (obj == null) return StorePreferences()
        val remObj = obj["reminders"] as? JsonObject
        val reminders =
            remObj?.let {
                ReminderPreferences(
                    defaultEnabled = it.bool("defaultEnabled") ?: false,
                    defaultDaysBefore = it.int("defaultDaysBefore") ?: 3,
                    longCycleDaysBefore = it.int("longCycleDaysBefore") ?: 14,
                    onChargeDay = it.bool("onChargeDay") ?: true,
                    askIfCharged = it.bool("askIfCharged") ?: true,
                    monthClose = it.bool("monthClose") ?: false,
                    payday = it.bool("payday") ?: false,
                    pushHour = it.int("pushHour") ?: 8,
                    timeZone = it.str("timeZone") ?: "Atlantic/Canary",
                    updatedAt = it.str("updatedAt") ?: IsoTimestamps.EPOCH,
                    extras = if (keepUnknown) unknownEntries(it, REMINDER_KEYS) else EmptyJsonObject,
                )
            }
        return StorePreferences(
            themeRaw = obj.str("theme") ?: AppTheme.VICE_AFTERGLOW.id,
            language = AppLanguage.normalize(obj.str("language")),
            reminders = reminders,
            extras = if (keepUnknown) unknownEntries(obj, PREFERENCE_KEYS) else EmptyJsonObject,
        )
    }

    private fun JsonObject.str(key: String): String? {
        val el = this[key] ?: return null
        if (el is JsonNull) return null
        return (el as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
    }

    private fun JsonObject.double(key: String): Double? = (this[key] as? JsonPrimitive)?.doubleOrNull

    private fun JsonObject.int(key: String): Int? = (this[key] as? JsonPrimitive)?.intOrNull

    private fun JsonObject.bool(key: String): Boolean? = (this[key] as? JsonPrimitive)?.booleanOrNull
}
