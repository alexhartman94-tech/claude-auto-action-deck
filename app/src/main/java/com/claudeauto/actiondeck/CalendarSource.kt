package com.claudeauto.actiondeck

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.CalendarContract
import android.provider.ContactsContract
import androidx.core.content.ContextCompat
import java.time.LocalDate
import java.time.ZoneId

/** Today's calendar, read straight from the phone's calendar (native first, no sync of our own). */
data class Today(
    val hasCalendarAccess: Boolean,
    val jobs: List<CalEvent> = emptyList(),
    val pickupLocation: String? = null,
)

object CalendarSource {

    fun load(context: Context): Today {
        if (!granted(context, Manifest.permission.READ_CALENDAR)) return Today(hasCalendarAccess = false)
        val zone = ZoneId.systemDefault()
        val start = LocalDate.now().atStartOfDay(zone).toInstant().toEpochMilli()
        val end = LocalDate.now().plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().also {
            ContentUris.appendId(it, start)
            ContentUris.appendId(it, end)
        }.build()
        val cols = arrayOf(
            CalendarContract.Instances.EVENT_ID,
            CalendarContract.Instances.TITLE,
            CalendarContract.Instances.BEGIN,
            CalendarContract.Instances.END,
            CalendarContract.Instances.EVENT_LOCATION,
            CalendarContract.Instances.DESCRIPTION,
            CalendarContract.Instances.ALL_DAY,
        )
        val events = mutableListOf<CalEvent>()
        try {
            context.contentResolver.query(uri, cols, null, null, CalendarContract.Instances.BEGIN)?.use { c ->
                while (c.moveToNext()) {
                    if (c.getInt(6) == 1) continue // all-day events aren't jobs
                    events += CalEvent(
                        id = c.getLong(0),
                        title = c.getString(1).orEmpty().ifBlank { "Untitled" },
                        begin = c.getLong(2),
                        end = c.getLong(3),
                        location = c.getString(4).orEmpty(),
                        description = c.getString(5).orEmpty(),
                    )
                }
            }
        } catch (e: SecurityException) {
            return Today(hasCalendarAccess = false)
        }
        val pickup = events.firstOrNull { Jobs.isPickupEvent(it) }?.location?.takeIf { it.isNotBlank() }
        return Today(true, Jobs.jobsOnly(events), pickup)
    }

    /** Dock run -> Bronwyn; else a phone number in the notes; else an attendee who is in Contacts. */
    fun contactFor(context: Context, job: CalEvent): JobContact {
        if (Jobs.isDockRun(job)) return JobContact("Bronwyn", null, toBronwyn = true)
        val attendee = firstAttendee(context, job.id)
        Jobs.findPhone(job.description, job.location)?.let { return JobContact(attendee?.first, it) }
        val email = attendee?.second ?: return JobContact(attendee?.first, null)
        val fromContacts = phoneForEmail(context, email)
        return JobContact(fromContacts?.first ?: attendee.first, fromContacts?.second)
    }

    /** (name, email) of the first attendee who isn't the organizer. */
    private fun firstAttendee(context: Context, eventId: Long): Pair<String?, String?>? {
        if (!granted(context, Manifest.permission.READ_CALENDAR)) return null
        return try {
            context.contentResolver.query(
                CalendarContract.Attendees.CONTENT_URI,
                arrayOf(CalendarContract.Attendees.ATTENDEE_NAME, CalendarContract.Attendees.ATTENDEE_EMAIL),
                "${CalendarContract.Attendees.EVENT_ID}=? AND ${CalendarContract.Attendees.ATTENDEE_RELATIONSHIP}!=?",
                arrayOf(eventId.toString(), CalendarContract.Attendees.RELATIONSHIP_ORGANIZER.toString()),
                null,
            )?.use { c ->
                if (c.moveToFirst()) c.getString(0)?.ifBlank { null } to c.getString(1)?.ifBlank { null } else null
            }
        } catch (e: SecurityException) {
            null
        }
    }

    /** (display name, phone) for a contact with this email. */
    private fun phoneForEmail(context: Context, email: String): Pair<String?, String?>? {
        if (!granted(context, Manifest.permission.READ_CONTACTS)) return null
        return try {
            val contactId = context.contentResolver.query(
                Uri.withAppendedPath(ContactsContract.CommonDataKinds.Email.CONTENT_FILTER_URI, Uri.encode(email)),
                arrayOf(ContactsContract.CommonDataKinds.Email.CONTACT_ID, ContactsContract.Contacts.DISPLAY_NAME),
                null, null, null,
            )?.use { c -> if (c.moveToFirst()) c.getLong(0) to c.getString(1) else null } ?: return null
            val phone = context.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER),
                "${ContactsContract.CommonDataKinds.Phone.CONTACT_ID}=?",
                arrayOf(contactId.first.toString()),
                null,
            )?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
            contactId.second to phone
        } catch (e: SecurityException) {
            null
        }
    }

    private fun granted(context: Context, permission: String) =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
}
