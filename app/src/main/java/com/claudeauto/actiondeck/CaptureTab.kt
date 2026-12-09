package com.claudeauto.actiondeck

import androidx.car.app.model.Row

/**
 * Capture tab (#17). Driving list is 2 rows: a status fact and Record Note.
 * The car app only records and saves audio; transcription happens on the phone afterwards.
 */
class CaptureTab(private val host: MainScreen) {

    private val carContext = host.carContext
    val recorder = NoteRecorder(carContext) { host.invalidate() }
    val store = NoteStore(carContext)

    fun rows(): List<Row> {
        val count = store.today().size
        val status = Row.Builder()
            .setTitle("Voice Notes")
            .addText(when (count) { 0 -> "No notes yet"; 1 -> "1 saved today"; else -> "$count saved today" })
            .setImage(carContext.icon(R.drawable.ic_mic))
            .build()
        return listOf(status, recordRow())
    }

    private fun recordRow(): Row {
        val row = Row.Builder().setTitle("Record Note")
        val mic = R.drawable.ic_mic
        when (recorder.state) {
            NoteRecorder.State.IDLE -> row.addText("Tap, talk, done — saves to inbox").setImage(carContext.icon(mic))
            NoteRecorder.State.RECORDING -> row.addText("Listening… — tap to stop").setImage(carContext.icon(mic, Signal.SPEAKING))
            NoteRecorder.State.SAVED -> row.addText("Saved ${clock(recorder.lastSavedAt)}").setImage(carContext.icon(mic, Signal.CONFIRMED))
            NoteRecorder.State.FAILED -> row.addText("Couldn't save — tap to retry").setImage(carContext.icon(mic, Signal.ALERT))
            NoteRecorder.State.MIC_OFF -> return row.addText("Mic off — enable on phone")
                .setImage(carContext.icon(mic, Signal.ALERT)).build() // fixed on the phone, so not tappable
        }
        return row.setOnClickListener { recorder.toggle() }.build()
    }

    /** Parked: Notes inbox, newest first. Tap to play. */
    fun parkedSections(): List<Section> {
        val notes = store.all.takeLast(8).reversed()
        if (notes.isEmpty()) return emptyList()
        return listOf(Section("Notes inbox", notes.map { note ->
            Row.Builder()
                .setTitle("${clock(note.savedAt)} · ${note.seconds / 60}:${"%02d".format(note.seconds % 60)}")
                .addText("Tap to play · also in Recordings/DashDeck")
                .setImage(carContext.icon(R.drawable.ic_play))
                .setOnClickListener {
                    if (host.media.templated) {
                        host.media.playNote(note)
                        host.openPlayer()
                    } else {
                        recorder.play(note)
                    }
                }
                .build()
        }))
    }
}
