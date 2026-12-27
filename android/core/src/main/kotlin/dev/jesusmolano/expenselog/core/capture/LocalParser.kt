package dev.jesusmolano.expenselog.core.capture

import dev.jesusmolano.expenselog.core.domain.Calendar
import dev.jesusmolano.expenselog.core.model.CustomRecurrenceUnit
import dev.jesusmolano.expenselog.core.model.RecurrenceFrequency
import dev.jesusmolano.expenselog.core.util.MoneyMath
import dev.jesusmolano.expenselog.core.util.TextFold

data class LocalCaptureResult(
    val drafts: List<CapturedDraft>,
    val commands: List<CaptureCommand>,
)

object LocalParser {
    private val months =
        listOf(
            1 to listOf("enero", "january", "jan"),
            2 to listOf("febrero", "february", "feb"),
            3 to listOf("marzo", "march", "mar"),
            4 to listOf("abril", "april", "apr"),
            5 to listOf("mayo", "may"),
            6 to listOf("junio", "june", "jun"),
            7 to listOf("julio", "july", "jul"),
            8 to listOf("agosto", "august", "aug"),
            9 to listOf("septiembre", "setiembre", "september", "sep", "sept"),
            10 to listOf("octubre", "october", "oct"),
            11 to listOf("noviembre", "november", "nov"),
            12 to listOf("diciembre", "december", "dec"),
        )

    private data class FrequencySpec(
        val regex: Regex,
        val frequency: RecurrenceFrequency,
        val interval: Int? = null,
        val unit: CustomRecurrenceUnit? = null,
    )

    private val frequencies =
        listOf(
            FrequencySpec(Regex("\\b(puntual|unico|una vez|solo una vez|one[- ]?time|once)\\b"), RecurrenceFrequency.ONCE),
            FrequencySpec(
                Regex("\\b(quincenal|cada (dos|2) semanas|biweekly|every (two|2) weeks)\\b"),
                RecurrenceFrequency.CUSTOM,
                2,
                CustomRecurrenceUnit.WEEK,
            ),
            FrequencySpec(
                Regex("\\b(semanal|cada semana|a la semana|weekly|every week|per week|a week)\\b"),
                RecurrenceFrequency.CUSTOM,
                1,
                CustomRecurrenceUnit.WEEK,
            ),
            FrequencySpec(
                Regex("\\b(bimestral|cada (dos|2) meses|bimonthly|every (two|2) months)\\b"),
                RecurrenceFrequency.CUSTOM,
                2,
                CustomRecurrenceUnit.MONTH,
            ),
            FrequencySpec(
                Regex("\\b(trimestral|cada (tres|3) meses|quarterly|every (three|3) months)\\b"),
                RecurrenceFrequency.QUARTERLY,
            ),
            FrequencySpec(
                Regex("\\b(semestral|cada (seis|6) meses|every (six|6) months)\\b"),
                RecurrenceFrequency.CUSTOM,
                6,
                CustomRecurrenceUnit.MONTH,
            ),
            FrequencySpec(
                Regex("\\b(anual|anualmente|al ano|cada ano|por ano|yearly|annual|annually|per year|a year|every year)\\b"),
                RecurrenceFrequency.YEARLY,
            ),
            FrequencySpec(
                Regex("\\b(mensual|mensualmente|al mes|cada mes|por mes|monthly|per month|a month|every month)\\b"),
                RecurrenceFrequency.MONTHLY,
            ),
        )

    private val customPattern =
        Regex("\\b(?:cada|every)\\s+(\\d{1,2})\\s+(dias?|semanas?|meses|mes|anos?|days?|weeks?|months?|years?)\\b")

    private val dayPatterns =
        listOf(
            Regex("\\b(\\d{1,2})/(\\d{1,2})(?:/\\d{2,4})?\\b"),
            Regex("\\b(?:el\\s+)?dia\\s+(\\d{1,2})\\b"),
            Regex("\\bon the\\s+(\\d{1,2})(?:st|nd|rd|th)?\\b"),
            Regex("\\b(\\d{1,2})(?:st|nd|rd|th)\\b"),
            Regex("\\bel\\s+(\\d{1,2})\\b(?![.,]\\d|\\s*€|\\s*(?:eur|euros?)\\b)"),
        )

