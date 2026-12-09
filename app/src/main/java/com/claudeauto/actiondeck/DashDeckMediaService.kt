package com.claudeauto.actiondeck

import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionError
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.MoreExecutors
import com.google.common.util.concurrent.SettableFuture
import java.io.File
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.Executors

/**
 * DashDeck as an Android Auto media source, so its own audio plays in Google's media player
 * (artwork, moving progress bar, steering-wheel controls). Two rows: Today's briefing and Voice notes.
 * Nothing here sends, records or deletes; it only plays.
 */
@OptIn(UnstableApi::class)
class DashDeckMediaService : MediaLibraryService() {

    private lateinit var player: ExoPlayer
    private var session: MediaLibrarySession? = null
    private lateinit var briefing: BriefingSynth
    private lateinit var notes: NoteStore

    override fun onCreate() {
        super.onCreate()
        notes = NoteStore(this)
        briefing = BriefingSynth()
        player = ExoPlayer.Builder(this)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_SPEECH)
                    .build(),
                /* handleAudioFocus = */ true,
            )
            .setHandleAudioBecomingNoisy(true)
            .build()
        session = MediaLibrarySession.Builder(this, player, Library()).build()
        platformToken = session?.platformToken
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? = session

    override fun onTaskRemoved(rootIntent: android.content.Intent?) {
        if (!player.playWhenReady || player.mediaItemCount == 0) stopSelf()
    }

    override fun onDestroy() {
        session?.release()
        session = null
        platformToken = null
        player.release()
        briefing.shutdown()
        super.onDestroy()
    }

    companion object {
        /** Same process as the car app, which hands this to Android Auto (MediaLink). */
        @Volatile var platformToken: android.media.session.MediaSession.Token? = null
            private set
    }

    // ---- Browse tree ----

    private fun art(res: Int): Uri = Uri.parse("android.resource://$packageName/$res")

    private fun rootItem() = MediaItem.Builder()
        .setMediaId(MediaCatalog.ROOT)
        .setMediaMetadata(
            MediaMetadata.Builder().setTitle("DashDeck").setIsBrowsable(true).setIsPlayable(false)
                .setMediaType(MediaMetadata.MEDIA_TYPE_FOLDER_MIXED).build()
        ).build()

    private fun briefingItem() = MediaItem.Builder()
        .setMediaId(MediaCatalog.BRIEFING)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle("Today's briefing")
                .setArtist("DashDeck")
                .setSubtitle(LocalDate.now().format(DateTimeFormatter.ofPattern("EEEE, MMM d", Locale.US)))
                .setArtworkUri(art(R.drawable.art_briefing))
                .setIsBrowsable(false).setIsPlayable(true)
                .setMediaType(MediaMetadata.MEDIA_TYPE_PODCAST_EPISODE)
                .build()
        ).build()

    /** One briefing topic as its own track, so the steering-wheel skip jumps topic to topic. */
    private fun briefingTrack(index: Int, count: Int, file: File, madeAt: Long) = MediaItem.Builder()
        .setMediaId("${MediaCatalog.BRIEFING}:$index")
        .setUri(Uri.fromFile(file))
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(MediaCatalog.briefingTrackTitle(index, count))
                .setArtist(MediaCatalog.briefingTrackSubtitle(clock(madeAt)))
                .setArtworkUri(art(R.drawable.art_briefing))
                .setIsBrowsable(false).setIsPlayable(true)
                .setMediaType(MediaMetadata.MEDIA_TYPE_PODCAST_EPISODE)
                .build()
        ).build()

    private fun notesFolder(count: Int) = MediaItem.Builder()
        .setMediaId(MediaCatalog.NOTES)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle("Voice notes")
                .setSubtitle(MediaCatalog.notesFolderSubtitle(count))
                .setArtworkUri(art(R.drawable.art_note))
                .setIsBrowsable(true).setIsPlayable(false)
                .setMediaType(MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)
                .build()
        ).build()

    private fun noteItem(note: VoiceNote) = MediaItem.Builder()
        .setMediaId(MediaCatalog.noteId(note))
        .setUri(Uri.parse(note.uri))
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(MediaCatalog.noteTitle(note))
                .setArtist("DashDeck voice note")
                .setSubtitle(MediaCatalog.lengthText(note.seconds))
                .setArtworkUri(art(R.drawable.art_note))
                .setIsBrowsable(false).setIsPlayable(true)
                .setMediaType(MediaMetadata.MEDIA_TYPE_PODCAST_EPISODE)
                .build()
        ).build()

    private fun recentNotes() = MediaCatalog.recent(notes.all)

    private inner class Library : MediaLibrarySession.Callback {

        override fun onGetLibraryRoot(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<MediaItem>> =
            Futures.immediateFuture(LibraryResult.ofItem(rootItem(), params))

        override fun onGetChildren(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            parentId: String,
            page: Int,
            pageSize: Int,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
            val items = when (parentId) {
                MediaCatalog.ROOT -> listOf(briefingItem(), notesFolder(recentNotes().size))
                MediaCatalog.NOTES -> recentNotes().map { noteItem(it) }
                else -> return Futures.immediateFuture(LibraryResult.ofError(SessionError.ERROR_BAD_VALUE))
            }
            return Futures.immediateFuture(LibraryResult.ofItemList(ImmutableList.copyOf(items), params))
        }

        override fun onGetItem(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            mediaId: String,
        ): ListenableFuture<LibraryResult<MediaItem>> {
            val item = itemFor(mediaId)
                ?: return Futures.immediateFuture(LibraryResult.ofError(SessionError.ERROR_BAD_VALUE))
            return Futures.immediateFuture(LibraryResult.ofItem(item, null))
        }

        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: List<MediaItem>,
        ): ListenableFuture<List<MediaItem>> = resolve(mediaItems)

        /** Tapping one note queues all recent notes from that one, so steering-wheel skip moves through them. */
        override fun onSetMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: List<MediaItem>,
            startIndex: Int,
            startPositionMs: Long,
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
            val single = mediaItems.singleOrNull()
            val savedAt = single?.let { MediaCatalog.noteSavedAt(it.mediaId) }
            if (savedAt != null) {
                val recent = recentNotes()
                val index = recent.indexOfFirst { it.savedAt == savedAt }
                if (index >= 0) {
                    return Futures.immediateFuture(
                        MediaSession.MediaItemsWithStartPosition(recent.map { noteItem(it) }, index, startPositionMs)
                    )
                }
            }
            return Futures.transform(
                resolve(mediaItems),
                { MediaSession.MediaItemsWithStartPosition(it, startIndex, startPositionMs) },
                MoreExecutors.directExecutor(),
            )
        }
    }

    private fun itemFor(id: String): MediaItem? = when (id) {
        MediaCatalog.ROOT -> rootItem()
        MediaCatalog.BRIEFING -> briefingItem()
        MediaCatalog.NOTES -> notesFolder(recentNotes().size)
        else -> MediaCatalog.noteSavedAt(id)?.let { at -> notes.all.firstOrNull { it.savedAt == at } }?.let { noteItem(it) }
    }

    /** Turns requested ids into playable items: notes get their file, the briefing is spoken to a file first. */
    private fun resolve(requested: List<MediaItem>): ListenableFuture<List<MediaItem>> {
        val futures = requested.mapNotNull { req ->
            when {
                req.mediaId == MediaCatalog.BRIEFING -> briefingTracks()
                req.localConfiguration != null -> Futures.immediateFuture(listOf(req))
                else -> itemFor(req.mediaId)?.takeIf { it.localConfiguration != null }?.let { Futures.immediateFuture(listOf(it)) }
            }
        }
        return Futures.transform(Futures.allAsList(futures), { lists -> lists.flatten() }, MoreExecutors.directExecutor())
    }

    private fun briefingTracks(): ListenableFuture<List<MediaItem>> {
        val madeAt = System.currentTimeMillis()
        return Futures.transform(
            briefing.render(),
            { files -> files.mapIndexed { i, f -> briefingTrack(i, files.size, f, madeAt) } },
            MoreExecutors.directExecutor(),
        )
    }

    /**
     * Speaks today's briefing with the phone's TTS (US English, same words as the Business tab),
     * one WAV per topic in the cache, so the player knows each length and can pause, scrub or skip.
     */
    private inner class BriefingSynth {
        private val main = Handler(Looper.getMainLooper())
        private val io = Executors.newSingleThreadExecutor()
        private var tts: TextToSpeech? = null
        private var ready = false
        private val waiting = mutableListOf<() -> Unit>()
        private var job: Job? = null

        private inner class Job(val files: List<File>, val result: SettableFuture<List<File>>) {
            val remaining = files.indices.map { "b$it" }.toMutableSet()
        }

        fun render(): ListenableFuture<List<File>> {
            val result = SettableFuture.create<List<File>>()
            io.execute {
                val lines = try { script() } catch (e: Exception) { listOf("Your briefing isn't available right now.") }
                main.post { whenReady(result) { speak(lines, result) } }
            }
            return result
        }

        private fun script(): List<String> {
            val today = CalendarSource.load(this@DashDeckMediaService)
            if (!today.hasCalendarAccess) return listOf("Calendar isn't connected. Open DashDeck on your phone to allow it.")
            val now = System.currentTimeMillis()
            val contact = Jobs.dispatchTarget(today.jobs, now)?.let { CalendarSource.contactFor(this@DashDeckMediaService, it) }
            return BriefingScript.items(today.jobs, now, contact, notes.today().size)
        }

        private fun whenReady(result: SettableFuture<List<File>>, action: () -> Unit) {
            if (ready) return action()
            waiting += action
            if (tts != null) return
            tts = TextToSpeech(this@DashDeckMediaService) { status ->
                val engine = tts
                val ok = status == TextToSpeech.SUCCESS && engine != null &&
                    engine.setLanguage(Locale.US) >= TextToSpeech.LANG_AVAILABLE
                if (!ok || engine == null) {
                    waiting.clear()
                    tts = null
                    result.setException(IllegalStateException("Text-to-speech unavailable"))
                    return@TextToSpeech
                }
                engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {}
                    override fun onDone(utteranceId: String?) { main.post { done(utteranceId) } }
                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) { main.post { fail() } }
                    override fun onError(utteranceId: String?, errorCode: Int) { main.post { fail() } }
                })
                ready = true
                waiting.toList().forEach { it() }
                waiting.clear()
            }
        }

        private fun done(id: String?) {
            val j = job ?: return
            j.remaining.remove(id)
            if (j.remaining.isEmpty()) {
                j.result.set(j.files)
                job = null
            }
        }

        private fun fail() {
            job?.result?.setException(IllegalStateException("Couldn't speak the briefing"))
            job = null
        }

        private fun speak(lines: List<String>, result: SettableFuture<List<File>>) {
            job?.result?.cancel(false)
            val stamp = System.currentTimeMillis()
            cacheDir.listFiles { f -> f.name.startsWith("briefing_") }?.forEach { it.delete() }
            val files = lines.indices.map { File(cacheDir, "briefing_${stamp}_$it.wav") }
            job = Job(files, result)
            val engine = tts ?: return fail()
            lines.forEachIndexed { i, line ->
                if (engine.synthesizeToFile(line, null, files[i], "b$i") != TextToSpeech.SUCCESS) return fail()
            }
        }

        fun shutdown() {
            tts?.shutdown()
            io.shutdown()
        }
    }
}
