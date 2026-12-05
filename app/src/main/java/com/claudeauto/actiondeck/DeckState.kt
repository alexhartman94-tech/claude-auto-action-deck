package com.claudeauto.actiondeck

import android.content.Context
import java.time.LocalDate

/**
 * Small persistent state for the Family tab. Everything is a timestamp of something
 * Brian tapped, plus the Kids Audio toggle. State clears at midnight and on car disconnect.
 */
class DeckState(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences("family_state", Context.MODE_PRIVATE)

    init {
        rollOverIfNewDay()
    }

    var arrivedAt: Long
        get() = prefs.getLong(KEY_ARRIVED, 0L)
        set(v) = prefs.edit().putLong(KEY_ARRIVED, v).apply()

    var pickedUpAt: Long
        get() = prefs.getLong(KEY_PICKED_UP, 0L)
        set(v) = prefs.edit().putLong(KEY_PICKED_UP, v).apply()

    var messageSentAt: Long
        get() = prefs.getLong(KEY_MESSAGE, 0L)
        set(v) = prefs.edit().putLong(KEY_MESSAGE, v).apply()

    var headingHomeSentAt: Long
        get() = prefs.getLong(KEY_HOME, 0L)
        set(v) = prefs.edit().putLong(KEY_HOME, v).apply()

    var kidsAudioOn: Boolean
        get() = prefs.getBoolean(KEY_KIDS, false)
        set(v) = prefs.edit().putBoolean(KEY_KIDS, v).apply()

    /** Car disconnected: tap states go back to neutral. "Picked up" stays for the day. */
    fun resetOnDisconnect() {
        prefs.edit()
            .putLong(KEY_ARRIVED, 0L)
            .putLong(KEY_MESSAGE, 0L)
            .putLong(KEY_HOME, 0L)
            .apply()
    }

    /** Clears tap states once the date changes (the midnight reset). */
    fun rollOverIfNewDay() {
        val today = LocalDate.now().toString()
        if (prefs.getString(KEY_DAY, null) != today) {
            prefs.edit()
                .putString(KEY_DAY, today)
                .putLong(KEY_ARRIVED, 0L)
                .putLong(KEY_PICKED_UP, 0L)
                .putLong(KEY_MESSAGE, 0L)
                .putLong(KEY_HOME, 0L)
                .apply()
        }
    }

    private companion object {
        const val KEY_DAY = "day"
        const val KEY_ARRIVED = "arrived_at"
        const val KEY_PICKED_UP = "picked_up_at"
        const val KEY_MESSAGE = "message_sent_at"
        const val KEY_HOME = "heading_home_sent_at"
        const val KEY_KIDS = "kids_audio_on"
    }
}
