package com.claudeauto.actiondeck

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class MediaCatalogTest {
    private val zone = ZoneId.of("America/Chicago")
    private fun at(h: Int, m: Int) = LocalDateTime.of(2026, 12, 8, h, m).atZone(zone).toInstant().toEpochMilli()

    @Test fun titlesAndLengthsReadAtAGlance() {
        val n = VoiceNote(at(15, 42), 45, "content://x/1")
        assertEquals("3:42 PM · 0:45", MediaCatalog.noteSubtitle(n, zone))
        assertEquals("0:45", MediaCatalog.lengthText(45))
        assertEquals("5:00", MediaCatalog.lengthText(300))
    }

    @Test fun idsRoundTrip() {
        val n = VoiceNote(1234L, 3, "u")
        assertEquals(1234L, MediaCatalog.noteSavedAt(MediaCatalog.noteId(n)))
        assertNull(MediaCatalog.noteSavedAt(MediaCatalog.BRIEFING))
        assertNull(MediaCatalog.noteSavedAt("note:abc"))
    }

    @Test fun briefingSubtitleAndWavLength() {
        assertEquals("1 of 3 · 0:18", MediaCatalog.briefingTrackSubtitle(0, 3, 18))
        assertEquals(30, MediaCatalog.aboutSeconds(2))
        val header = ByteArray(44)
        val rate = 32000 // 16 kHz mono 16-bit
        for (i in 0..3) header[28 + i] = ((rate shr (8 * i)) and 0xFF).toByte()
        assertEquals(10, MediaCatalog.wavSeconds(header, 44L + rate * 10))
        assertEquals(0, MediaCatalog.wavSeconds(ByteArray(10), 1000))
    }

    @Test fun newestTwentyFirst() {
        val notes = (1..25).map { VoiceNote(it.toLong(), 1, "u$it") }
        val r = MediaCatalog.recent(notes.shuffled())
        assertEquals(20, r.size)
        assertEquals(25L, r.first().savedAt)
        assertEquals(6L, r.last().savedAt)
        assertEquals("No notes yet", MediaCatalog.notesFolderSubtitle(0))
        assertEquals("1 note", MediaCatalog.notesFolderSubtitle(1))
    }
}