    private val fillerWords =
        setOf(
            "de",
            "del",
            "el",
            "la",
            "los",
            "las",
            "al",
            "a",
            "en",
            "y",
            "cada",
            "por",
            "euros",
            "euro",
            "eur",
            "unos",
            "unas",
            "sobre",
            "the",
            "on",
            "of",
            "per",
            "every",
            "and",
            "for",
            "about",
            "around",
            "mes",
            "ano",
            "dia",
            "in",
            "at",
        )

    private val commandFillers =
        fillerWords +
            setOf(
                "marca",
                "marcar",
                "marcame",
                "marque",
                "marcalo",
                "marcala",
                "mark",
                "pagado",
                "pagada",
                "pagados",
                "pagadas",
                "pague",
                "paid",
                "he",
                "hemos",
                "ya",
                "salta",
                "saltar",
                "saltate",
                "saltame",
                "saltalo",
                "saltala",
                "omite",
                "omitir",
                "omitelo",
                "omitela",
                "quita",
                "quitar",
                "quitalo",
                "quitala",
                "skip",
                "mueve",
                "mover",
                "muevelo",
                "muevela",
                "aplaza",
                "aplazar",
                "retrasa",
                "retrasar",
                "adelanta",
                "adelantar",
                "move",
                "postpone",
                "reschedule",
                "cambia",
                "cambiar",
                "pasa",
                "pasar",
                "change",
                "como",
                "as",
                "este",
                "esta",
                "mes",
                "month",
                "this",
                "next",
                "proximo",
                "que",
                "viene",
                "no",
                "to",
                "it",
                "para",
                "hasta",
                "i",
                "we",
                "have",
            )

    private val notAmountPatterns =
        listOf(
            Regex("\\b(?:a las|at)\\s+\\d{1,2}(?:[:.]\\d{2})?(?:\\s*(?:h|am|pm)\\b)?"),
            Regex("\\b\\d{1,2}:\\d{2}\\b"),
            Regex("\\b\\d{1,2}\\s*(?:h|am|pm)\\b"),
            Regex("\\b\\d{1,2}/\\d{1,2}(?:/\\d{2,4})?\\b"),
        )
    private val yearPattern = Regex("\\b(?:19|20)\\d{2}\\b")

    private val intentPatterns =
        listOf(
            CaptureIntent.PAY to
                Regex(
                    "^(?:marca|marcar|marcame|marque|marcalo|marcala|mark)\\b|\\bpagad[oa]s?\\b|\\b(?:he|hemos|ya)\\s+pagado\\b|\\bya\\s+pague\\b|^pague\\b|\\bpaid\\b",
                ),
            CaptureIntent.SKIP to
                Regex(
                    "^(?:salta|saltar|saltate|saltame|saltalo|saltala|omite|omitir|omitelo|omitela|quita|quitar|quitalo|quitala|skip)\\b|\\beste mes no\\b",
                ),
            CaptureIntent.MOVE to
                Regex("^(?:mueve|mover|muevelo|muevela|aplaza|aplazar|retrasa|retrasar|adelanta|adelantar|move|postpone|reschedule)\\b"),
        )
    private val softMovePattern = Regex("^(?:cambia|cambiar|pasa|pasar|change)\\b")

    private val moveTargetPatterns =
        listOf(
            Regex("\\b(\\d{1,2})/(\\d{1,2})(?:/\\d{2,4})?\\b"),
            Regex("\\b(?:al|a|para el|hasta el)\\s+(?:dia\\s+)?(\\d{1,2})\\b(?![.,]\\d)"),
            Regex("\\b(?:el\\s+)?dia\\s+(\\d{1,2})\\b"),
            Regex("\\bto\\s+(?:the\\s+)?(\\d{1,2})(?:st|nd|rd|th)?\\b"),
            Regex("\\bel\\s+(\\d{1,2})\\b(?![.,]\\d|\\s*€)"),
        )
    private val nextMonthPattern = Regex("\\b(?:el\\s+)?mes\\s+que\\s+viene\\b|\\b(?:el\\s+)?proximo\\s+mes\\b|\\bnext\\s+month\\b")
    private val thisMonthPattern = Regex("\\b(?:este|esta)\\s+mes\\b|\\bthis\\s+month\\b")
    private val splitPattern = Regex("(\\n|;|\\s+(?:y|and)\\s+)", RegexOption.IGNORE_CASE)

