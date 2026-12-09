package com.claudeauto.actiondeck

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class JobsTest {
    private val min = 60_000L
    private val t0 = 1_000_000_000_000L
    private val fakeClock: (Long) -> String = { "T+" + (it - t0) / min }
    private val oldMill = CalEvent(1, "Old Mill", t0 + 60 * min, t0 + 100 * min, "412 Oak St")
    private val dock = CalEvent(2, "Dock run", t0 + 180 * min, t0 + 200 * min)
    private val pickup = CalEvent(3, "Pickup Prep", t0 + 120 * min, t0 + 170 * min, "Head Start")

    @Test fun pickupEventIsNotAJob() {
        assertEquals(listOf(oldMill, dock), Jobs.jobsOnly(listOf(dock, pickup, oldMill)))
    }

    @Test fun factFollowsTheJobThroughTheDay() {
        val jobs = listOf(oldMill)
        assertEquals(Fact("Old Mill · T+60", "Starts in 47 min", Signal.NEUTRAL), Jobs.fact(jobs, t0 + 13 * min, fakeClock))
        assertEquals("Shooting now", Jobs.fact(jobs, t0 + 70 * min, fakeClock)!!.text)
        assertEquals("Done T+100", Jobs.fact(jobs, t0 + 120 * min, fakeClock)!!.text)
        assertNull(Jobs.fact(emptyList(), t0, fakeClock))
    }

    @Test fun onMyWayTargetsTheNextJobThenTheCurrentOne() {
        val jobs = listOf(oldMill, dock)
        assertEquals(oldMill, Jobs.dispatchTarget(jobs, t0))
        assertEquals(dock, Jobs.dispatchTarget(jobs, t0 + 70 * min))
        assertEquals(dock, Jobs.dispatchTarget(jobs, t0 + 190 * min))
        assertNull(Jobs.dispatchTarget(jobs, t0 + 300 * min))
    }

    @Test fun findsUsPhoneNumbersInNotes() {
        assertEquals("5551234567", Jobs.findPhone("Client: Corey (555) 123-4567"))
        assertEquals("5551234567", Jobs.findPhone("", "call +1 555.123.4567 on arrival"))
        assertNull(Jobs.findPhone("Invoice 2026120612345, gate code 1234"))
    }

    @Test fun contactWording() {
        assertEquals("Heading to the dock", JobContact("Bronwyn", null, toBronwyn = true).message)
        assertEquals("On my way", JobContact("Corey Robbins", "5551234567").message)
        assertEquals("the client", JobContact(null, "5551234567").displayName)
        assertTrue(!JobContact("Corey", null).hasContact)
    }

    @Test fun briefingIsShortAndSaysWhatOnMyWayWillDo() {
        val items = BriefingScript.items(listOf(oldMill, dock), t0, JobContact("Corey Robbins", "5551234567"),
            notesToday = 2, fmt = fakeClock)
        assertEquals(5, items.size)
        assertEquals("2 jobs left today.", items[0])
        assertEquals("Next is Old Mill at T+60, at 412 Oak St.", items[1])
        assertEquals("Then Dock run at T+180.", items[2])
        assertEquals("On My Way will text Corey Robbins.", items[3])
        assertEquals("No jobs on the calendar today.", BriefingScript.items(emptyList(), t0, null, 0, fakeClock).single())
    }

    @Test fun briefingTracksAreNamedAndDropEmptyOnes() {
        val tracks = BriefingScript.tracks(listOf(oldMill, dock), t0, JobContact("Corey Robbins", "5551234567"),
            notesToday = 0, fmt = fakeClock)
        assertEquals(listOf("Next Job", "Today"), tracks.map { it.first })
        assertTrue(tracks[0].second.startsWith("Next is Old Mill at T+60, at 412 Oak St."))
        assertTrue(tracks.all { it.first.split(" ").size <= 2 })
        val empty = BriefingScript.tracks(emptyList(), t0, null, notesToday = 1, fmt = fakeClock)
        assertEquals(listOf("Today", "Voice Notes"), empty.map { it.first })
    }
}
