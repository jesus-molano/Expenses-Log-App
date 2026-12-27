package dev.jesusmolano.expenselog.core

import org.junit.Assert.assertEquals
import org.junit.Test

class CoreSmokeTest {
    @Test
    fun versionIsDefined() {
        assertEquals("0.1.0", CoreVersion.VALUE)
    }
}
