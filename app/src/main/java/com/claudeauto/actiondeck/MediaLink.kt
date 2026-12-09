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
class MediaLink(private val carContext: CarContext) {

    /** True when the host can show Google's player screen for DashDeck. */
    val templated: Boolean = carContext.carAppApiLevel >= 8

    private val future: ListenableFuture<MediaController> = MediaController.Builder(
        carContext,
        SessionToken(carContext, ComponentName(carContext, DashDeckMediaService::class.java)),
    ).buildAsync()

    private var controller: MediaController? = null

    init {
        future.addListener({
            controller = try { future.get() } catch (e: Exception) { null }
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
