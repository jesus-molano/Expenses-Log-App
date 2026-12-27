package dev.jesusmolano.expenselog.core.capture

import dev.jesusmolano.expenselog.core.domain.Calendar
import dev.jesusmolano.expenselog.core.domain.Categories
import dev.jesusmolano.expenselog.core.model.CustomRecurrenceUnit
import dev.jesusmolano.expenselog.core.model.DraftExpense
import dev.jesusmolano.expenselog.core.model.RecurrenceFrequency
import dev.jesusmolano.expenselog.core.model.RecurrenceRule
import dev.jesusmolano.expenselog.core.util.MoneyMath
import dev.jesusmolano.expenselog.core.util.TextFold
import java.time.LocalDate

enum class CaptureIntent(
    val wire: String,
) {
    CREATE("create"),
    PAY("pay"),
    SKIP("skip"),
    MOVE("move"),
}

enum class CaptureField { AMOUNT, DUE_DAY, START_DATE, CATEGORY_NAME, FREQUENCY }

data class CapturedExpenseItem(
    val name: String? = null,
    val amount: Double? = null,
    val categoryName: String? = null,
    val frequency: RecurrenceFrequency? = null,
    val interval: Int? = null,
    val unit: CustomRecurrenceUnit? = null,
    val dueDay: Int? = null,
    val annualMonth: Int? = null,
    val startDate: String? = null,
    val description: String? = null,
    val amountGuessed: Boolean = false,
    val intent: CaptureIntent? = null,
)

data class CapturedDraft(
    val draft: DraftExpense,
    val missingFields: List<CaptureField>,
    val inferredFields: List<CaptureField>,
)

object ExpenseCapture {
    const val CAPTURE_TEXT_MAX_LENGTH = 2000

    private val categoryAliases =
        listOf(
            "Casa" to listOf("casa", "hogar", "home", "house", "housing", "rent", "alquiler", "hipoteca", "mortgage"),
            "Alimentacion" to listOf("alimentacion", "comida", "food", "groceries", "supermercado", "supermarket"),
            "Servicios" to listOf("servicios", "suministros", "utilities", "services", "internet", "telefono", "phone"),
            "Suscripciones" to listOf("suscripcion", "suscripciones", "subscription", "subscriptions", "streaming"),
            "Vehiculo" to listOf("vehiculo", "coche", "car", "vehicle", "moto"),
            "Transporte" to listOf("transporte", "transport", "transit"),
            "Salud" to listOf("salud", "health", "medico", "medical"),
            "Deporte" to listOf("deporte", "sport", "sports", "gym", "gimnasio", "fitness"),
            "Deudas" to listOf("deudas", "deuda", "debt", "loan", "prestamo", "credito"),
            "Ahorro" to listOf("ahorro", "savings", "saving"),
            "Ocio" to listOf("ocio", "leisure", "entertainment", "entretenimiento"),
            "Educacion/Trabajo" to listOf("educacion", "trabajo", "education", "work", "formacion"),
            "Mascotas" to listOf("mascotas", "mascota", "pets", "pet"),
            "Personal" to listOf("personal"),
            "General" to listOf("general", "otros", "other", "misc"),
        )

    private val categoryHints =
        listOf(
            "Casa" to listOf("alquiler", "hipoteca", "comunidad", "luz", "agua", "gas", "rent"),
            "Alimentacion" to listOf("compra", "supermercado", "mercadona", "lidl", "carrefour", "comida"),
            "Suscripciones" to listOf("netflix", "spotify", "icloud", "prime", "hbo", "max", "disney", "youtube", "chatgpt"),
            "Vehiculo" to listOf("gasolina", "parking", "seguro coche", "seguro del coche", "itv", "taller", "coche"),
            "Transporte" to listOf("bono", "abono", "bus", "metro", "tranvia", "taxi", "renfe"),
            "Deporte" to listOf("gym", "gimnasio", "crossfit", "padel", "piscina"),
            "Salud" to listOf("seguro medico", "farmacia", "dentista", "medico", "sanitas", "adeslas"),
            "Servicios" to listOf("internet", "movil", "telefono", "fibra", "vodafone", "movistar", "orange"),
            "Mascotas" to listOf("gato", "perro", "veterinario", "mascota", "pienso"),
            "Educacion/Trabajo" to listOf("curso", "software", "formacion", "academia", "universidad"),
            "Deudas" to listOf("prestamo", "tarjeta", "financiacion", "cuota"),
        )

    fun detectCategoryFromText(text: String): String? {
        val folded = TextFold.fold(text)
        return categoryHints.firstOrNull { (_, hints) -> hints.any { TextFold.hasWord(folded, it) } }?.first
    }

    fun matchCategoryName(
        name: String?,
        categories: List<String>,
    ): String? {
        if (name == null) return null
        val folded = TextFold.fold(name)
        val known = categories + Categories.PRESETS.map { it.name }
        known.firstOrNull { TextFold.fold(it) == folded }?.let { return it }
        return categoryAliases.firstOrNull { (_, aliases) -> folded in aliases }?.first
    }