    private fun unitFor(token: String): CustomRecurrenceUnit =
        when {
            token.startsWith("dia") || token.startsWith("day") -> CustomRecurrenceUnit.DAY
            token.startsWith("semana") || token.startsWith("week") -> CustomRecurrenceUnit.WEEK
            token.startsWith("ano") || token.startsWith("year") -> CustomRecurrenceUnit.YEAR
            else -> CustomRecurrenceUnit.MONTH
        }

    private data class FrequencyResult(
        val frequency: RecurrenceFrequency? = null,
        val interval: Int? = null,
        val unit: CustomRecurrenceUnit? = null,
        val match: String? = null,
    )

    private fun detectFrequency(text: String): FrequencyResult {
        customPattern.find(text)?.let { match ->
            return FrequencyResult(
                RecurrenceFrequency.CUSTOM,
                match.groupValues[1].toInt(),
                unitFor(match.groupValues[2]),
                match.value,
            )
        }
        for (spec in frequencies) {
            spec.regex.find(text)?.let { match ->
                return FrequencyResult(spec.frequency, spec.interval, spec.unit, match.value)
            }
        }
        return FrequencyResult()
    }

    private fun detectMonth(text: String): Pair<Int, String>? {
        for ((month, names) in months) {
            val found =
                names.firstOrNull { candidate ->
                    Regex("\\b(?:en|de|in)\\s+$candidate\\b|\\b$candidate\\b").containsMatchIn(text)
                } ?: continue
            val isSafe = found.length > 3 || Regex("\\b(?:en|de|in)\\s+$found\\b").containsMatchIn(text)
            if (isSafe) return month to found
        }
        return null
    }

    private data class AmountResult(
        val amount: Double? = null,
        val match: String? = null,
        val guessed: Boolean = false,
    )

    private fun detectAmount(text: String): AmountResult {
        val candidates =
            listOf(
                Regex("(\\d[\\d.,]*)\\s*(?:€|eur\\b|euros?\\b)"),
                Regex("€\\s*(\\d[\\d.,]*)"),
                Regex("\\b(\\d{1,3}(?:[.,]\\d{3})*[.,]\\d{1,2}|\\d+[.,]\\d{1,2})\\b"),
            )
        for (pattern in candidates) {
            val match = pattern.find(text) ?: continue
            val amount = MoneyMath.parseMoneyInput(match.groupValues[1].trimEnd('.', ','))
            if (amount != null) return AmountResult(amount, match.value, false)
        }
        var plain = notAmountPatterns.fold(text) { acc, pattern -> pattern.replace(acc, " ") }
        val withoutYears = yearPattern.replace(plain, " ")
        if (Regex("\\d").containsMatchIn(withoutYears)) plain = withoutYears
        val numbers = Regex("\\b\\d[\\d.,]*\\b").findAll(plain).toList()
        val last = numbers.lastOrNull() ?: return AmountResult()
        val amount = MoneyMath.parseMoneyInput(last.value) ?: return AmountResult()
        return AmountResult(amount, last.value, numbers.size > 1)
    }

    private data class DayResult(
        val day: Int? = null,
        val month: Int? = null,
        val match: String? = null,
    )

    private fun detectDay(text: String): DayResult {
        for (pattern in dayPatterns) {
            val match = pattern.find(text) ?: continue
            val day = match.groupValues.getOrNull(1)?.toIntOrNull() ?: continue
            val month =
                match.groupValues
                    .getOrNull(2)
                    ?.takeIf { it.isNotEmpty() }
                    ?.toIntOrNull()
            if (day in 1..31 && (month == null || month in 1..12)) {
                return DayResult(day, month, match.value)
            }
        }
        return DayResult()
    }

