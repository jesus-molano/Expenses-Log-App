package dev.jesusmolano.expenselog

import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.jesusmolano.expenselog.core.capture.CaptureIntent
import dev.jesusmolano.expenselog.core.capture.LocalParser
import dev.jesusmolano.expenselog.core.model.RecurrenceFrequency
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Verifica el motor regex ICU real de Android sobre frases en español e inglés.
 */
@RunWith(AndroidJUnit4::class)
class AndroidRuntimeParserTest {
    private val today = "2026-10-15"

    @Test
    fun parsesSpanishAndEnglishDraftsOnAndroidIcu() {
        val es = LocalParser.parse("Luz 62,40€ el día 14 mensual", today)
        assertEquals(1, es.drafts.size)
        assertEquals(62.40, es.drafts.first().draft.amount, 0.001)
        assertEquals(RecurrenceFrequency.MONTHLY, es.drafts.first().draft.recurrence.frequency)

        val en = LocalParser.parse("Netflix 12.99 every month day 5", today)
        assertEquals(1, en.drafts.size)
        assertEquals(12.99, en.drafts.first().draft.amount, 0.001)
        assertEquals(RecurrenceFrequency.MONTHLY, en.drafts.first().draft.recurrence.frequency)
    }

    @Test
    fun parsesSpanishAndEnglishCommandsOnAndroidIcu() {
        val esCmd = LocalParser.parse("Pagué la luz 65 euros", today)
        assertTrue(esCmd.commands.isNotEmpty())
        assertEquals(CaptureIntent.PAY, esCmd.commands.first().intent)
        assertEquals(65.0, esCmd.commands.first().amount!!, 0.001)

        val enCmd = LocalParser.parse("Move gym to day 20", today)
        assertTrue(enCmd.commands.isNotEmpty())
        assertEquals(CaptureIntent.MOVE, enCmd.commands.first().intent)
    }
}
