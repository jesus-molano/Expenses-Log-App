package dev.jesusmolano.expenselog.core.domain

import java.time.DayOfWeek
import java.time.LocalDate
import java.util.concurrent.ConcurrentHashMap

enum class BankHolidayKind { NATIONAL, EASTER, TARGET }

enum class BankHolidayKey(
    val wire: String,
) {
    NEW_YEAR("newYear"),
    EPIPHANY("epiphany"),
    HOLY_THURSDAY("holyThursday"),
    GOOD_FRIDAY("goodFriday"),
    EASTER_MONDAY("easterMonday"),
    LABOUR_DAY("labourDay"),
    ASSUMPTION("assumption"),
    NATIONAL_DAY("nationalDay"),
    ALL_SAINTS("allSaints"),
    CONSTITUTION("constitution"),
    IMMACULATE_CONCEPTION("immaculateConception"),
    CHRISTMAS("christmas"),
    BOXING_DAY("boxingDay"),
}

data class BankHoliday(
    val date: String,
    val key: BankHolidayKey,
    val kind: BankHolidayKind,
)

object Holidays {
    const val MAX_CHARGE_DELAY_DAYS = 5

    private data class FixedHoliday(
        val month: Int,
        val day: Int,
        val key: BankHolidayKey,
        val kind: BankHolidayKind,
    )

    private val fixedHolidays =
        listOf(
            FixedHoliday(1, 1, BankHolidayKey.NEW_YEAR, BankHolidayKind.NATIONAL),
            FixedHoliday(1, 6, BankHolidayKey.EPIPHANY, BankHolidayKind.NATIONAL),
            FixedHoliday(5, 1, BankHolidayKey.LABOUR_DAY, BankHolidayKind.NATIONAL),
            FixedHoliday(8, 15, BankHolidayKey.ASSUMPTION, BankHolidayKind.NATIONAL),
            FixedHoliday(10, 12, BankHolidayKey.NATIONAL_DAY, BankHolidayKind.NATIONAL),
            FixedHoliday(11, 1, BankHolidayKey.ALL_SAINTS, BankHolidayKind.NATIONAL),
            FixedHoliday(12, 6, BankHolidayKey.CONSTITUTION, BankHolidayKind.NATIONAL),
            FixedHoliday(12, 8, BankHolidayKey.IMMACULATE_CONCEPTION, BankHolidayKind.NATIONAL),
            FixedHoliday(12, 25, BankHolidayKey.CHRISTMAS, BankHolidayKind.NATIONAL),
            FixedHoliday(12, 26, BankHolidayKey.BOXING_DAY, BankHolidayKind.TARGET),
        )

    private val easterOffsets =
        listOf(
            Triple(-3L, BankHolidayKey.HOLY_THURSDAY, BankHolidayKind.EASTER),
            Triple(-2L, BankHolidayKey.GOOD_FRIDAY, BankHolidayKind.NATIONAL),
            Triple(1L, BankHolidayKey.EASTER_MONDAY, BankHolidayKind.TARGET),
        )

    private val cache = ConcurrentHashMap<Int, List<BankHoliday>>()

    /** Domingo de Pascua gregoriano (algoritmo anónimo Meeus/Jones/Butcher). */
    fun easterSunday(year: Int): String {
        val a = year % 19
        val b = year / 100
        val c = year % 100
        val d = b / 4
        val e = b % 4
        val f = (b + 8) / 25
        val g = (b - f + 1) / 3
        val h = (19 * a + b - d - g + 15) % 30
        val i = c / 4
        val k = c % 4
        val l = (32 + 2 * e + 2 * i - h - k) % 7
        val m = (a + 11 * h + 22 * l) / 451
        val month = (h + l - 7 * m + 114) / 31
        val day = ((h + l - 7 * m + 114) % 31) + 1
        return LocalDate.of(year, month, day).toString()
    }

    fun spanishBankHolidays(year: Int): List<BankHoliday> =
        cache.getOrPut(year) {
            val easter = LocalDate.parse(easterSunday(year))
            val fixed =
                fixedHolidays.map {
                    BankHoliday(LocalDate.of(year, it.month, it.day).toString(), it.key, it.kind)
                }
            val movable =
                easterOffsets.map { (offset, key, kind) ->
                    BankHoliday(easter.plusDays(offset).toString(), key, kind)
                }
            (fixed + movable).sortedBy { it.date }
        }

    fun bankHolidayOn(date: String): BankHoliday? {
        val year = date.take(4).toIntOrNull() ?: return null
        return spanishBankHolidays(year).firstOrNull { it.date == date }
    }

    fun isBankBusinessDay(date: String): Boolean {
        val parsed = Calendar.parseDateOrNull(date) ?: return false
        if (parsed.dayOfWeek == DayOfWeek.SATURDAY || parsed.dayOfWeek == DayOfWeek.SUNDAY) return false
        return bankHolidayOn(date) == null
    }

    fun nextBankBusinessDay(date: String): String {
        var current = date
        repeat(10) {
            if (isBankBusinessDay(current)) return current
            val parsed = Calendar.parseDateOrNull(current) ?: return current
            current = parsed.plusDays(1).toString()
        }
        return current
    }
}
