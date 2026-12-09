package com.claudeauto.actiondeck

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Pure pieces of the media browse tree (ids, titles, ordering), kept free of Android so they're unit tested. */
object MediaCatalog {
    const val ROOT = "root"
    const val BRIEFING = "briefing"
    const val NOTES = "notes"
    private const val NOTE_PREFIX = "note:"
    const val MAX_NOTES = 20

    private val noteTime = DateTimeFormatter.ofPattern("h:mm a", Locale.US)

    fun noteId(note: VoiceNote) = "$NOTE_PREFIX${note.savedAt}"

    /** savedAt from a note id, or null if the id isn't a note. */
    fun noteSavedAt(id: String): Long? = id.removePrefix(NOTE_PREFIX).takeIf { id.startsWith(NOTE_PREFIX) }?.toLongOrNull()

    /** Muse (Dec 8): two-word titles; time and length go in the subtitle. */
    const val NOTE_TITLE = "Voice Note"

    fun noteSubtitle(note: VoiceNote, zone: ZoneId = ZoneId.systemDefault()) =
        noteTime.format(Instant.ofEpochMilli(note.savedAt).atZone(zone)) + " · " + lengthText(note.seconds)

    fun lengthText(seconds: Int) = "%d:%02d".format(seconds / 60, seconds % 60)

    fun recent(all: List<VoiceNote>): List<VoiceNote> = all.sortedByDescending { it.savedAt }.take(MAX_NOTES)

    /** Rough length for the row before it's spoken: about 15 s a track, rounded to 10 s ("about 30 sec"). */
    fun aboutSeconds(tracks: Int) = ((tracks * 15 + 5) / 10) * 10

    /** "1 of 3 · 0:18" under a briefing track's name. */
    fun briefingTrackSubtitle(index: Int, count: Int, seconds: Int) = "${index + 1} of $count · ${lengthText(seconds)}"

    /** Length of a 44-byte-header PCM WAV: data bytes / byte rate (header bytes 28..31, little endian). */
    fun wavSeconds(header: ByteArray, fileLength: Long): Int {
        if (header.size < 44) return 0
        val rate = (header[28].toInt() and 0xFF) or ((header[29].toInt() and 0xFF) shl 8) or
            ((header[30].toInt() and 0xFF) shl 16) or ((header[31].toInt() and 0xFF) shl 24)
        if (rate <= 0) return 0
        return Math.round((fileLength - 44).coerceAtLeast(0) / rate.toDouble()).toInt()
    }

    fun notesFolderSubtitle(count: Int) = when (count) {
        0 -> "No notes yet"
        1 -> "1 note"
        else -> "$count notes"
    }
}
