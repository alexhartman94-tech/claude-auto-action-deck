package com.claudeauto.actiondeck

import androidx.car.app.model.Row

/**
 * Family tab (v1 spec frozen by Muse, Dec 5; v1.1 = 4 rows; Dec 8: pickup row removed, 3 rows). Row titles never change;
 * only secondary text, icon tint and clickability carry state.
 */
class FamilyTab(private val host: MainScreen) {

    private val carContext = host.carContext
    val state = DeckState(carContext)

    fun rows(): List<Row> {
        state.rollOverIfNewDay()
        return listOf(markArrivedRow(), messageBronwynRow(), headingHomeRow())
    }

    /** No parked detail on Family since pickup was dropped (Dec 8): the driving rows say it all. */
    @Suppress("UNUSED_PARAMETER")
    fun parkedSections(today: Today): List<Section> = emptyList()

    // Row 1: sends immediately, then becomes a non-clickable status row.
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
        state.arrivedAt = System.currentTimeMillis()
        host.invalidate()
    }

    // Row 2: opens the 3-preset list.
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

    // Row 3: same immediate-send pattern as Mark Arrived. No ETA.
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
