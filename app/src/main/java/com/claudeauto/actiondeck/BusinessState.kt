package com.claudeauto.actiondeck

import android.content.Context
import java.time.LocalDate

/** Business tab state for today: On My Way per job, the mileage trip, the trip log. Clears at midnight. */
class BusinessState(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences("business_state", Context.MODE_PRIVATE)

    init { rollOverIfNewDay() }

    /** Event id On My Way last fired for, and when. A new job brings the row back to Ready. */
    var omwEventId: Long
        get() = prefs.getLong("omw_event", -1L)
        set(v) = prefs.edit().putLong("omw_event", v).apply()
    var omwAt: Long
        get() = prefs.getLong("omw_at", 0L)
        set(v) = prefs.edit().putLong("omw_at", v).apply()
    /** true = the last On My Way didn't go out (no Tasker); row shows retry. */
    var omwFailed: Boolean
        get() = prefs.getBoolean("omw_failed", false)
        set(v) = prefs.edit().putBoolean("omw_failed", v).apply()
    /** true = no contact on file, so the tap logged the departure instead of texting. */
    var omwWasDeparture: Boolean
        get() = prefs.getBoolean("omw_departure", false)
        set(v) = prefs.edit().putBoolean("omw_departure", v).apply()

    var tripStartAt: Long
        get() = prefs.getLong("trip_start", 0L)
        set(v) = prefs.edit().putLong("trip_start", v).apply()
    /** Odometer in meters at trip start, or -1 if the car didn't report it. */
    var tripStartOdo: Float
        get() = prefs.getFloat("trip_odo", -1f)
        set(v) = prefs.edit().putFloat("trip_odo", v).apply()
    /** Text of the last finished trip for the row, e.g. "Trip ended 12:40 PM · 14.2 mi". */
    var lastTripText: String?
        get() = prefs.getString("trip_last", null)
        set(v) = prefs.edit().putString("trip_last", v).apply()

    var briefingPlayedAt: Long
        get() = prefs.getLong("brief_at", 0L)
        set(v) = prefs.edit().putLong("brief_at", v).apply()

    /** When the briefing tracks last finished (Muse: "Done 7:45 AM"). Clears on disconnect and at midnight. */
    var briefingDoneAt: Long
        get() = prefs.getLong("brief_done", 0L)
        set(v) = prefs.edit().putLong("brief_done", v).apply()

    fun resetOnDisconnect() = prefs.edit().putLong("brief_done", 0L).apply()

    /** Today's markers for the parked Trip log, oldest first. */
    val tripLog: List<String>
        get() = prefs.getString("trip_log", "").orEmpty().lines().filter { it.isNotBlank() }

    fun log(line: String) {
        prefs.edit().putString("trip_log", (tripLog + line).joinToString("\n")).apply()
    }

    fun rollOverIfNewDay() {
        val today = LocalDate.now().toString()
        if (prefs.getString("day", null) != today) {
            // An unfinished trip from yesterday is dropped rather than counted.
            prefs.edit().clear().putString("day", today).apply()
        }
    }
}
