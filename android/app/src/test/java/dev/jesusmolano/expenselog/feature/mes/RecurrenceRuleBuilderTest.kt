package dev.jesusmolano.expenselog.feature.mes

import dev.jesusmolano.expenselog.core.domain.Recurrence
import dev.jesusmolano.expenselog.core.model.CustomRecurrenceUnit
import dev.jesusmolano.expenselog.core.model.RecurrenceFrequency
import dev.jesusmolano.expenselog.core.model.RecurrenceRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RecurrenceRuleBuilderTest {
    @Test
    fun buildCoherentRule_clearsForeignFields() {
        val monthly = buildCoherentRecurrenceRule(
            frequency = RecurrenceFrequency.MONTHLY,
            annualMonth = 5,
            customInterval = 3,
            customUnit = CustomRecurrenceUnit.WEEK,
            existingRrule = "FREQ=MONTHLY;INTERVAL=2",
        )
        assertEquals(RecurrenceFrequency.MONTHLY, monthly.frequency)
        assertNull(monthly.annualMonth)
        assertNull(monthly.interval)
        assertNull(monthly.unit)
        assertNull(monthly.rrule)

        val quarterly = buildCoherentRecurrenceRule(RecurrenceFrequency.QUARTERLY, 3, 2, CustomRecurrenceUnit.DAY, "FREQ=YEARLY")
        assertEquals(RecurrenceRule(frequency = RecurrenceFrequency.QUARTERLY), quarterly)

        val once = buildCoherentRecurrenceRule(RecurrenceFrequency.ONCE, 9, 4, CustomRecurrenceUnit.YEAR, "FREQ=WEEKLY")
        assertEquals(RecurrenceRule(frequency = RecurrenceFrequency.ONCE), once)
    }

    @Test
    fun buildCoherentRule_yearlyClampsMonthAndDropsCustom() {
        val low = buildCoherentRecurrenceRule(RecurrenceFrequency.YEARLY, 0, 2, CustomRecurrenceUnit.WEEK, "FREQ=DAILY")
        assertEquals(RecurrenceRule(frequency = RecurrenceFrequency.YEARLY, annualMonth = 1), low)

        val high = buildCoherentRecurrenceRule(RecurrenceFrequency.YEARLY, 18, null, null)
        assertEquals(RecurrenceRule(frequency = RecurrenceFrequency.YEARLY, annualMonth = 12), high)

        val nullMonth = buildCoherentRecurrenceRule(RecurrenceFrequency.YEARLY, null, 3, CustomRecurrenceUnit.MONTH)
        assertEquals(RecurrenceRule(frequency = RecurrenceFrequency.YEARLY, annualMonth = 1), nullMonth)
    }

    @Test
    fun buildCoherentRule_customDefaultsAndClamps() {
        val defaults = buildCoherentRecurrenceRule(RecurrenceFrequency.CUSTOM, 7, null, null, "FREQ=DAILY")
        assertEquals(
            RecurrenceRule(
                frequency = RecurrenceFrequency.CUSTOM,
                interval = 2,
                unit = CustomRecurrenceUnit.MONTH,
            ),
            defaults,
        )

        val clamped = buildCoherentRecurrenceRule(RecurrenceFrequency.CUSTOM, 4, 0, CustomRecurrenceUnit.WEEK)
        assertEquals(1, clamped.interval)
        assertEquals(CustomRecurrenceUnit.WEEK, clamped.unit)
        assertNull(clamped.annualMonth)
        assertNull(clamped.rrule)

        val neg = buildCoherentRecurrenceRule(RecurrenceFrequency.CUSTOM, null, -3, CustomRecurrenceUnit.DAY)
        assertEquals(1, neg.interval)
    }

    @Test
    fun buildCoherentRule_rrulePreservesOnlyRrule() {
        val rule = buildCoherentRecurrenceRule(
            frequency = RecurrenceFrequency.RRULE,
            annualMonth = 2,
            customInterval = 5,
            customUnit = CustomRecurrenceUnit.DAY,
            existingRrule = "FREQ=MONTHLY;BYMONTHDAY=15",
        )
        assertEquals(RecurrenceRule(frequency = RecurrenceFrequency.RRULE, rrule = "FREQ=MONTHLY;BYMONTHDAY=15"), rule)
    }

    @Test
    fun recurrenceLabel_formatsAllSupportedSpanishLabels() {
        assertEquals("Mensual", Recurrence.recurrenceLabel(RecurrenceRule(RecurrenceFrequency.MONTHLY)))
        assertEquals("Trimestral", Recurrence.recurrenceLabel(RecurrenceRule(RecurrenceFrequency.QUARTERLY)))
        assertEquals("Anual", Recurrence.recurrenceLabel(RecurrenceRule(RecurrenceFrequency.YEARLY, annualMonth = 3)))
        assertEquals("Puntual", Recurrence.recurrenceLabel(RecurrenceRule(RecurrenceFrequency.ONCE)))
        assertEquals(
            "Bimestral",
            Recurrence.recurrenceLabel(RecurrenceRule(RecurrenceFrequency.CUSTOM, interval = 2, unit = CustomRecurrenceUnit.MONTH)),
        )
        assertEquals(
            "Quincenal",
            Recurrence.recurrenceLabel(RecurrenceRule(RecurrenceFrequency.CUSTOM, interval = 2, unit = CustomRecurrenceUnit.WEEK)),
        )
        assertEquals(
            "Cada 6 semanas",
            Recurrence.recurrenceLabel(RecurrenceRule(RecurrenceFrequency.CUSTOM, interval = 6, unit = CustomRecurrenceUnit.WEEK)),
        )
        assertEquals(
            "Cada 2 años",
            Recurrence.recurrenceLabel(RecurrenceRule(RecurrenceFrequency.CUSTOM, interval = 2, unit = CustomRecurrenceUnit.YEAR)),
        )
    }
}
