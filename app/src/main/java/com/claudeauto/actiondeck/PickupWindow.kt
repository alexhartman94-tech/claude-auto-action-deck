package com.claudeauto.actiondeck

import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDateTime
import java.time.LocalTime

/** The weekday Head Start pickup window, 3:00 to 3:30 PM local time. */
object PickupWindow {
    val START: LocalTime = LocalTime.of(15, 0)
    val END: LocalTime = LocalTime.of(15, 30)

    enum class Phase { NO_PICKUP_TODAY, BEFORE, OPEN, CLOSED }

    fun phase(now: LocalDateTime = LocalDateTime.now()): Phase {
        if (now.dayOfWeek == DayOfWeek.SATURDAY || now.dayOfWeek == DayOfWeek.SUNDAY) {
            return Phase.NO_PICKUP_TODAY
        }
        val t = now.toLocalTime()
        return when {
            t.isBefore(START) -> Phase.BEFORE
            t.isBefore(END) -> Phase.OPEN
            else -> Phase.CLOSED
        }
    }

    fun isOpen(now: LocalDateTime = LocalDateTime.now()) = phase(now) == Phase.OPEN

    /** "18 min" or "2 h 5 min" until the window opens. */
    fun countdownText(now: LocalDateTime = LocalDateTime.now()): String {
        val start = now.toLocalDate().atTime(START)
        // Round up so "0 min" never shows before 3:00.
        val minutes = (Duration.between(now, start).seconds + 59) / 60
        val h = minutes / 60
        val m = minutes % 60
        return if (h > 0) "$h h $m min" else "$m min"
    }
}
