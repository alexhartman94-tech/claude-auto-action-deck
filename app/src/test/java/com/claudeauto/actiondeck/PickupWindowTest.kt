package com.claudeauto.actiondeck

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

class PickupWindowTest {

    // Dec 7, 2026 is a Monday; Dec 5 is a Saturday.
    private fun mon(h: Int, m: Int, s: Int = 0) = LocalDateTime.of(2026, 12, 7, h, m, s)

    @Test fun weekendHasNoPickup() {
        assertEquals(PickupWindow.Phase.NO_PICKUP_TODAY, PickupWindow.phase(LocalDateTime.of(2026, 12, 5, 15, 10)))
        assertEquals(PickupWindow.Phase.NO_PICKUP_TODAY, PickupWindow.phase(LocalDateTime.of(2026, 12, 6, 15, 10)))
    }

    @Test fun weekdayPhasesFollowTheWindowEdges() {
        assertEquals(PickupWindow.Phase.BEFORE, PickupWindow.phase(mon(14, 59, 59)))
        assertEquals(PickupWindow.Phase.OPEN, PickupWindow.phase(mon(15, 0)))
        assertEquals(PickupWindow.Phase.OPEN, PickupWindow.phase(mon(15, 29, 59)))
        assertEquals(PickupWindow.Phase.CLOSED, PickupWindow.phase(mon(15, 30)))
        assertTrue(PickupWindow.isOpen(mon(15, 15)))
        assertFalse(PickupWindow.isOpen(mon(16, 0)))
    }

    @Test fun countdownRoundsUpSoItNeverShowsZeroEarly() {
        assertEquals("1 min", PickupWindow.countdownText(mon(14, 59, 30)))
        assertEquals("18 min", PickupWindow.countdownText(mon(14, 42)))
        assertEquals("2 h 5 min", PickupWindow.countdownText(mon(12, 55)))
        assertEquals("1 h 0 min", PickupWindow.countdownText(mon(14, 0)))
    }
}
