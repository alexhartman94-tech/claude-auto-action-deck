package com.claudeauto.actiondeck

/** One timed calendar event today. Plain data so the status logic can be unit tested. */
data class CalEvent(
    val id: Long,
    val title: String,
    val begin: Long,
    val end: Long,
    val location: String = "",
    val description: String = "",
)

/** Who On My Way texts for a job. phone == null and toBronwyn == false means no contact on file. */
data class JobContact(val name: String?, val phone: String?, val toBronwyn: Boolean = false) {
    val hasContact get() = toBronwyn || phone != null
    val displayName get() = if (toBronwyn) "Bronwyn" else name ?: "the client"
    /** Fixed wording only (Tasker allow-lists it). No ETA, same rule as Heading Home. */
    val message get() = if (toBronwyn) MSG_DOCK else MSG_ON_MY_WAY

    companion object {
        const val MSG_ON_MY_WAY = "On my way"
        const val MSG_DOCK = "Heading to the dock"
        val ALLOWED_MESSAGES = listOf(MSG_ON_MY_WAY, MSG_DOCK)
    }
}

data class Fact(val title: String, val text: String, val signal: Signal)

object Jobs {

    /** Events today that count as jobs: timed, and not the family "Pickup" event. */
    fun jobsOnly(events: List<CalEvent>): List<CalEvent> =
        events.filterNot { isPickupEvent(it) }.sortedBy { it.begin }

    fun isPickupEvent(e: CalEvent) = e.title.contains("pickup", ignoreCase = true)

    /** Dock runs go to Bronwyn with "Heading to the dock". */
    fun isDockRun(e: CalEvent) = e.title.contains("dock", ignoreCase = true)

    /** The job On My Way is about: the next one to start, else the one under way. */
    fun dispatchTarget(jobs: List<CalEvent>, now: Long): CalEvent? =
        jobs.firstOrNull { it.begin > now } ?: jobs.firstOrNull { it.begin <= now && now < it.end }

    /** Row 1 of the Business list. null = no jobs today. */
    fun fact(jobs: List<CalEvent>, now: Long, fmt: (Long) -> String = ::clock): Fact? {
        if (jobs.isEmpty()) return null
        jobs.firstOrNull { it.begin <= now && now < it.end }?.let {
            return Fact("${it.title} · ${fmt(it.begin)}", "Shooting now", Signal.SPEAKING)
        }
        jobs.firstOrNull { it.begin > now }?.let {
            return Fact("${it.title} · ${fmt(it.begin)}", "Starts in ${minutesText(it.begin - now)}", Signal.NEUTRAL)
        }
        val last = jobs.maxBy { it.end }
        return Fact("${last.title} · ${fmt(last.begin)}", "Done ${fmt(last.end)}", Signal.CONFIRMED)
    }

    /** "47 min" or "2 h 5 min", rounded up so it never says 0 early. */
    fun minutesText(millis: Long): String {
        val minutes = (millis + 59_999) / 60_000
        val h = minutes / 60
        val m = minutes % 60
        return if (h > 0) "$h h $m min" else "$m min"
    }

    private val PHONE = Regex("""(?<!\d)(\+?1[\s.-]?)?\(?(\d{3})\)?[\s.-]?(\d{3})[\s.-]?(\d{4})(?!\d)""")

    /** First US phone number written in the event's notes or location, digits only. */
    fun findPhone(vararg texts: String): String? {
        for (t in texts) {
            val m = PHONE.find(t) ?: continue
            return m.groupValues[2] + m.groupValues[3] + m.groupValues[4]
        }
        return null
    }
}
