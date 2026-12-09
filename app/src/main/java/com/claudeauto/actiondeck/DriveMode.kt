package com.claudeauto.actiondeck

import androidx.car.app.CarContext
import androidx.car.app.hardware.CarHardwareManager
import androidx.car.app.hardware.common.CarValue
import androidx.car.app.hardware.common.OnCarDataAvailableListener
import androidx.car.app.hardware.info.Speed
import androidx.core.content.ContextCompat

/**
 * Parked or driving, from the car's speed.
 *
 * Android Auto gives apps speed but not the gear, so "parked" here means the car has been
 * stopped for [PARKED_AFTER_MS]. Any movement switches back to driving at once, and if speed
 * isn't available at all we always assume driving, so parked-only sections simply never show.
 * Taps that must only work in Park also use ParkedOnlyOnClickListener, which the host enforces
 * with the car's real parked state.
 */
class DriveMode(private val carContext: CarContext, private val onChange: () -> Unit) {

    var isParked: Boolean = false
        private set

    private var stoppedSince = 0L
    private val handler = android.os.Handler(android.os.Looper.getMainLooper())
    private val promote = Runnable { update(parked = true) }

    private val listener = OnCarDataAvailableListener<Speed> { speed ->
        val v = speed.rawSpeedMetersPerSecond
        if (v.status != CarValue.STATUS_SUCCESS || v.value == null) {
            stoppedSince = 0L
            handler.removeCallbacks(promote)
            update(parked = false)
            return@OnCarDataAvailableListener
        }
        if (isStopped(v.value!!)) {
            if (stoppedSince == 0L) {
                stoppedSince = System.currentTimeMillis()
                handler.postDelayed(promote, PARKED_AFTER_MS)
            }
        } else {
            stoppedSince = 0L
            handler.removeCallbacks(promote)
            update(parked = false)
        }
    }

    fun start() {
        try {
            carContext.getCarService(CarHardwareManager::class.java).carInfo
                .addSpeedListener(ContextCompat.getMainExecutor(carContext), listener)
        } catch (e: Exception) {
            // No speed (permission or host): stay in driving mode.
        }
    }

    fun stop() {
        handler.removeCallbacks(promote)
        try {
            carContext.getCarService(CarHardwareManager::class.java).carInfo.removeSpeedListener(listener)
        } catch (e: Exception) {
        }
    }

    private fun update(parked: Boolean) {
        if (parked != isParked) {
            isParked = parked
            onChange()
        }
    }

    companion object {
        const val PARKED_AFTER_MS = 60_000L
        private const val STOPPED_BELOW_MPS = 0.5f
        fun isStopped(metersPerSecond: Float) = metersPerSecond < STOPPED_BELOW_MPS
    }
}
