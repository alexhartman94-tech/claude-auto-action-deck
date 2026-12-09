package com.claudeauto.actiondeck

import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.CommandButton
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionError
import androidx.media3.session.SessionResult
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
        player.addListener(object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) = updateButtons()
        })
        notes.purgeTrash(contentResolver)
    }

    // ---- Player buttons (Muse, Dec 8): Replay for everything, Delete Note for notes only ----

    private val replayCmd = SessionCommand("dashdeck.REPLAY", Bundle.EMPTY)
    private val deleteCmd = SessionCommand("dashdeck.DELETE_NOTE", Bundle.EMPTY)

    @Suppress("DEPRECATION")
    private fun button(name: String, icon: Int, cmd: SessionCommand) = CommandButton.Builder()
        .setDisplayName(name)
        .setIconResId(icon)
        .setSessionCommand(cmd)
        .build()

    private fun updateButtons() {
        val onNote = player.currentMediaItem?.let { MediaCatalog.noteSavedAt(it.mediaId) } != null
        val buttons = mutableListOf(button("Replay", R.drawable.ic_replay, replayCmd))
        if (onNote) buttons += button("Delete note", R.drawable.ic_delete, deleteCmd)
        session?.setMediaButtonPreferences(ImmutableList.copyOf(buttons))
    }

    private fun deleteCurrentNote() {
        val savedAt = player.currentMediaItem?.let { MediaCatalog.noteSavedAt(it.mediaId) } ?: return
        notes.trash(savedAt)
        player.removeMediaItem(player.currentMediaItemIndex) // moves on to the next note
        if (player.mediaItemCount == 0) player.stop()
        session?.let { s ->
            s.notifyChildrenChanged(MediaCatalog.NOTES, recentNotes().size, null)
            s.notifyChildrenChanged(MediaCatalog.ROOT, 2, null)
        }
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
                .setTitle("Daily Briefing")
                .setArtist("DashDeck")
                .setSubtitle(LocalDate.now().format(DateTimeFormatter.ofPattern("EEEE, MMM d", Locale.US)))
                .setArtworkUri(art(R.drawable.art_briefing))
                .setIsBrowsable(false).setIsPlayable(true)
                .setMediaType(MediaMetadata.MEDIA_TYPE_PODCAST_EPISODE)
                .build()
        ).build()

    /** One briefing topic as its own track, so the steering-wheel skip jumps topic to topic. */
    private fun briefingTrack(index: Int, count: Int, title: String, file: File): MediaItem {
        val header = ByteArray(44)
        val read = try { file.inputStream().use { it.read(header) } } catch (e: Exception) { 0 }
        val seconds = if (read == 44) MediaCatalog.wavSeconds(header, file.length()) else 0
        val sub = MediaCatalog.briefingTrackSubtitle(index, count, seconds)
        return MediaItem.Builder()
        .setMediaId("${MediaCatalog.BRIEFING}:$index")
        .setUri(Uri.fromFile(file))
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title)
                .setArtist(sub)
                .setSubtitle(sub)
                .setArtworkUri(art(R.drawable.art_briefing))
                .setIsBrowsable(false).setIsPlayable(true)
                .setMediaType(MediaMetadata.MEDIA_TYPE_PODCAST_EPISODE)
                .build()
        ).build()
    }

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
                .setTitle(MediaCatalog.NOTE_TITLE)
                .setArtist(MediaCatalog.noteSubtitle(note))
                .setSubtitle(MediaCatalog.noteSubtitle(note))
                .setArtworkUri(art(R.drawable.art_note))
                .setIsBrowsable(false).setIsPlayable(true)
                .setMediaType(MediaMetadata.MEDIA_TYPE_PODCAST_EPISODE)
                .build()
        ).build()

    private fun recentNotes() = MediaCatalog.recent(notes.all)

    private inner class Library : MediaLibrarySession.Callback {

        override fun onConnect(session: MediaSession, controller: MediaSession.ControllerInfo): MediaSession.ConnectionResult =
            MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                .setAvailableSessionCommands(
                    MediaSession.ConnectionResult.DEFAULT_SESSION_AND_LIBRARY_COMMANDS.buildUpon()
                        .add(replayCmd).add(deleteCmd).build()
                )
                .build()

        override fun onPostConnect(session: MediaSession, controller: MediaSession.ControllerInfo) = updateButtons()

        override fun onCustomCommand(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            customCommand: SessionCommand,
            args: Bundle,
        ): ListenableFuture<SessionResult> {
            when (customCommand.customAction) {
                replayCmd.customAction -> player.seekTo(0)
                deleteCmd.customAction -> deleteCurrentNote()
                else -> return Futures.immediateFuture(SessionResult(SessionError.ERROR_NOT_SUPPORTED))
            }
            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
        }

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

    private fun briefingTracks(): ListenableFuture<List<MediaItem>> =
        Futures.transform(
            briefing.render(),
            { tracks -> tracks.mapIndexed { i, (title, f) -> briefingTrack(i, tracks.size, title, f) } },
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

        private inner class Job(val files: List<Pair<String, File>>, val result: SettableFuture<List<Pair<String, File>>>) {
            val remaining = files.indices.map { "b$it" }.toMutableSet()
        }

        fun render(): ListenableFuture<List<Pair<String, File>>> {
            val result = SettableFuture.create<List<Pair<String, File>>>()
            io.execute {
                val lines = try { script() } catch (e: Exception) { listOf("Briefing" to "Your briefing isn't available right now.") }
                main.post { whenReady(result) { speak(lines, result) } }
            }
            return result
        }

        private fun script(): List<Pair<String, String>> {
            val today = CalendarSource.load(this@DashDeckMediaService)
            if (!today.hasCalendarAccess) return listOf("Calendar" to "Calendar isn't connected. Open DashDeck on your phone to allow it.")
            val now = System.currentTimeMillis()
            val contact = Jobs.dispatchTarget(today.jobs, now)?.let { CalendarSource.contactFor(this@DashDeckMediaService, it) }
            return BriefingScript.tracks(today.jobs, now, contact, notes.today().size)
        }

        private fun whenReady(result: SettableFuture<List<Pair<String, File>>>, action: () -> Unit) {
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

        private fun speak(lines: List<Pair<String, String>>, result: SettableFuture<List<Pair<String, File>>>) {
            job?.result?.cancel(false)
            val stamp = System.currentTimeMillis()
            cacheDir.listFiles { f -> f.name.startsWith("briefing_") }?.forEach { it.delete() }
            val files = lines.mapIndexed { i, (title, _) -> title to File(cacheDir, "briefing_${stamp}_$i.wav") }
            job = Job(files, result)
            val engine = tts ?: return fail()
            lines.forEachIndexed { i, (_, text) ->
                if (engine.synthesizeToFile(text, null, files[i].second, "b$i") != TextToSpeech.SUCCESS) return fail()
            }
        }

        fun shutdown() {
            tts?.shutdown()
            io.shutdown()
        }
    }
}
