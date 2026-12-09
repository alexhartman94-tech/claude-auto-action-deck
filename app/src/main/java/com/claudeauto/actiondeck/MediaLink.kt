package com.claudeauto.actiondeck

import android.content.ComponentName
import android.support.v4.media.session.MediaSessionCompat
import androidx.annotation.OptIn
import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.annotations.ExperimentalCarApi
import androidx.car.app.media.MediaPlaybackManager
import androidx.car.app.media.model.MediaPlaybackTemplate
import androidx.car.app.model.Action
import androidx.car.app.model.Header
import androidx.car.app.model.Template
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture

/**
 * The car app's line to DashDeck's own media player (one app, one icon). When the car supports
 * Google's templated media screens (Car App API 8+), audio plays in Google's player screen.
 * On older hosts the tabs fall back to playing audio inside the list, as before.
 */
@OptIn(ExperimentalCarApi::class, UnstableApi::class)
class MediaLink(private val carContext: CarContext, private val onChange: () -> Unit = {}) {

    /** True when the host can show Google's player screen for DashDeck. */
    val templated: Boolean = carContext.carAppApiLevel >= 8

    private val future: ListenableFuture<MediaController> = MediaController.Builder(
        carContext,
        SessionToken(carContext, ComponentName(carContext, DashDeckMediaService::class.java)),
    ).buildAsync()

    private var controller: MediaController? = null

    /** Name of the briefing track playing now ("Next Job"), or null when the briefing isn't playing. */
    var briefingTrackPlaying: String? = null
        private set

    /** Called once when the last briefing track finishes (voice notes after it don't count). */
    var onBriefingDone: () -> Unit = {}

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            val item = player.currentMediaItem
            val isBriefing = item?.mediaId?.startsWith("${MediaCatalog.BRIEFING}:") == true
            val wasPlaying = briefingTrackPlaying
            briefingTrackPlaying = if (isBriefing && player.playWhenReady && player.playbackState != Player.STATE_ENDED)
                item?.mediaMetadata?.title?.toString() else null
            if (briefingTrackPlaying != wasPlaying) onChange()
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO && lastWasFinalBriefingTrack &&
                mediaItem?.mediaId?.startsWith("${MediaCatalog.BRIEFING}:") != true
            ) onBriefingDone()
            track(mediaItem)
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_ENDED && lastWasFinalBriefingTrack) onBriefingDone()
        }
    }

    private var lastWasFinalBriefingTrack = false

    private fun track(item: MediaItem?) {
        val c = controller ?: return
        val isBriefing = item?.mediaId?.startsWith("${MediaCatalog.BRIEFING}:") == true
        val next = if (c.currentMediaItemIndex + 1 < c.mediaItemCount) c.getMediaItemAt(c.currentMediaItemIndex + 1) else null
        lastWasFinalBriefingTrack = isBriefing && next?.mediaId?.startsWith("${MediaCatalog.BRIEFING}:") != true
    }

    init {
        future.addListener({
            controller = try { future.get() } catch (e: Exception) { null }
            controller?.addListener(listener)
            controller?.let { track(it.currentMediaItem) }
            registerWithHost()
        }, ContextCompat.getMainExecutor(carContext))
    }

    /** Tells Android Auto which media session is ours, so its player screen and media card follow it. */
    private fun registerWithHost() {
        if (!templated) return
        val platform = DashDeckMediaService.platformToken ?: return
        try {
            val manager = carContext.getCarService(CarContext.MEDIA_PLAYBACK_SERVICE) as MediaPlaybackManager
            manager.registerMediaPlaybackToken(MediaSessionCompat.Token.fromToken(platform))
        } catch (e: Exception) {
            // Host refused: playback still works, it just won't get Google's screen.
        }
    }

    fun playBriefing() = play(MediaCatalog.BRIEFING)

    fun playNote(note: VoiceNote) = play(MediaCatalog.noteId(note))

    private fun play(mediaId: String) {
        val run = {
            controller?.run {
                setMediaItem(MediaItem.Builder().setMediaId(mediaId).build())
                prepare()
                play()
            }
            Unit
        }
        if (controller != null) run() else future.addListener(run, ContextCompat.getMainExecutor(carContext))
    }

    fun release() = MediaController.releaseFuture(future)
}

/** Google's player screen (artwork, progress bar, controls are drawn by Android Auto from our media session). */
@OptIn(ExperimentalCarApi::class)
class PlaybackScreen(carContext: CarContext) : Screen(carContext) {
    override fun onGetTemplate(): Template =
        MediaPlaybackTemplate.Builder()
            .setHeader(Header.Builder().setStartHeaderAction(Action.BACK).setTitle("DashDeck").build())
            .build()
}
