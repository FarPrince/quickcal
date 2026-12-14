package dev.quickcal

import android.content.ContentResolver
import android.content.ContentUris
import android.content.ContentValues
import android.provider.CalendarContract.Calendars
import android.provider.CalendarContract.Events
import android.provider.CalendarContract.Reminders
import java.util.TimeZone

/** One notification of an event: how long before, and how. */
data class Alert(val minutes: Int, val method: Int)

/** What to write when the calendar has no history to copy: Android's marker for "the calendar's default". */
val DEFAULT_ALERT = Alert(Reminders.MINUTES_DEFAULT, Reminders.METHOD_DEFAULT)

data class Cal(val id: Long, val name: String, val account: String, val color: Int, val primary: Boolean, val google: Boolean = false)

/** A new event, with everything the calendar needs. */
data class NewEvent(
    val calendarId: Long,
    val text: EventText,
    val start: Long,
    val end: Long,
    /** Minutes before, [CALENDAR_REMINDER], or null for none. */
    val reminder: Int?,
    /** Hidden from people the calendar is shared with. */
    val private: Boolean = false,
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
            arrayOf(Calendars._ID, Calendars.CALENDAR_DISPLAY_NAME, Calendars.ACCOUNT_NAME, Calendars.CALENDAR_COLOR, Calendars.IS_PRIMARY, Calendars.ACCOUNT_TYPE),
            "${Calendars.CALENDAR_ACCESS_LEVEL} >= ? AND ${Calendars.VISIBLE} = 1",
            arrayOf(Calendars.CAL_ACCESS_CONTRIBUTOR.toString()),
            Calendars.CALENDAR_DISPLAY_NAME,
        )?.use { c ->
            while (c.moveToNext()) out += Cal(c.getLong(0), c.getString(1).orEmpty(), c.getString(2).orEmpty(), c.getInt(3), c.getInt(4) == 1, c.getString(5) == "com.google")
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
                out += Past(c.getString(0).orEmpty(), c.getString(1).orEmpty(), c.getString(2).orEmpty(), minutes, c.getLong(3))
            }
        }
        return out
    }

    /**
     * The notifications events in this calendar usually have: the commonest set among the latest ones, leaving out
     * [skip] (the app's own). Android doesn't say what a calendar's default is, but its events carry it. Null when
     * there is nothing to go by.
     */
    fun usualAlerts(calendarId: Long, skip: Set<Long> = emptySet(), now: Long = System.currentTimeMillis()): List<Alert>? {
        val events = mutableListOf<Long>()
        resolver.query(
            Events.CONTENT_URI, arrayOf(Events._ID),
            "${Events.CALENDAR_ID} = ? AND ${Events.DELETED} = 0 AND ${Events.ALL_DAY} = 0 AND ${Events.DTSTART} BETWEEN ? AND ?",
            arrayOf(calendarId.toString(), (now - 365L * 86_400_000).toString(), (now + 30L * 86_400_000).toString()),
            "${Events.DTSTART} DESC",
        )?.use { c ->
            while (c.moveToNext() && events.size < 200) c.getLong(0).takeIf { it !in skip }?.let(events::add)
        }
        if (events.isEmpty()) return null
        val alerts = HashMap<Long, MutableList<Alert>>()
        resolver.query(
            Reminders.CONTENT_URI, arrayOf(Reminders.EVENT_ID, Reminders.MINUTES, Reminders.METHOD),
            "${Reminders.EVENT_ID} IN (${events.joinToString(",")})", null, null,
        )?.use { c ->
            while (c.moveToNext()) alerts.getOrPut(c.getLong(0)) { mutableListOf() } += Alert(c.getInt(1), c.getInt(2))
        }
        return events.map { alerts[it].orEmpty().sortedWith(compareBy({ a -> a.minutes }, { a -> a.method })) }
            .groupingBy { it }.eachCount().maxByOrNull { it.value }?.key
    }

    /** Adds the event and returns its id. [skip] is passed on to [usualAlerts]. */
    fun add(e: NewEvent, skip: Set<Long> = emptySet()): Long {
        // Looked up before the insert, so the new event isn't part of its own calendar's habit.
        val alerts = when (e.reminder) {
            null -> emptyList()
            CALENDAR_REMINDER -> usualAlerts(e.calendarId, skip) ?: listOf(DEFAULT_ALERT)
            else -> listOf(Alert(e.reminder, Reminders.METHOD_ALERT))
        }
        val uri = resolver.insert(Events.CONTENT_URI, ContentValues().apply {
            put(Events.CALENDAR_ID, e.calendarId)
            put(Events.TITLE, e.text.title)
            put(Events.DESCRIPTION, e.text.description)
            put(Events.EVENT_LOCATION, e.text.location)
            put(Events.DTSTART, e.start)
            put(Events.DTEND, e.end)
            if (e.private) put(Events.ACCESS_LEVEL, Events.ACCESS_PRIVATE)
            put(Events.EVENT_TIMEZONE, TimeZone.getDefault().id)
        }) ?: error("The calendar didn't take the event.")
        val id = ContentUris.parseId(uri)
        alerts.forEach { a ->
            resolver.insert(Reminders.CONTENT_URI, ContentValues().apply {
                put(Reminders.EVENT_ID, id)
                put(Reminders.MINUTES, a.minutes)
                put(Reminders.METHOD, a.method)
            })
        }
        return id
    }

    fun delete(id: Long) {
        resolver.delete(ContentUris.withAppendedId(Events.CONTENT_URI, id), null, null)
    }
}
