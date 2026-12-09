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

    private val noteTime = DateTimeFormatter.ofPattern("EEE h:mm a", Locale.US)

    fun noteId(note: VoiceNote) = "$NOTE_PREFIX${note.savedAt}"

    /** savedAt from a note id, or null if the id isn't a note. */
    fun noteSavedAt(id: String): Long? = id.removePrefix(NOTE_PREFIX).takeIf { id.startsWith(NOTE_PREFIX) }?.toLongOrNull()

    fun noteTitle(note: VoiceNote, zone: ZoneId = ZoneId.systemDefault()) =
        "Note · " + noteTime.format(Instant.ofEpochMilli(note.savedAt).atZone(zone))

    fun lengthText(seconds: Int) = "%d:%02d".format(seconds / 60, seconds % 60)

    fun recent(all: List<VoiceNote>): List<VoiceNote> = all.sortedByDescending { it.savedAt }.take(MAX_NOTES)

    /** Cluster-safe (under 22 characters): "Briefing 2 of 4". */
    fun briefingTrackTitle(index: Int, count: Int) = if (count <= 1) "Today's briefing" else "Briefing ${index + 1} of $count"

    fun briefingTrackSubtitle(time: String) = "Daily briefing · $time"

    fun notesFolderSubtitle(count: Int) = when (count) {
        0 -> "No notes yet"
        1 -> "1 note"
        else -> "$count notes"
    }
}
