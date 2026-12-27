package dev.jesusmolano.expenselog.core.domain

import dev.jesusmolano.expenselog.core.model.AppLanguage
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

object Calendar {
    const val APP_TIME_ZONE = "Atlantic/Canary"
    const val DEFAULT_CURRENCY = "EUR"

    private val DATE_ONLY_PATTERN =
        Regex("^(\\d{4})-(\\d{2})-(\\d{2})(?:[T ][\\d:.]+(?:Z|[+-]\\d{2}:?\\d{2})?)?$")

    private val ES_LOCALE: Locale = Locale.forLanguageTag("es-ES")
    private val EN_LOCALE: Locale = Locale.US

    private val ES_WEEKDAY_DAY = DateTimeFormatter.ofPattern("EEEE d", ES_LOCALE)
    private val EN_WEEKDAY_DAY = DateTimeFormatter.ofPattern("EEEE d", EN_LOCALE)
    private val ES_WEEKDAY_DAY_MONTH = DateTimeFormatter.ofPattern("EEEE d MMM", ES_LOCALE)
    private val EN_WEEKDAY_DAY_MONTH = DateTimeFormatter.ofPattern("EEEE d MMM", EN_LOCALE)
    private val ES_DAY_MONTH = DateTimeFormatter.ofPattern("d MMM", ES_LOCALE)
    private val EN_DAY_MONTH = DateTimeFormatter.ofPattern("d MMM", EN_LOCALE)

    fun toDateOnly(date: LocalDate): String = date.toString()

    fun todayDate(zoneId: ZoneId = ZoneId.systemDefault()): LocalDate = LocalDate.now(zoneId)

    fun todayString(zoneId: ZoneId = ZoneId.systemDefault()): String = toDateOnly(todayDate(zoneId))

    fun parseDate(date: String): LocalDate = LocalDate.parse(date.trim().take(10))

    fun parseDateOrNull(date: String?): LocalDate? = normalizeDateOnly(date)?.let { runCatching { LocalDate.parse(it) }.getOrNull() }

    fun isValidDateOnly(value: String?): Boolean = value != null && normalizeDateOnly(value) == value

    fun normalizeDateOnly(value: String?): String? {
        if (value == null) return null
        val match = DATE_ONLY_PATTERN.matchEntire(value.trim()) ?: return null
        val year = match.groupValues[1].toIntOrNull() ?: return null
        val month = match.groupValues[2].toIntOrNull() ?: return null
        val day = match.groupValues[3].toIntOrNull() ?: return null
        if (month < 1 || month > 12 || day < 1 || day > 31) return null
        val lastDay = YearMonth.of(year, month).lengthOfMonth()
        return LocalDate.of(year, month, day.coerceAtMost(lastDay)).toString()
    }

    fun buildDateWithDay(
        baseDate: LocalDate,
        dueDay: Int,
    ): LocalDate {
        val lastDay = baseDate.lengthOfMonth()
        return LocalDate.of(baseDate.year, baseDate.monthValue, dueDay.coerceIn(1, lastDay))
    }

    fun buildDateWithDay(
        year: Int,
        month: Int,
        dueDay: Int,
    ): LocalDate {
        val lastDay = YearMonth.of(year, month).lengthOfMonth()
        return LocalDate.of(year, month, dueDay.coerceIn(1, lastDay))
    }

    fun daysBetween(
        from: String,
        to: String,
    ): Int = ChronoUnit.DAYS.between(parseDate(from), parseDate(to)).toInt()

    fun isValidTimeZone(value: String?): Boolean {
        if (value.isNullOrBlank()) return false
        return runCatching { ZoneId.of(value) }.isSuccess
    }

    fun zonedDateParts(
        instant: Instant,
        timeZone: String,
    ): Pair<String, Int> {
        val zone = if (isValidTimeZone(timeZone)) ZoneId.of(timeZone) else ZoneId.of(APP_TIME_ZONE)
        val zdt = instant.atZone(zone)
        return zdt.toLocalDate().toString() to zdt.hour
    }

    fun formatWeekdayDay(
        date: String,
        language: AppLanguage = AppLanguage.ES,
    ): String {
        val parsed = parseDateOrNull(date) ?: return date
        val fmt = if (language == AppLanguage.EN) EN_WEEKDAY_DAY else ES_WEEKDAY_DAY
        return parsed.format(fmt).replace(".", "")
    }

    fun formatWeekdayDayMonth(
        date: String,
        language: AppLanguage = AppLanguage.ES,
    ): String {
        val parsed = parseDateOrNull(date) ?: return date
        val fmt = if (language == AppLanguage.EN) EN_WEEKDAY_DAY_MONTH else ES_WEEKDAY_DAY_MONTH
        return parsed.format(fmt).replace(".", "")
    }

    fun formatShortDate(
        date: String,
        language: AppLanguage = AppLanguage.ES,
    ): String {
        val parsed = parseDateOrNull(date) ?: return date
        val fmt = if (language == AppLanguage.EN) EN_DAY_MONTH else ES_DAY_MONTH
        return parsed.format(fmt).replace(".", "")
    }

    data class ChargeEstimate(
        val date: String,
        val label: String,
    )

    fun estimateChargeDate(
        dueDate: String,
        language: AppLanguage = AppLanguage.ES,
    ): ChargeEstimate {
        val chargeDate = Holidays.nextBankBusinessDay(dueDate)
        if (chargeDate != dueDate) {
            val prefix = if (language == AppLanguage.EN) "estimated" else "estimado"
            return ChargeEstimate(chargeDate, "$prefix ${formatWeekdayDay(chargeDate, language)}")
        }
        val prefix = if (language == AppLanguage.EN) "charges" else "cobro"
        return ChargeEstimate(dueDate, "$prefix ${formatWeekdayDay(dueDate, language)}")
    }
}
