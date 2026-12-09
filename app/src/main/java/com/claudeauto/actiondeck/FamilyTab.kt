package com.claudeauto.actiondeck

import androidx.car.app.model.Row

/**
 * Family tab (v1 spec frozen by Muse, Dec 5; v1.1 = 4 rows). Row titles never change;
 * only secondary text, icon tint and clickability carry state.
 */
class FamilyTab(private val host: MainScreen) {

    private val carContext = host.carContext
    val state = DeckState(carContext)

    fun rows(): List<Row> {
        state.rollOverIfNewDay()
        return listOf(pickupStatusRow(), markArrivedRow(), messageBronwynRow(), headingHomeRow())
    }

    /** Parked only: where pickup is, plus a Navigate row (the host blocks the tap while moving). */
    fun parkedSections(today: Today): List<Section> {
        if (PickupWindow.phase() == PickupWindow.Phase.NO_PICKUP_TODAY) return emptyList()
        val address = today.pickupLocation
        val rows = mutableListOf(
            Row.Builder()
                .setTitle("Head Start · 3:00–3:30 PM")
                .addText(address ?: "Add the address to your Pickup Prep calendar event")
                .setImage(carContext.icon(R.drawable.ic_clock))
                .build()
        )
        if (address != null) rows += host.navigateRow("Opens Maps to pickup", address)
        return listOf(Section("Pickup", rows))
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
            row.addText("Arrived ${clock(arrived)} — texted Bronwyn")
                .setImage(carContext.icon(R.drawable.ic_pin_check, Signal.CONFIRMED))
        } else {
            row.addText("Texts Bronwyn 'I'm here' + location")
                .setImage(carContext.icon(R.drawable.ic_pin_check))
                .setOnClickListener { onMarkArrived() }
        }
        return row.build()
    }

    private fun onMarkArrived() {
        if (!host.sendOrWarn(TaskerBridge.ACTION_ARRIVED)) return
        val now = System.currentTimeMillis()
        state.arrivedAt = now
        // Spec edge case: "Picked up" lands only if the tap is inside the window.
        if (PickupWindow.isOpen()) state.pickedUpAt = now
        host.invalidate()
    }

    // Row 3: opens the 3-preset list.
    private fun messageBronwynRow(): Row {
        val sent = state.messageSentAt
        val row = Row.Builder()
            .setTitle("Message Bronwyn")
            .setBrowsable(true)
            .setOnClickListener { host.screenManager.push(PresetScreen(carContext, state)) }
        return if (sent > 0) {
            row.addText("Texted ${clock(sent)}").setImage(carContext.icon(R.drawable.ic_chat, Signal.CONFIRMED)).build()
        } else {
            row.addText("Pick a quick text").setImage(carContext.icon(R.drawable.ic_chat)).build()
        }
    }

    // Row 4: same immediate-send pattern as Mark Arrived. No ETA.
    private fun headingHomeRow(): Row {
        val sent = state.headingHomeSentAt
        val row = Row.Builder().setTitle("Heading Home")
        if (sent > 0) {
            row.addText("Texted ${clock(sent)}").setImage(carContext.icon(R.drawable.ic_home, Signal.CONFIRMED))
        } else {
            row.addText("Texts Bronwyn 'Heading home'")
                .setImage(carContext.icon(R.drawable.ic_home))
                .setOnClickListener { onHeadingHome() }
        }
        return row.build()
    }

    private fun onHeadingHome() {
        if (!host.sendOrWarn(TaskerBridge.ACTION_HEADING_HOME)) return
        state.headingHomeSentAt = System.currentTimeMillis()
        host.invalidate()
    }
}
