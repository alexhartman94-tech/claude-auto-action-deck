package com.claudeauto.actiondeck

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale

/** The words of the pre-drive briefing (#2). Pure, so it's unit tested. At most 5 short items. */
object BriefingScript {

    fun items(
        jobs: List<CalEvent>,
        now: Long,
        contact: JobContact?,
        notesToday: Int,
        fmt: (Long) -> String = ::clock,
    ): List<String> {
        val out = mutableListOf<String>()
        val ahead = jobs.filter { it.end > now }
        out += when (ahead.size) {
            0 -> if (jobs.isEmpty()) "No jobs on the calendar today." else "All of today's jobs are done."
            1 -> "One job left today."
            else -> "${ahead.size} jobs left today."
        }
        val target = Jobs.dispatchTarget(jobs, now)
        if (target != null) {
            val where = target.location.takeIf { it.isNotBlank() }?.let { ", at $it" } ?: ""
            out += if (target.begin > now) "Next is ${target.title} at ${fmt(target.begin)}$where."
            else "${target.title} runs until ${fmt(target.end)}."
            val then = ahead.firstOrNull { it.begin > target.begin }
            out += if (then != null) "Then ${then.title} at ${fmt(then.begin)}." else "That's the last one."
            if (contact != null) {
                out += if (contact.hasContact) "On My Way will text ${contact.displayName}."
                else "No contact on file for ${target.title}. On My Way will log your departure."
            }
        }
        if (notesToday > 0) out += if (notesToday == 1) "One voice note saved today." else "$notesToday voice notes saved today."
        return out.take(5)
    }

    /**
     * The briefing as named tracks for the media player (Muse, Dec 8): one idea per track, titles of
     * at most two words for the instrument cluster, empty tracks dropped. Messages, Drive and
     * Reminders wait for a data source.
     */
    fun tracks(
        jobs: List<CalEvent>,
        now: Long,
        contact: JobContact?,
        notesToday: Int,
        fmt: (Long) -> String = ::clock,
    ): List<Pair<String, String>> {
        val out = mutableListOf<Pair<String, String>>()
        val target = Jobs.dispatchTarget(jobs, now)
        if (target != null) {
            val where = target.location.takeIf { it.isNotBlank() }?.let { ", at $it" } ?: ""
            val lines = mutableListOf(
                if (target.begin > now) "Next is ${target.title} at ${fmt(target.begin)}$where."
                else "${target.title} runs until ${fmt(target.end)}$where."
            )
            if (contact != null) {
                lines += if (contact.hasContact) "On My Way will text ${contact.displayName}."
                else "No contact on file for ${target.title}. On My Way will log your departure."
            }
            out += "Next Job" to lines.joinToString(" ")
        }
        val ahead = jobs.filter { it.end > now }
        val shape = when {
            jobs.isEmpty() -> "No jobs on the calendar today."
            ahead.isEmpty() -> "All of today's jobs are done."
            else -> {
                val count = if (ahead.size == 1) "One job left today" else "${ahead.size} jobs left today"
                val last = ahead.maxByOrNull { it.end }!!
                "$count. The last one, ${last.title}, wraps up at ${fmt(last.end)}."
            }
        }
        out += "Today" to shape
        if (notesToday > 0) {
            out += "Voice Notes" to (if (notesToday == 1) "One voice note saved today." else "$notesToday voice notes saved today.") +
                " They're in the Notes inbox on the Capture tab."
        }
        return out
    }
}

/**
 * Speaks the briefing with the phone's own text-to-speech, asking for the voice locale
 * explicitly (Tasker's Say failed on Brian's phone with "unsupported locale = default").
 * Ducks music while it talks, then gives audio back.
 */
class BriefingPlayer(context: Context, private val onChange: () -> Unit) {

    enum class State { IDLE, PLAYING, UNAVAILABLE }

    var state = State.IDLE
        private set

    private val app = context.applicationContext
    private val audio = app.getSystemService(AudioManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    private var tts: TextToSpeech? = null
    private var ready = false
    private var pending: List<String>? = null

    private val attrs = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ASSISTANT)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
        .setAudioAttributes(attrs)
        .setOnAudioFocusChangeListener { change ->
            if (change == AudioManager.AUDIOFOCUS_LOSS || change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) stop()
        }
        .build()

    fun play(items: List<String>) {
        if (items.isEmpty()) return
        if (tts == null) {
            tts = TextToSpeech(app) { status -> main.post { onInit(status) } }
            pending = items
            set(State.PLAYING)
            return
        }
        if (!ready) { pending = items; return }
        speak(items)
    }

    fun stop() {
        tts?.stop()
        audio.abandonAudioFocusRequest(focus)
        if (state == State.PLAYING) set(State.IDLE)
    }

    fun shutdown() {
        stop()
        tts?.shutdown()
        tts = null
        ready = false
    }

    private fun onInit(status: Int) {
        val engine = tts ?: return
        val lang = if (status == TextToSpeech.SUCCESS) engine.setLanguage(Locale.US) else TextToSpeech.ERROR
        if (lang == TextToSpeech.LANG_MISSING_DATA || lang == TextToSpeech.LANG_NOT_SUPPORTED || lang == TextToSpeech.ERROR) {
            set(State.UNAVAILABLE)
            return
        }
        engine.setAudioAttributes(attrs)
        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) {}
            override fun onDone(id: String?) { if (id == LAST) main.post { finish() } }
            @Deprecated("Deprecated in Java")
            override fun onError(id: String?) { main.post { finish() } }
        })
        ready = true
        pending?.let { speak(it) }
        pending = null
    }

    private fun speak(items: List<String>) {
        val engine = tts ?: return
        if (audio.requestAudioFocus(focus) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
            set(State.IDLE)
            return
        }
        set(State.PLAYING)
        items.forEachIndexed { i, line ->
            val id = if (i == items.lastIndex) LAST else "item$i"
            engine.speak(line, if (i == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD, null, id)
            engine.playSilentUtterance(350, TextToSpeech.QUEUE_ADD, "gap$i")
        }
    }

    private fun finish() {
        audio.abandonAudioFocusRequest(focus)
        set(State.IDLE)
    }

    private fun set(s: State) {
        if (state != s) { state = s; onChange() }
    }

    private companion object { const val LAST = "last" }
}
