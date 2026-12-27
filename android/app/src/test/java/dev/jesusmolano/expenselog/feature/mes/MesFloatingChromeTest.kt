package dev.jesusmolano.expenselog.feature.mes

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MesFloatingChromeTest {
    private val hideThreshold = 32f
    private val showThreshold = 14f

    @Test
    fun staysVisibleOnZeroDeltaAndAtTop() {
        val initial = FloatingChromeState()
        assertEquals(initial, reduceFloatingChrome(initial, 0f, atTop = false, hideThreshold, showThreshold))

        val hidden = FloatingChromeState(visible = false, accumulatedDeltaPx = 20f)
        val resetAtTop = reduceFloatingChrome(hidden, 50f, atTop = true, hideThreshold, showThreshold)
        assertTrue(resetAtTop.visible)
        assertEquals(0f, resetAtTop.accumulatedDeltaPx, 0.001f)
    }

    @Test
    fun hidesOnlyAfterExceedingDownThreshold() {
        var state = FloatingChromeState()
        state = reduceFloatingChrome(state, 18f, atTop = false, hideThreshold, showThreshold)
        assertTrue(state.visible)
        assertEquals(18f, state.accumulatedDeltaPx, 0.001f)

        state = reduceFloatingChrome(state, 14f, atTop = false, hideThreshold, showThreshold)
        assertFalse(state.visible)
        assertEquals(0f, state.accumulatedDeltaPx, 0.001f)
    }

    @Test
    fun showsQuicklyWhenScrollingUp() {
        var state = FloatingChromeState(visible = false)
        state = reduceFloatingChrome(state, -8f, atTop = false, hideThreshold, showThreshold)
        assertFalse(state.visible)

        state = reduceFloatingChrome(state, -6f, atTop = false, hideThreshold, showThreshold)
        assertTrue(state.visible)
        assertEquals(0f, state.accumulatedDeltaPx, 0.001f)
    }

    @Test
    fun resetsAccumulatorOnDirectionChange() {
        var state = FloatingChromeState(visible = true)
        state = reduceFloatingChrome(state, 24f, atTop = false, hideThreshold, showThreshold)
        assertEquals(24f, state.accumulatedDeltaPx, 0.001f)

        state = reduceFloatingChrome(state, -10f, atTop = false, hideThreshold, showThreshold)
        assertTrue(state.visible)
        assertEquals(-10f, state.accumulatedDeltaPx, 0.001f)

        state = reduceFloatingChrome(state, 20f, atTop = false, hideThreshold, showThreshold)
        assertTrue(state.visible)
        assertEquals(20f, state.accumulatedDeltaPx, 0.001f)
    }

    @Test
    fun showHelperAlwaysRestoresVisibilityAndClearsDelta() {
        val hidden = FloatingChromeState(visible = false, accumulatedDeltaPx = -12f)
        assertEquals(FloatingChromeState(visible = true, accumulatedDeltaPx = 0f), hidden.show())
    }
}
