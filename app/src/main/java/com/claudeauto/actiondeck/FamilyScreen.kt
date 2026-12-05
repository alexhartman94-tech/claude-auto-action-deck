package com.claudeauto.actiondeck

import android.os.Handler
import android.os.Looper
import androidx.car.app.CarContext
import androidx.car.app.CarToast
import androidx.car.app.Screen
import androidx.car.app.model.Action
import androidx.car.app.model.ItemList
import androidx.car.app.model.ListTemplate
import androidx.car.app.model.Row
import androidx.car.app.model.Template
import androidx.car.app.model.Toggle
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner

/**
 * Family tab, v1 (spec frozen by Muse, Dec 5).
 * One ListTemplate, 5 rows: status fact + 4 actions. Row titles never change;
 * only secondary text, icon tint and clickability carry state.
 * onGetTemplate only reads cached state; actions run in click callbacks, then invalidate().
 */
class FamilyScreen(carContext: CarContext) : Screen(carContext), DefaultLifecycleObserver {

    private val state = DeckState(carContext)
    private val handler = Handler(Looper.getMainLooper())

    /** Re-render once a minute for the countdown. Row text changes count as refreshes. */
    private val minuteTick = object : Runnable {
        override fun run() {
            invalidate()
            handler.postDelayed(this, millisToNextMinute())
        }
    }

    init {
        lifecycle.addObserver(this)
    }

    override fun onStart(owner: LifecycleOwner) {
        handler.postDelayed(minuteTick, millisToNextMinute())
    }

    override fun onResume(owner: LifecycleOwner) {
        // Returning from the preset list: show the new "Sent" state.
        invalidate()
    }

    override fun onStop(owner: LifecycleOwner) {
        handler.removeCallbacks(minuteTick)
    }

    @Suppress("DEPRECATION") // setTitle/setHeaderAction keep compatibility with older hosts.
    override fun onGetTemplate(): Template {
        state.rollOverIfNewDay()
        val list = ItemList.Builder()
            .addItem(pickupStatusRow())
            .addItem(markArrivedRow())
            .addItem(messageBronwynRow())
            .addItem(kidsAudioRow())
            .addItem(headingHomeRow())
            .build()

        return ListTemplate.Builder()
            .setTitle("Family")
            .setHeaderAction(Action.APP_ICON)
            .setSingleList(list)
            .build()
    }

    // Row 1: status fact, not clickable.
    private fun pickupStatusRow(): Row {
        val pickedUp = state.pickedUpAt
        val (text, signal) = when {
            pickedUp > 0 -> "Picked up ${clock(pickedUp)}" to Signal.CONFIRMED
            else -> when (PickupWindow.phase()) {
                PickupWindow.Phase.BEFORE -> "Window opens in ${PickupWindow.countdownText()}" to Signal.NEUTRAL
                PickupWindow.Phase.OPEN -> "Pickup window is open" to Signal.ALERT
                PickupWindow.Phase.CLOSED -> "Window closed at 3:30 PM" to Signal.NEUTRAL
                PickupWindow.Phase.NO_PICKUP_TODAY -> "No pickup today" to Signal.NEUTRAL
            }
        }
        return Row.Builder()
            .setTitle("Pickup 3:00–3:30 PM")
            .addText(text)
            .setImage(carContext.icon(R.drawable.ic_clock, signal))
            .build()
    }

    // Row 2: sends immediately, then becomes a non-clickable status row.
    private fun markArrivedRow(): Row {
        val arrived = state.arrivedAt
        val row = Row.Builder().setTitle("Mark Arrived")
        if (arrived > 0) {
            row.addText("Arrived ${clock(arrived)} — Bronwyn notified")
                .setImage(carContext.icon(R.drawable.ic_pin_check, Signal.CONFIRMED))
        } else {
            row.addText("Sends 'I'm here' to Bronwyn")
                .setImage(carContext.icon(R.drawable.ic_pin_check))
                .setOnClickListener { onMarkArrived() }
        }
        return row.build()
    }

    private fun onMarkArrived() {
        if (!sendOrWarn(TaskerBridge.ACTION_ARRIVED)) return
        val now = System.currentTimeMillis()
        state.arrivedAt = now
        // Spec edge case: "Picked up" lands only if the tap is inside the window.
        if (PickupWindow.isOpen()) state.pickedUpAt = now
        invalidate()
    }

    // Row 3: opens the 3-preset list.
    private fun messageBronwynRow(): Row {
        val sent = state.messageSentAt
        val row = Row.Builder()
            .setTitle("Message Bronwyn")
            .setBrowsable(true)
            .setOnClickListener { screenManager.push(PresetScreen(carContext, state)) }
        return if (sent > 0) {
            row.addText("Sent ${clock(sent)}")
                .setImage(carContext.icon(R.drawable.ic_chat, Signal.CONFIRMED))
                .build()
        } else {
            row.addText("3 quick messages")
                .setImage(carContext.icon(R.drawable.ic_chat))
                .build()
        }
    }

    // Row 4: toggle row. Cyan while family audio is playing.
    private fun kidsAudioRow(): Row {
        val on = state.kidsAudioOn
        return Row.Builder()
            .setTitle("Kids Audio")
            .addText(if (on) "Family audio on" else "Family audio off")
            .setImage(carContext.icon(R.drawable.ic_music, if (on) Signal.SPEAKING else Signal.NEUTRAL))
            .setToggle(
                Toggle.Builder { checked -> onKidsAudio(checked) }
                    .setChecked(on)
                    .build()
            )
            .build()
    }

    private fun onKidsAudio(checked: Boolean) {
        if (sendOrWarn(TaskerBridge.ACTION_KIDS_AUDIO, mapOf("state" to if (checked) "on" else "off"))) {
            state.kidsAudioOn = checked
        }
        invalidate()
    }

    // Row 5: same immediate-send pattern as Mark Arrived. No ETA in v1.
    private fun headingHomeRow(): Row {
        val sent = state.headingHomeSentAt
        val row = Row.Builder().setTitle("Heading Home")
        if (sent > 0) {
            row.addText("Sent ${clock(sent)}")
                .setImage(carContext.icon(R.drawable.ic_home, Signal.CONFIRMED))
        } else {
            row.addText("Sends 'Heading home' to Bronwyn")
                .setImage(carContext.icon(R.drawable.ic_home))
                .setOnClickListener { onHeadingHome() }
        }
        return row.build()
    }

    private fun onHeadingHome() {
        if (!sendOrWarn(TaskerBridge.ACTION_HEADING_HOME)) return
        state.headingHomeSentAt = System.currentTimeMillis()
        invalidate()
    }

    private fun sendOrWarn(action: String, extras: Map<String, String> = emptyMap()): Boolean {
        val ok = TaskerBridge.send(carContext, action, extras)
        if (!ok) CarToast.makeText(carContext, "Tasker isn't installed", CarToast.LENGTH_LONG).show()
        return ok
    }

    private fun millisToNextMinute(): Long = 60_000L - (System.currentTimeMillis() % 60_000L) + 250L
}