    private fun cleanName(
        original: String,
        folded: String,
        removed: List<String?>,
        fillers: Set<String> = fillerWords,
    ): String? {
        var remaining = folded
        for (part in removed) {
            if (part != null) remaining = remaining.replaceFirst(part, " ")
        }
        val kept =
            remaining
                .split(Regex("[^\\p{L}\\p{N}]+"))
                .filter { it.isNotEmpty() && it !in fillers && !Regex("^\\d+$").matches(it) }
                .toSet()

        val nameWords = mutableListOf<String>()
        val connectors = mutableListOf<String>()
        val tokens =
            original
                .split(Regex("\\s+"))
                .map { it.trimStart('(', '"', '\'', '¿', '¡').trimEnd('.', ',', ';', ':', '€', ')', '"', '\'', '!', '?') }
                .filter { it.isNotEmpty() }
        for (word in tokens) {
            val core = TextFold.wordsOf(TextFold.fold(word))
            val kind =
                when {
                    core.isNotEmpty() && core.all { it in fillers } -> "filler"
                    core.any { it in kept } -> "name"
                    else -> "other"
                }
            when {
                kind == "name" -> {
                    nameWords.addAll(connectors)
                    nameWords.add(word)
                    connectors.clear()
                }

                kind == "filler" && nameWords.isNotEmpty() -> {
                    connectors.add(word)
                }

                else -> {
                    connectors.clear()
                }
            }
        }
        val joined = nameWords.take(6).joinToString(" ")
        return joined.takeIf { it.isNotEmpty() }?.replaceFirstChar { it.titlecase() }
    }

    private fun detectMoveTarget(
        folded: String,
        today: String,
    ): Triple<Int?, String?, String?> {
        for (pattern in moveTargetPatterns) {
            val match = pattern.find(folded) ?: continue
            val day = match.groupValues.getOrNull(1)?.toIntOrNull() ?: continue
            if (day !in 1..31) continue
            val monthRaw =
                match.groupValues
                    .getOrNull(2)
                    ?.takeIf { it.isNotEmpty() }
                    ?.toIntOrNull()
            if (monthRaw == null) return Triple(day, null, match.value)
            if (monthRaw !in 1..12) continue
            val year = today.take(4).toInt()
            val mm = monthRaw.toString().padStart(2, '0')
            val thisYear = "$year-$mm"
            val monthId = if (thisYear >= today.take(7)) thisYear else "${year + 1}-$mm"
            val date = Calendar.normalizeDateOnly("$monthId-${day.toString().padStart(2, '0')}")
            return Triple(null, date, match.value)
        }
        return Triple(null, null, null)
    }

    fun detectCommandIntent(folded: String): CaptureIntent? {
        val text = folded.trim()
        for ((intent, pattern) in intentPatterns) {
            if (pattern.containsMatchIn(text)) return intent
        }
        if (softMovePattern.containsMatchIn(text) && detectMoveTarget(text, "2000-01-01").third != null) {
            return CaptureIntent.MOVE
        }
        return null
    }

    private fun splitExpenses(text: String): List<String> {
        val matches = splitPattern.findAll(text).toList()
        val pieces = mutableListOf<String>()
        val seps = mutableListOf<String>()
        var cursor = 0
        for (match in matches) {
            pieces += text.substring(cursor, match.range.first)
            seps += match.value
            cursor = match.range.last + 1
        }
        pieces += text.substring(cursor)

        val segments = mutableListOf<String>()
        var pending = ""
        for (index in pieces.indices) {
            val part = pending + pieces[index]
            val separator = seps.getOrElse(index) { "" }
            val hasDigit = Regex("\\d").containsMatchIn(pieces[index])
            val isCmd = detectCommandIntent(TextFold.fold(pieces[index])) != null
            if (hasDigit || isCmd || index == pieces.lastIndex) {
                val trimmed = part.trim()
                if (trimmed.isNotEmpty()) segments += trimmed
                pending = ""
            } else {
                pending = part + if (Regex("^\\s+(?:y|and)\\s+$", RegexOption.IGNORE_CASE).matches(separator)) separator else " "
            }
        }
        return segments.ifEmpty { listOf(text.trim()) }
    }

