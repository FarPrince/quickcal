package dev.quickcal

import android.content.ContentResolver
import android.content.ContentUris
import android.content.ContentValues
import android.provider.CalendarContract.Calendars
import android.provider.CalendarContract.Events
import android.provider.CalendarContract.Reminders
import java.util.TimeZone

data class Cal(val id: Long, val name: String, val account: String, val color: Int, val primary: Boolean)

/** A new event, with everything the calendar needs. */
data class NewEvent(
    val calendarId: Long,
    val text: EventText,
    val start: Long,
    val end: Long,
    val reminder: Int?,
)

/**
 * The phone's calendar. Events written here are synced to Google by the phone itself, so the app needs no sign-in.
 */
class CalendarRepo(private val resolver: ContentResolver) {
    /** Calendars events can be added to. */
    fun calendars(): List<Cal> {
        val out = mutableListOf<Cal>()
        resolver.query(
            Calendars.CONTENT_URI,
            arrayOf(Calendars._ID, Calendars.CALENDAR_DISPLAY_NAME, Calendars.ACCOUNT_NAME, Calendars.CALENDAR_COLOR, Calendars.IS_PRIMARY),
            "${Calendars.CALENDAR_ACCESS_LEVEL} >= ? AND ${Calendars.VISIBLE} = 1",
            arrayOf(Calendars.CAL_ACCESS_CONTRIBUTOR.toString()),
            Calendars.CALENDAR_DISPLAY_NAME,
        )?.use { c ->
            while (c.moveToNext()) out += Cal(c.getLong(0), c.getString(1).orEmpty(), c.getString(2).orEmpty(), c.getInt(3), c.getInt(4) == 1)
        }
        return out
    }

    /** Events of the last year, newest first, for suggestions. */
    fun past(now: Long = System.currentTimeMillis()): List<Past> {
        val out = mutableListOf<Past>()
        resolver.query(
            Events.CONTENT_URI,
            arrayOf(Events.TITLE, Events.DESCRIPTION, Events.EVENT_LOCATION, Events.DTSTART, Events.DTEND),
            "${Events.DELETED} = 0 AND ${Events.DTSTART} BETWEEN ? AND ?",
            arrayOf((now - 365L * 86_400_000).toString(), (now + 30L * 86_400_000).toString()),
            "${Events.DTSTART} DESC",
        )?.use { c ->
            while (c.moveToNext() && out.size < 4000) {
                // A repeating event has a duration instead of an end; its length is simply not counted.
                val minutes = if (c.isNull(4)) 0 else ((c.getLong(4) - c.getLong(3)) / 60_000).toInt()
                out += Past(c.getString(0).orEmpty(), c.getString(1).orEmpty(), c.getString(2).orEmpty(), minutes)
            }
        }
        return out
    }

    /** Adds the event and returns its id. */
    fun add(e: NewEvent): Long {
        val uri = resolver.insert(Events.CONTENT_URI, ContentValues().apply {
            put(Events.CALENDAR_ID, e.calendarId)
            put(Events.TITLE, e.text.title)
            put(Events.DESCRIPTION, e.text.description)
            put(Events.EVENT_LOCATION, e.text.location)
            put(Events.DTSTART, e.start)
            put(Events.DTEND, e.end)
            put(Events.EVENT_TIMEZONE, TimeZone.getDefault().id)
        }) ?: error("The calendar didn't take the event.")
        val id = ContentUris.parseId(uri)
        e.reminder?.let {
            resolver.insert(Reminders.CONTENT_URI, ContentValues().apply {
                put(Reminders.EVENT_ID, id)
                put(Reminders.MINUTES, it)
                put(Reminders.METHOD, Reminders.METHOD_ALERT)
            })
        }
        return id
    }

    fun delete(id: Long) {
        resolver.delete(ContentUris.withAppendedId(Events.CONTENT_URI, id), null, null)
    }
}
