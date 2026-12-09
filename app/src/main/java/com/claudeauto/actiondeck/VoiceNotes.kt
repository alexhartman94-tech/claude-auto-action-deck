package com.claudeauto.actiondeck

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import androidx.car.app.CarContext
import androidx.car.app.media.CarAudioRecord
import androidx.core.content.ContextCompat
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.time.ZoneId
import java.util.Date
import java.util.Locale

/** A saved voice note. */
data class VoiceNote(val savedAt: Long, val seconds: Int, val uri: String)

/** Index of saved notes (the audio itself lives in the phone's Recordings/DashDeck folder). */
class NoteStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("voice_notes", Context.MODE_PRIVATE)

    val all: List<VoiceNote>
        get() = prefs.getString("notes", "").orEmpty().lines().mapNotNull { line ->
            val p = line.split("|", limit = 3)
            if (p.size == 3) VoiceNote(p[0].toLong(), p[1].toInt(), p[2]) else null
        }

    fun today(): List<VoiceNote> {
        val start = LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        return all.filter { it.savedAt >= start }
    }

    fun add(note: VoiceNote) {
        // Keep the index small: the last 50 notes.
        val lines = (all + note).takeLast(50).map { "${it.savedAt}|${it.seconds}|${it.uri}" }
        prefs.edit().putString("notes", lines.joinToString("\n")).apply()
    }

    /**
     * Deleted from the car (one tap, no confirm while driving): the note leaves the inbox at once,
     * but its file stays in Recordings/DashDeck for a day as a safety net, then purgeTrash removes it.
     */
    fun trash(savedAt: Long, now: Long = System.currentTimeMillis()) {
        val note = all.firstOrNull { it.savedAt == savedAt } ?: return
        val keep = all.filterNot { it.savedAt == savedAt }.map { "${it.savedAt}|${it.seconds}|${it.uri}" }
        val trash = (prefs.getString("trash", "").orEmpty().lines().filter { it.isNotBlank() } + "$now|${note.uri}")
        prefs.edit()
            .putString("notes", keep.joinToString("\n"))
            .putString("trash", trash.joinToString("\n"))
            .apply()
    }

    /** Removes the files of notes trashed more than a day ago. */
    fun purgeTrash(resolver: android.content.ContentResolver, now: Long = System.currentTimeMillis()) {
        val (old, fresh) = prefs.getString("trash", "").orEmpty().lines().filter { it.isNotBlank() }
            .partition { (it.substringBefore("|").toLongOrNull() ?: 0L) < now - 24 * 60 * 60 * 1000L }
        old.forEach { line ->
            try { resolver.delete(Uri.parse(line.substringAfter("|")), null, null) } catch (e: Exception) { }
        }
        if (old.isNotEmpty()) prefs.edit().putString("trash", fresh.joinToString("\n")).apply()
    }
}

/**
 * Records a voice note from the car's microphone (CarAudioRecord, 16 kHz mono 16-bit) and saves
 * it as a WAV file. No speech-to-text in the car app: transcription happens on the phone later.
 */
class NoteRecorder(private val carContext: CarContext, private val onChange: () -> Unit) {

    enum class State { IDLE, RECORDING, SAVED, FAILED, MIC_OFF }

    var state = State.IDLE
        private set
    var lastSavedAt = 0L
        private set

    private val store = NoteStore(carContext)
    private val audio = carContext.getSystemService(AudioManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    @Volatile private var keepRecording = false
    private var thread: Thread? = null
    private var player: MediaPlayer? = null

    private val attrs = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ASSISTANT)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
        .setAudioAttributes(attrs)
        .setOnAudioFocusChangeListener { change ->
            // Docs: if you lose audio focus, stop recording. What we have so far is still saved.
            if (change < 0) stopRecording()
        }
        .build()
    private val capTimer = Runnable { stopRecording() }