    private fun looksLikeNewExpense(folded: String): Boolean =
        detectFrequency(folded).frequency != null || dayPatterns.any { it.containsMatchIn(folded) }

    private fun parseSegment(segment: String): CapturedExpenseItem {
        val folded = TextFold.fold(segment)
        val day = detectDay(folded)
        val withoutDay = if (day.match != null) folded.replaceFirst(day.match, " ") else folded
        val frequency = detectFrequency(withoutDay)
        val withoutFrequency = if (frequency.match != null) withoutDay.replaceFirst(frequency.match, " ") else withoutDay
        val month = detectMonth(withoutFrequency)
        val amount = detectAmount(withoutFrequency)
        val annualMonth = month?.first ?: day.month
        val name = cleanName(segment, folded, listOf(day.match, frequency.match, month?.second, amount.match))
        return CapturedExpenseItem(
            name = name,
            amount = amount.amount,
            amountGuessed = amount.guessed,
            categoryName = ExpenseCapture.detectCategoryFromText(segment),
            frequency = frequency.frequency,
            interval = frequency.interval,
            unit = frequency.unit,
            dueDay = day.day,
            annualMonth = annualMonth,
            startDate = null,
            description = segment.trim(),
        )
    }

    private fun parseCommandSegment(
        segment: String,
        intent: CaptureIntent,
        today: String,
    ): CaptureCommand? {
        val folded = TextFold.fold(segment)
        val (targetDay, targetDate, targetMatch) =
            if (intent == CaptureIntent.MOVE) detectMoveTarget(folded, today) else Triple(null, null, null)
        var rest = if (targetMatch != null) folded.replaceFirst(targetMatch, " ") else folded
        val nextMatch = nextMonthPattern.find(rest)
        val relativeMatch = nextMatch ?: thisMonthPattern.find(rest)
        if (relativeMatch != null) rest = rest.replaceFirst(relativeMatch.value, " ")
        val isNextMonth = nextMatch != null
        val month = if (isNextMonth) null else detectMonth(rest)
        val amount =
            if (intent == CaptureIntent.PAY) {
                detectAmount(if (month != null) rest.replaceFirst(month.second, " ") else rest)
            } else {
                null
            }
        val name =
            cleanName(
                segment,
                folded,
                listOf(targetMatch, relativeMatch?.value, month?.second, amount?.match),
                commandFillers,
            )
        return CaptureCommands.normalize(
            intent = intent,
            name = name,
            amount = amount?.amount,
            dueDay = targetDay,
            startDate = targetDate,
            annualMonth = if (isNextMonth) (today.substring(5, 7).toInt() % 12) + 1 else month?.first,
        )
    }

    fun parse(
        input: String,
        today: String = Calendar.todayString(),
        categories: List<String> = emptyList(),
    ): LocalCaptureResult {
        val text = input.trim()
        if (text.isEmpty()) return LocalCaptureResult(emptyList(), emptyList())
        val drafts = mutableListOf<CapturedDraft>()
        val commands = mutableListOf<CaptureCommand>()
        var previousIntent: CaptureIntent? = null
        for (segment in splitExpenses(text).take(10)) {
            val folded = TextFold.fold(segment)
            val intent = detectCommandIntent(folded) ?: previousIntent?.takeIf { !looksLikeNewExpense(folded) }
            val command = intent?.let { parseCommandSegment(segment, it, today) }
            if (command != null) {
                commands += command
                previousIntent = command.intent
                continue
            }
            previousIntent = null
            drafts += ExpenseCapture.normalizeCapturedExpense(parseSegment(segment), today, categories)
        }
        return LocalCaptureResult(drafts, commands)
    }
}