    private fun recurrenceFor(item: CapturedExpenseItem): Pair<RecurrenceRule, Boolean> {
        val frequency = item.frequency ?: return RecurrenceRule(RecurrenceFrequency.MONTHLY) to true
        if (frequency != RecurrenceFrequency.CUSTOM) return RecurrenceRule(frequency) to false

        val interval = maxOf(MoneyMath.jsRound((item.interval ?: 1).toDouble()).toInt(), 1)
        val unit = item.unit ?: CustomRecurrenceUnit.MONTH
        return when {
            unit == CustomRecurrenceUnit.MONTH && interval == 1 -> {
                RecurrenceRule(RecurrenceFrequency.MONTHLY) to false
            }

            unit == CustomRecurrenceUnit.MONTH && interval == 3 -> {
                RecurrenceRule(RecurrenceFrequency.QUARTERLY) to false
            }

            (unit == CustomRecurrenceUnit.MONTH && interval == 12) || (unit == CustomRecurrenceUnit.YEAR && interval == 1) -> {
                RecurrenceRule(RecurrenceFrequency.YEARLY) to false
            }

            else -> {
                RecurrenceRule(RecurrenceFrequency.CUSTOM, interval = interval, unit = unit) to false
            }
        }
    }

    private fun nextDateInMonth(
        today: String,
        month: Int,
        day: Int,
    ): String {
        val year = today.take(4).toInt()
        val thisYear = Calendar.buildDateWithDay(year, month, day).toString()
        return if (thisYear >= today) thisYear else Calendar.buildDateWithDay(year + 1, month, day).toString()
    }

    fun normalizeCapturedExpense(
        item: CapturedExpenseItem,
        today: String,
        categories: List<String> = emptyList(),
    ): CapturedDraft {
        val missing = mutableListOf<CaptureField>()
        val inferred = LinkedHashSet<CaptureField>()
        val todayDate = LocalDate.parse(today)

        val name =
            item.name
                ?.trim()
                ?.take(80)
                ?.ifEmpty { null } ?: "Nuevo gasto"
        val amount =
            if (item.amount != null && item.amount.isFinite() && item.amount > 0.0) {
                MoneyMath.roundCents(item.amount)
            } else {
                0.0
            }
        if (amount == 0.0) missing += CaptureField.AMOUNT
        if (amount > 0.0 && item.amountGuessed) inferred += CaptureField.AMOUNT

        val (baseRule, frequencyInferred) = recurrenceFor(item)
        if (frequencyInferred) inferred += CaptureField.FREQUENCY

        val explicitStart = Calendar.normalizeDateOnly(item.startDate)
        val explicitDay = item.dueDay?.takeIf { it in 1..31 }
        val mentionedMonth = item.annualMonth?.takeIf { it in 1..12 }
        val anchoredToStart =
            baseRule.frequency == RecurrenceFrequency.ONCE ||
                (
                    baseRule.frequency == RecurrenceFrequency.CUSTOM &&
                        (baseRule.unit == CustomRecurrenceUnit.DAY || baseRule.unit == CustomRecurrenceUnit.WEEK)
                )

        val startDate: String
        val dueDay: Int
        if (anchoredToStart) {
            startDate =
                when {
                    explicitStart != null -> {
                        explicitStart
                    }

                    mentionedMonth != null -> {
                        if (explicitDay == null) inferred += CaptureField.START_DATE
                        nextDateInMonth(today, mentionedMonth, explicitDay ?: 1)
                    }

                    explicitDay != null -> {
                        Calendar.buildDateWithDay(todayDate, explicitDay).toString()
                    }

                    else -> {
                        inferred += CaptureField.START_DATE
                        today
                    }
                }
            dueDay = startDate.takeLast(2).toInt()
        } else {
            startDate = explicitStart ?: "${today.take(7)}-01"
            dueDay = explicitDay ?: explicitStart?.takeLast(2)?.toInt() ?: todayDate.dayOfMonth
            if (explicitDay == null && explicitStart == null) inferred += CaptureField.DUE_DAY
        }

        val rule =
            if (baseRule.frequency == RecurrenceFrequency.YEARLY) {
                val annualMonth = mentionedMonth ?: explicitStart?.substring(5, 7)?.toIntOrNull()
                if (annualMonth != null) {
                    baseRule.copy(annualMonth = annualMonth)
                } else {
                    inferred += CaptureField.START_DATE
                    baseRule.copy(annualMonth = todayDate.monthValue)
                }
            } else {
                baseRule
            }

        val matchedCategory = matchCategoryName(item.categoryName, categories)
        val categoryName =
            matchedCategory
                ?: detectCategoryFromText("$name ${item.description.orEmpty()}")
                ?: "General"
        if (matchedCategory == null) inferred += CaptureField.CATEGORY_NAME

        return CapturedDraft(
            draft =
                DraftExpense(
                    name = name,
                    description =
                        item.description
                            ?.trim()
                            ?.take(240)
                            .orEmpty(),
                    amount = amount,
                    categoryName = categoryName,
                    startDate = startDate,
                    dueDay = dueDay,
                    recurrence = rule,
                ),
            missingFields = missing,
            inferredFields = inferred.toList(),
        )
    }
}
