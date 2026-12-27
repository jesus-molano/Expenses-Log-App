package dev.jesusmolano.expenselog.core.util

import kotlin.math.floor

/**
 * Redondeo equivalente a `Math.round` de JavaScript (`floor(x + 0.5)`), nunca al par como
 * `kotlin.math.round`, para mantener paridad exacta en importes monetarios.
 */
object MoneyMath {
    fun jsRound(value: Double): Double = if (!value.isFinite()) value else floor(value + 0.5)

    fun roundCents(value: Double): Double = if (!value.isFinite()) value else floor(value * 100.0 + 0.5) / 100.0

    fun roundTenths(value: Double): Double = if (!value.isFinite()) value else floor(value * 10.0 + 0.5) / 10.0

    fun parseMoneyInput(value: String): Double? {
        var clean = value.trim().replace(Regex("[\\s\\u00A0€]"), "")
        if (Regex("^[.,]\\d+$").matches(clean)) clean = "0$clean"
        if (clean.isEmpty() || !Regex("^\\d[\\d.,]*$").matches(clean)) return null

        val normalized = normalizeSeparators(clean)?.removeSuffix(".") ?: return null
        if (!Regex("^\\d+(\\.\\d+)?$").matches(normalized)) return null

        val amount = normalized.toDoubleOrNull() ?: return null
        return if (amount.isFinite()) roundCents(amount) else null
    }

    fun parseSignedMoneyInput(value: String): Double? {
        val match = Regex("^\\s*([-−])?\\s*(.*)$").find(value) ?: return null
        val amount = parseMoneyInput(match.groupValues[2]) ?: return null
        return if (match.groupValues[1].isNotEmpty() && amount != 0.0) -amount else amount
    }

    fun isValidMoneyInput(
        value: String,
        allowZero: Boolean = false,
        allowNegative: Boolean = false,
    ): Boolean {
        if (allowNegative) return parseSignedMoneyInput(value) != null
        val amount = parseMoneyInput(value) ?: return false
        return if (allowZero) amount >= 0.0 else amount > 0.0
    }

    fun formatInput(
        value: Double,
        english: Boolean = false,
    ): String {
        val rounded = roundCents(value)
        val longVal = rounded.toLong()
        val raw =
            if (rounded == longVal.toDouble()) {
                longVal.toString()
            } else {
                String.format(java.util.Locale.US, "%.2f", rounded).trimEnd('0').trimEnd('.')
            }
        return if (english) raw else raw.replace('.', ',')
    }

    fun formatEur(
        amount: Double,
        signed: Boolean = false,
    ): String {
        val symbols =
            java.text.DecimalFormatSymbols(java.util.Locale.forLanguageTag("es-ES")).apply {
                decimalSeparator = ','
                groupingSeparator = '.'
                minusSign = '−'
            }
        val formatter = java.text.DecimalFormat("#,##0.00", symbols)
        val abs = kotlin.math.abs(roundCents(amount))
        val prefix =
            when {
                roundCents(amount) < 0.0 -> "−"
                signed && roundCents(amount) > 0.0 -> "+"
                else -> ""
            }
        return "$prefix${formatter.format(abs)}\u00A0€"
    }

    private fun normalizeSeparators(value: String): String? {
        val lastComma = value.lastIndexOf(',')
        val lastDot = value.lastIndexOf('.')

        if (lastComma >= 0 && lastDot >= 0) {
            val decimal = if (lastComma > lastDot) ',' else '.'
            val grouping = if (decimal == ',') '.' else ','
            val parts = value.split(decimal)
            if (parts.size != 2 || !isGroupedInteger(parts[0], grouping)) return null
            return "${parts[0].replace(grouping.toString(), "")}.${parts[1]}"
        }

        val separator =
            when {
                lastComma >= 0 -> ','
                lastDot >= 0 -> '.'
                else -> return value
            }
        val parts = value.split(separator)
        if (parts.size > 2) {
            return if (isGroupedInteger(value, separator)) parts.joinToString("") else null
        }
        if (parts[1].length == 3 && isGroupedInteger(value, separator)) {
            return parts.joinToString("")
        }
        return "${parts[0]}.${parts[1]}"
    }

    private fun isGroupedInteger(
        value: String,
        separator: Char,
    ): Boolean {
        if (!value.contains(separator)) return Regex("^\\d+$").matches(value)
        val groups = value.split(separator)
        return Regex("^[1-9]\\d{0,2}$").matches(groups.first()) &&
            groups.drop(1).all { Regex("^\\d{3}$").matches(it) }
    }
}
