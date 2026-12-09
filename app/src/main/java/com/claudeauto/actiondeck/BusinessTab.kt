package com.claudeauto.actiondeck

import androidx.car.app.hardware.CarHardwareManager
import androidx.car.app.hardware.common.CarValue
import androidx.car.app.hardware.common.OnCarDataAvailableListener
import androidx.car.app.hardware.info.Mileage
import androidx.car.app.model.Row
import androidx.core.content.ContextCompat

/**
 * Business tab (Muse v2): 4 rows, no scroll, top row never hidden.
 * 1 next-job fact · 2 Play Briefing · 3 On My Way (omitted with no job) · 4 Log Mileage.
 */
class BusinessTab(private val host: MainScreen) {

    private val carContext = host.carContext
    private val state = BusinessState(carContext)
    val briefing = BriefingPlayer(carContext) { host.invalidate() }
    private var odometerMeters: Float? = null

    private val mileageListener = OnCarDataAvailableListener<Mileage> { m ->
        val v = m.odometerMeters
        odometerMeters = if (v.status == CarValue.STATUS_SUCCESS) v.value else null
    }

    fun start() {
        try {
            carContext.getCarService(CarHardwareManager::class.java).carInfo
                .addMileageListener(ContextCompat.getMainExecutor(carContext), mileageListener)
        } catch (e: Exception) {
            // No odometer: trips log time only.
        }
    }

    fun stop() {
        try {
            carContext.getCarService(CarHardwareManager::class.java).carInfo.removeMileageListener(mileageListener)
        } catch (e: Exception) {
        }
    }

    fun rows(today: Today, contact: JobContact?, notesToday: Int): List<Row> {
        state.rollOverIfNewDay()
        val now = System.currentTimeMillis()
        val rows = mutableListOf(factRow(today, now), briefingRow(today, contact, notesToday))
        val target = Jobs.dispatchTarget(today.jobs, now)
        if (target != null && contact != null) rows += onMyWayRow(target, contact)
        rows += mileageRow()
        return rows
    }

    fun parkedSections(today: Today, contact: JobContact?, notesToday: Int): List<Section> {
        val now = System.currentTimeMillis()
        val out = mutableListOf<Section>()
        val target = Jobs.dispatchTarget(today.jobs, now)
        if (target != null) {
            val rows = mutableListOf(
                Row.Builder()
                    .setTitle("${target.title} · ${clock(target.begin)}")
                    .addText(target.location.ifBlank { "No address on the event" })
                    .setImage(carContext.icon(R.drawable.ic_work))
                    .build()
            )
            target.description.lines().map { it.trim() }.filter { it.isNotEmpty() }.take(2).takeIf { it.isNotEmpty() }?.let {
                rows += Row.Builder().setTitle("Prep notes").apply { it.forEach { line -> addText(line) } }.build()
            }
            if (contact != null) {
                rows += Row.Builder()
                    .setTitle(if (contact.hasContact) contact.displayName else "No contact on file")
                    .addText(
                        when {
                            contact.toBronwyn -> "Dock run · texts Bronwyn"
                            contact.phone != null -> formatPhone(contact.phone)
                            else -> "Add a phone number to the event notes"
                        }
                    )
                    .build()
            }
            if (target.location.isNotBlank()) rows += host.navigateRow("Opens Maps to ${target.title}", target.location)
            out += Section("Next job", rows)
        }
        if (today.jobs.isNotEmpty()) {
            out += Section("Today", today.jobs.map {
                Row.Builder().setTitle("${clock(it.begin)} · ${it.title}")
                    .addText(it.location.ifBlank { "Until ${clock(it.end)}" })
                    .build()
            })
        }
        state.tripLog.takeIf { it.isNotEmpty() }?.let { log ->
            out += Section("Trip log", log.takeLast(6).map { Row.Builder().setTitle(it).build() })
        }
        val items = BriefingScript.items(today.jobs, now, contact, notesToday)
        out += Section("Briefing", items.map { line ->
            Row.Builder().setTitle(line).setOnClickListener { briefing.play(listOf(line)) }.build()
        })
        return out
    }

    private fun factRow(today: Today, now: Long): Row {
        val fact = when {
            !today.hasCalendarAccess -> Fact("Calendar not connected", "Open DashDeck on your phone to allow it", Signal.ALERT)
            else -> Jobs.fact(today.jobs, now) ?: Fact("No jobs today", "Nothing on the calendar", Signal.NEUTRAL)
        }
        return Row.Builder()
            .setTitle(fact.title)
            .addText(fact.text)
            .setImage(carContext.icon(R.drawable.ic_work, fact.signal))
            .build()
    }

