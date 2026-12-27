package dev.jesusmolano.expenselog.ui.components

import dev.jesusmolano.expenselog.core.domain.BudgetCycle
import dev.jesusmolano.expenselog.core.domain.TimelineSectionKind
import dev.jesusmolano.expenselog.core.model.ExpenseOccurrence
import dev.jesusmolano.expenselog.core.model.ExpenseTemplate
import dev.jesusmolano.expenselog.core.model.OccurrenceStatus
import dev.jesusmolano.expenselog.core.model.RecurrenceFrequency
import dev.jesusmolano.expenselog.core.model.RecurrenceRule
import dev.jesusmolano.expenselog.feature.mes.MesFilter
import dev.jesusmolano.expenselog.feature.mes.buildMesSettlingSections
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SwipePhysicsTest {
    private val threshold = 84f
    private val maxOverdrag = 36f
    private val rightCap = 10f

    @Test
    fun tracksOneToOneBeforeThreshold() {
        assertEquals(0f, SwipePhysics.applySwipeResistance(0f, threshold, maxOverdrag, rightCap), 0.001f)
        assertEquals(-42f, SwipePhysics.applySwipeResistance(-42f, threshold, maxOverdrag, rightCap), 0.001f)
        assertEquals(-threshold, SwipePhysics.applySwipeResistance(-threshold, threshold, maxOverdrag, rightCap), 0.001f)
    }

    @Test
    fun appliesContinuousAsymptoticOverdragBeyondThreshold() {
        val justPast = SwipePhysics.applySwipeResistance(-threshold - 1f, threshold, maxOverdrag, rightCap)
        val mediumPast = SwipePhysics.applySwipeResistance(-threshold - 40f, threshold, maxOverdrag, rightCap)
        val farPast = SwipePhysics.applySwipeResistance(-threshold - 500f, threshold, maxOverdrag, rightCap)

        assertTrue("No abrupt jump past threshold: $justPast", justPast < -threshold && justPast > -threshold - 1.5f)
        assertTrue("Strictly monotonic overdrag", mediumPast < justPast && farPast < mediumPast)
        assertTrue("Bounded asymptotic limit", farPast > -(threshold + maxOverdrag))
    }

    @Test
    fun dampsRightSwipeGently() {
        val smallRight = SwipePhysics.applySwipeResistance(15f, threshold, maxOverdrag, rightCap)
        val bigRight = SwipePhysics.applySwipeResistance(300f, threshold, maxOverdrag, rightCap)

        assertTrue(smallRight > 0f && smallRight < rightCap)
        assertTrue(bigRight > smallRight && bigRight < rightCap)
    }

    @Test
    fun armingUsesHysteresisAndCommitRespectsDensityScaledVelocity() {
        assertFalse(SwipePhysics.updateArmedState(currentArmed = false, visualOffset = -threshold * 0.9f, thresholdPx = threshold))
        assertTrue(SwipePhysics.updateArmedState(currentArmed = false, visualOffset = -threshold, thresholdPx = threshold))
        assertTrue(SwipePhysics.updateArmedState(currentArmed = true, visualOffset = -threshold * 0.86f, thresholdPx = threshold))
        assertFalse(SwipePhysics.updateArmedState(currentArmed = true, visualOffset = -threshold * 0.80f, thresholdPx = threshold))

        val commitVel = 320f * 3.5f
        val cancelVel = 240f * 3.5f
        assertTrue(
            SwipePhysics.shouldCommitSwipe(
                visualOffset = -threshold,
                thresholdPx = threshold,
                velocityPxPerSec = 0f,
                armed = true,
                commitVelocityPxPerSec = commitVel,
                cancelVelocityPxPerSec = cancelVel,
            ),
        )
        assertFalse(
            SwipePhysics.shouldCommitSwipe(
                visualOffset = -threshold,
                thresholdPx = threshold,
                velocityPxPerSec = cancelVel + 50f,
                armed = true,
                commitVelocityPxPerSec = commitVel,
                cancelVelocityPxPerSec = cancelVel,
            ),
        )
        assertFalse(
            "Slow flick on high-DPI screen must not commit before threshold",
            SwipePhysics.shouldCommitSwipe(
                visualOffset = -threshold * 0.6f,
                thresholdPx = threshold,
                velocityPxPerSec = -850f,
                armed = false,
                commitVelocityPxPerSec = commitVel,
                cancelVelocityPxPerSec = cancelVel,
            ),
        )
        assertTrue(
            SwipePhysics.shouldCommitSwipe(
                visualOffset = -threshold * 0.6f,
                thresholdPx = threshold,
                velocityPxPerSec = -(commitVel + 50f),
                armed = false,
                commitVelocityPxPerSec = commitVel,
                cancelVelocityPxPerSec = cancelVel,
            ),
        )
    }

    @Test
    fun undoSwipeRequiresMatchingDirection() {
        val velThreshold = 1000f
        assertTrue(UndoSwipePhysics.shouldDismiss(offsetPx = 95f, thresholdPx = 88f, velocityPxPerSec = 0f, velocityThresholdPxPerSec = velThreshold))
        assertFalse(
            "Dragging right then flicking left must cancel dismiss",
            UndoSwipePhysics.shouldDismiss(offsetPx = 95f, thresholdPx = 88f, velocityPxPerSec = -1100f, velocityThresholdPxPerSec = velThreshold),
        )
        assertFalse(
            "Dragging left then flicking right must cancel dismiss",
            UndoSwipePhysics.shouldDismiss(offsetPx = -95f, thresholdPx = 88f, velocityPxPerSec = 1100f, velocityThresholdPxPerSec = velThreshold),
        )
        assertTrue(
            "Short drag flicked in same direction dismisses",
            UndoSwipePhysics.shouldDismiss(offsetPx = 30f, thresholdPx = 88f, velocityPxPerSec = 1200f, velocityThresholdPxPerSec = velThreshold),
        )
        assertFalse(
            "Short drag flicked in opposite direction does not dismiss",
            UndoSwipePhysics.shouldDismiss(offsetPx = 30f, thresholdPx = 88f, velocityPxPerSec = -1200f, velocityThresholdPxPerSec = velThreshold),
        )
        assertEquals(1f, UndoSwipePhysics.exitSign(40f, -200f), 0.001f)
        assertEquals(-1f, UndoSwipePhysics.exitSign(-40f, 200f), 0.001f)
        assertEquals(-1f, UndoSwipePhysics.exitSign(0f, -1200f), 0.001f)
    }

    @Test
    fun segmentedControlProjectsAndClampsTargetIndex() {
        assertEquals(0, SegmentedPhysics.resolveTargetIndex(offsetPx = 20f, velocityPxPerSec = 0f, segmentWidthPx = 100f, count = 3))
        assertEquals(1, SegmentedPhysics.resolveTargetIndex(offsetPx = 20f, velocityPxPerSec = 900f, segmentWidthPx = 100f, count = 3))
        assertEquals(0, SegmentedPhysics.resolveTargetIndex(offsetPx = 10f, velocityPxPerSec = -2500f, segmentWidthPx = 100f, count = 3))
        assertEquals(2, SegmentedPhysics.resolveTargetIndex(offsetPx = 190f, velocityPxPerSec = 2500f, segmentWidthPx = 100f, count = 3))
        assertEquals(0, SegmentedPhysics.resolveTargetIndex(offsetPx = 50f, velocityPxPerSec = 0f, segmentWidthPx = 100f, count = 1))
    }

    @Test
    fun releaseVelocityDampsAtResistanceCapsAndZeroesOutwardEdgeFlicks() {
        val maxLaunch = 1200f
        val linearVel = SwipePhysics.effectiveVisualVelocity(
            rawDelta = -40f,
            velocityPxPerSec = -700f,
            thresholdPx = threshold,
            maxOverdragPx = maxOverdrag,
            rightCapPx = rightCap,
            maxLaunchVelocityPx = maxLaunch,
        )
        assertEquals(-700f, linearVel, 0.001f)

        val rightCapVel = SwipePhysics.effectiveVisualVelocity(
            rawDelta = 80f,
            velocityPxPerSec = 1000f,
            thresholdPx = threshold,
            maxOverdragPx = maxOverdrag,
            rightCapPx = rightCap,
            maxLaunchVelocityPx = maxLaunch,
        )
        assertTrue("Right cap release velocity must be sharply damped: $rightCapVel", rightCapVel > 0f && rightCapVel < 40f)

        val overdragVel = SwipePhysics.effectiveVisualVelocity(
            rawDelta = -(threshold + 120f),
            velocityPxPerSec = -1000f,
            thresholdPx = threshold,
            maxOverdragPx = maxOverdrag,
            rightCapPx = rightCap,
            maxLaunchVelocityPx = maxLaunch,
        )
        assertTrue("Deep overdrag velocity must be damped: $overdragVel", overdragVel < 0f && overdragVel > -120f)

        val capped = SwipePhysics.effectiveVisualVelocity(
            rawDelta = -40f,
            velocityPxPerSec = -5000f,
            thresholdPx = threshold,
            maxOverdragPx = maxOverdrag,
            rightCapPx = rightCap,
            maxLaunchVelocityPx = maxLaunch,
        )
        assertEquals(-maxLaunch, capped, 0.001f)

        // Inverse recapture matches applySwipeResistance across positive, linear, and overdrag regions.
        for (visual in listOf(6f, 0f, -40f, -threshold, -(threshold + 20f))) {
            val raw = SwipePhysics.invertSwipeResistance(visual, threshold, maxOverdrag, rightCap)
            val roundTrip = SwipePhysics.applySwipeResistance(raw, threshold, maxOverdrag, rightCap)
            assertEquals("Round-trip mismatch for $visual", visual, roundTrip, 0.01f)
        }

        // SegmentedControl zeroes outward flicks at both edges and keeps inward flicks.
        assertEquals(0f, SegmentedPhysics.effectiveReleaseVelocity(0f, -900f, 200f, 1500f), 0.001f)
        assertEquals(0f, SegmentedPhysics.effectiveReleaseVelocity(200f, 900f, 200f, 1500f), 0.001f)
        assertEquals(900f, SegmentedPhysics.effectiveReleaseVelocity(0f, 900f, 200f, 1500f), 0.001f)
        assertEquals(-900f, SegmentedPhysics.effectiveReleaseVelocity(200f, -900f, 200f, 1500f), 0.001f)
    }

    @Test
    fun mesSettlingKeepsPaidCarryOverInCarryOverSectionAndExcludesFromPaidFilter() {
        val carryOverTpl = ExpenseTemplate(
            id = "tpl-old",
            userId = "user-1",
            name = "Internet",
            description = "",
            amount = 35.0,
            categoryId = "cat-1",
            startDate = "2026-01-01",
            dueDay = 20,
            recurrence = RecurrenceRule(RecurrenceFrequency.MONTHLY),
            createdAt = "2026-01-01T00:00:00Z",
            updatedAt = "2026-01-01T00:00:00Z",
        )
        val paidCarryOver = ExpenseOccurrence(
            id = "occ-old",
            template = carryOverTpl,
            occurrenceDate = "2026-02-20",
            dueDate = "2026-02-20",
            estimatedChargeDate = "2026-02-20",
            estimatedChargeLabel = "20 feb",
            status = OccurrenceStatus.PAID,
            sortOrder = 0,
        )
        val dueCurrent = ExpenseOccurrence(
            id = "occ-cur",
            template = carryOverTpl,
            occurrenceDate = "2026-03-10",
            dueDate = "2026-03-10",
            estimatedChargeDate = "2026-03-10",
            estimatedChargeLabel = "10 mar",
            status = OccurrenceStatus.DUE,
            sortOrder = 0,
        )

        val (pendingItems, pendingSections) = buildMesSettlingSections(
            filter = MesFilter.PENDING,
            carryOver = listOf(paidCarryOver),
            monthOccs = listOf(dueCurrent),
            settlingPriorStatus = mapOf("occ-old" to OccurrenceStatus.DUE),
            today = "2026-03-05",
            monthId = "2026-03",
            cycle = BudgetCycle.Calendar,
        )
        assertEquals(listOf("occ-old", "occ-cur"), pendingItems.map { it.id })
        val carrySection = pendingSections.firstOrNull { it.kind == TimelineSectionKind.CARRY_OVER }
        assertTrue("Settling carry-over must remain in CARRY_OVER", carrySection != null && carrySection.items.any { it.id == "occ-old" })

        val (paidItems, _) = buildMesSettlingSections(
            filter = MesFilter.PAID,
            carryOver = listOf(paidCarryOver),
            monthOccs = listOf(dueCurrent),
            settlingPriorStatus = emptyMap(),
            today = "2026-03-05",
            monthId = "2026-03",
            cycle = BudgetCycle.Calendar,
        )
        assertTrue("PAID filter must only show monthOccs, not carry-over paid today", paidItems.isEmpty())
    }
}
