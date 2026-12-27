package dev.jesusmolano.expenselog.core.util

import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/**
 * Formateador ISO-8601 con milisegundos fijos idéntico a `Date.prototype.toISOString()` de JS.
 * Nunca usar `Instant.toString()`: omite `.000` y rompe la comparación lexicográfica del merge.
 */
object IsoTimestamps {
    private val JS_ISO: DateTimeFormatter =
        DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'").withZone(ZoneOffset.UTC)

    fun format(instant: Instant): String = JS_ISO.format(instant)

    fun formatMillis(epochMillis: Long): String = JS_ISO.format(Instant.ofEpochMilli(epochMillis))

    fun now(): String = format(Instant.now())

    fun parseOrNull(value: String?): Instant? {
        if (value.isNullOrBlank()) return null
        return runCatching { Instant.parse(value.trim()) }.getOrNull()
    }

    fun isValid(value: String?): Boolean = parseOrNull(value) != null

    fun after(
        previous: String?,
        now: Instant = Instant.now(),
    ): String {
        val prevMillis = parseOrNull(previous)?.toEpochMilli()
        val targetMillis = if (prevMillis == null) now.toEpochMilli() else maxOf(now.toEpochMilli(), prevMillis + 1L)
        return formatMillis(targetMillis)
    }

    const val EPOCH: String = "1970-01-01T00:00:00.000Z"
}