    private fun briefingRow(today: Today, contact: JobContact?, notesToday: Int): Row {
        val row = Row.Builder().setTitle("Play Briefing")
        if (host.media.templated) {
            // Muse's final states (Dec 8): stable title, the subtitle carries the state.
            val playing = host.media.briefingTrackPlaying
            val done = state.briefingDoneAt
            val count = BriefingScript.tracks(today.jobs, System.currentTimeMillis(), java.time.LocalTime.now().hour).size
            return when {
                playing != null -> row.addText("Playing · $playing")
                    .setImage(carContext.icon(R.drawable.ic_play, Signal.SPEAKING))
                    .setOnClickListener { host.openPlayer() }
                count == 0 -> row.addText("Nothing on today")
                    .setImage(carContext.icon(R.drawable.ic_play))
                done > 0 -> row.addText("Done ${clock(done)} · tap to replay")
                    .setImage(carContext.icon(R.drawable.ic_play, Signal.CONFIRMED))
                    .setOnClickListener { startBriefing() }
                else -> row.addText("$count items · about ${MediaCatalog.aboutSeconds(count)} sec")
                    .setImage(carContext.icon(R.drawable.ic_play))
                    .setOnClickListener { startBriefing() }
            }.build()
        }
        val items = BriefingScript.items(today.jobs, System.currentTimeMillis(), contact, notesToday)
        when (briefing.state) {
            BriefingPlayer.State.PLAYING -> row.addText("Playing — tap to stop")
                .setImage(carContext.icon(R.drawable.ic_play, Signal.SPEAKING))
                .setOnClickListener { briefing.stop() }
            BriefingPlayer.State.UNAVAILABLE -> row.addText("Voice unavailable — check phone text-to-speech")
                .setImage(carContext.icon(R.drawable.ic_play, Signal.ALERT))
                .setOnClickListener { playBriefing(items) }
            BriefingPlayer.State.IDLE -> {
                val played = state.briefingPlayedAt
                row.addText(if (played > 0) "Played ${clock(played)} · tap to replay" else "${items.size} items · tap to listen")
                    .setImage(carContext.icon(R.drawable.ic_play, if (played > 0) Signal.CONFIRMED else Signal.NEUTRAL))
                    .setOnClickListener { playBriefing(items) }
            }
        }
        return row.build()
    }

    /** Plays from item 1 in Google's player screen. */
    private fun startBriefing() {
        state.briefingPlayedAt = System.currentTimeMillis()
        host.media.onBriefingDone = {
            state.briefingDoneAt = System.currentTimeMillis()
            host.invalidate()
        }
        host.media.playBriefing()
        host.openPlayer()
    }

    private fun playBriefing(items: List<String>) {
        state.briefingPlayedAt = System.currentTimeMillis()
        briefing.play(items)
        host.invalidate()
    }

    // Row 3 (#15). One tap, no new screen, no typing, no confirmation. Title never changes.
    private fun onMyWayRow(job: CalEvent, contact: JobContact): Row {
        val row = Row.Builder().setTitle("On My Way")
        val icon = R.drawable.ic_send
        if (state.omwEventId == job.id) {
            when {
                state.omwFailed -> return row.addText("Couldn't send — tap to retry")
                    .setImage(carContext.icon(icon, Signal.ALERT))
                    .setOnClickListener { onMyWay(job, contact) }.build()
                state.omwWasDeparture -> return row.addText("Left ${clock(state.omwAt)}")
                    .setImage(carContext.icon(icon, Signal.CONFIRMED)).build()
                else -> return row.addText("Texted ${clock(state.omwAt)}")
                    .setImage(carContext.icon(icon, Signal.CONFIRMED)).build()
            }
        }
        val text = if (contact.hasContact) "Texts '${contact.message}' to ${contact.displayName}"
        else "No contact on file — tap to log departure" // deliberately neutral, not amber
        return row.addText(text).setImage(carContext.icon(icon)).setOnClickListener { onMyWay(job, contact) }.build()
    }

    private fun onMyWay(job: CalEvent, contact: JobContact) {
        val now = System.currentTimeMillis()
        state.omwEventId = job.id
        state.omwAt = now
        if (!contact.hasContact) {
            state.omwFailed = false
            state.omwWasDeparture = true
            state.log("Left ${clock(now)} · ${job.title}")
        } else {
            val extras = buildMap {
                put("text", contact.message)
                if (contact.toBronwyn) put("to", "bronwyn") else put("number", contact.phone!!)
            }
            val ok = TaskerBridge.send(carContext, TaskerBridge.ACTION_ON_MY_WAY, extras)
            state.omwFailed = !ok
            state.omwWasDeparture = false
            if (ok) state.log("Left ${clock(now)} · texted ${contact.displayName}")
        }
        host.invalidate()
    }

    // Row 4. Tapped at trip start and end while driving, so it stays on the driving list.
    private fun mileageRow(): Row {
        val row = Row.Builder().setTitle("Log Mileage")
        val started = state.tripStartAt
        return if (started > 0) {
            row.addText("Trip started ${clock(started)} · tap to end")
                .setImage(carContext.icon(R.drawable.ic_car, Signal.SPEAKING))
                .setOnClickListener { endTrip() }.build()
        } else {
            row.addText(state.lastTripText ?: "Start business trip")
                .setImage(carContext.icon(R.drawable.ic_car, if (state.lastTripText != null) Signal.CONFIRMED else Signal.NEUTRAL))
                .setOnClickListener { startTrip() }.build()
        }
    }

    private fun startTrip() {
        val now = System.currentTimeMillis()
        state.tripStartAt = now
        state.tripStartOdo = odometerMeters ?: -1f
        state.log("Trip started ${clock(now)}")
        host.invalidate()
    }

    private fun endTrip() {
        val now = System.currentTimeMillis()
        val startOdo = state.tripStartOdo
        val endOdo = odometerMeters
        val detail = if (startOdo >= 0f && endOdo != null && endOdo >= startOdo) {
            String.format(java.util.Locale.US, "%.1f mi", (endOdo - startOdo) / METERS_PER_MILE)
        } else {
            "${Jobs.minutesText(now - state.tripStartAt)} (no odometer)"
        }
        val text = "Trip ended ${clock(now)} · $detail"
        state.lastTripText = text
        state.tripStartAt = 0L
        state.log(text)
        host.invalidate()
    }

    private fun formatPhone(digits: String) =
        if (digits.length == 10) "(${digits.substring(0, 3)}) ${digits.substring(3, 6)}-${digits.substring(6)}" else digits

    private companion object { const val METERS_PER_MILE = 1609.344f }
}