    fun hasMicPermission() =
        ContextCompat.checkSelfPermission(carContext, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    /** One tap = start; next tap = stop and save. */
    fun toggle() {
        if (state == State.RECORDING) stopRecording() else startRecording()
    }

    private fun startRecording() {
        if (!hasMicPermission()) {
            // First use: the native permission prompt (shown on the phone).
            carContext.requestPermissions(listOf(Manifest.permission.RECORD_AUDIO)) { granted, _ ->
                if (Manifest.permission.RECORD_AUDIO in granted) startRecording() else set(State.MIC_OFF)
            }
            return
        }
        if (audio.requestAudioFocus(focus) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
            set(State.FAILED)
            return
        }
        val record = try {
            CarAudioRecord.create(carContext)
        } catch (e: Exception) {
            audio.abandonAudioFocusRequest(focus)
            set(State.FAILED)
            return
        }
        keepRecording = true
        set(State.RECORDING)
        main.postDelayed(capTimer, MAX_MS)
        thread = Thread({ recordLoop(record) }, "voice-note").also { it.start() }
    }

    private fun stopRecording() {
        keepRecording = false
        main.removeCallbacks(capTimer)
    }

    @Suppress("MissingPermission") // checked in startRecording
    private fun recordLoop(record: CarAudioRecord) {
        val pcm = ByteArrayOutputStream()
        var ok = true
        try {
            record.startRecording()
            val buf = ByteArray(CarAudioRecord.AUDIO_CONTENT_BUFFER_SIZE)
            while (keepRecording) {
                val n = record.read(buf, 0, buf.size)
                if (n < 0) break
                pcm.write(buf, 0, n)
            }
        } catch (e: Exception) {
            ok = false
        } finally {
            try { record.stopRecording() } catch (e: Exception) {}
            audio.abandonAudioFocusRequest(focus)
        }
        val bytes = pcm.toByteArray()
        val savedAt = System.currentTimeMillis()
        val uri = if (ok && bytes.size >= MIN_BYTES) save(bytes, savedAt) else null
        main.post {
            if (uri != null) {
                val seconds = bytes.size / BYTES_PER_SECOND
                store.add(VoiceNote(savedAt, seconds, uri.toString()))
                TaskerBridge.send(carContext, TaskerBridge.ACTION_NOTE_SAVED, mapOf("uri" to uri.toString(), "seconds" to seconds.toString()))
                lastSavedAt = savedAt
                set(State.SAVED)
            } else {
                set(State.FAILED)
            }
        }
    }

    /** Writes a WAV into Recordings/DashDeck, where the phone's own recorder app can also see it. */
    private fun save(pcm: ByteArray, at: Long): Uri? {
        val name = "DashDeck note " + SimpleDateFormat("yyyy-MM-dd HH-mm-ss", Locale.US).format(Date(at)) + ".wav"
        val folder = if (Build.VERSION.SDK_INT >= 31) Environment.DIRECTORY_RECORDINGS else Environment.DIRECTORY_MUSIC
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, "audio/wav")
            put(MediaStore.MediaColumns.RELATIVE_PATH, "$folder/DashDeck")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val resolver = carContext.contentResolver
        return try {
            val uri = resolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values) ?: return saveLocal(pcm, name)
            resolver.openOutputStream(uri)?.use { writeWav(it, pcm) }
            values.clear()
            values.put(MediaStore.MediaColumns.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            uri
        } catch (e: Exception) {
            saveLocal(pcm, name)
        }
    }

    private fun saveLocal(pcm: ByteArray, name: String): Uri? = try {
        val dir = File(carContext.filesDir, "notes").apply { mkdirs() }
        val f = File(dir, name)
        f.outputStream().use { writeWav(it, pcm) }
        Uri.fromFile(f)
    } catch (e: Exception) {
        null
    }

    /** Parked "Notes inbox": tap a note to hear it. */
    fun play(note: VoiceNote) {
        player?.release()
        player = try {
            MediaPlayer().apply {
                setAudioAttributes(attrs)
                setDataSource(carContext, Uri.parse(note.uri))
                setOnCompletionListener { it.release(); if (player === it) player = null }
                prepare()
                start()
            }
        } catch (e: Exception) {
            null
        }
    }

    fun shutdown() {
        stopRecording()
        player?.release()
        player = null
    }

    private fun set(s: State) {
        if (state != s) { state = s; onChange() }
    }

    companion object {
        const val MAX_MS = 5 * 60_000L
        private const val RATE = CarAudioRecord.AUDIO_CONTENT_SAMPLING_RATE
        private const val BYTES_PER_SECOND = RATE * 2
        /** Under half a second is a mis-tap, not a note. */
        private const val MIN_BYTES = BYTES_PER_SECOND / 2

        fun writeWav(out: OutputStream, pcm: ByteArray, rate: Int = RATE) {
            val header = java.nio.ByteBuffer.allocate(44).order(java.nio.ByteOrder.LITTLE_ENDIAN).apply {
                put("RIFF".toByteArray()); putInt(36 + pcm.size); put("WAVE".toByteArray())
                put("fmt ".toByteArray()); putInt(16); putShort(1); putShort(1)
                putInt(rate); putInt(rate * 2); putShort(2); putShort(16)
                put("data".toByteArray()); putInt(pcm.size)
            }
            out.write(header.array())
            out.write(pcm)
        }
    }
}
