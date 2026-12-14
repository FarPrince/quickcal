package dev.quickcal

import android.Manifest
import android.app.Application
import android.content.Context
import android.content.pm.PackageManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

/** A message for the snackbar, with what its button does, if it has one. */
data class Notice(val text: String, val button: String? = null, val action: () -> Unit = {})

private val HM = DateTimeFormatter.ofPattern("HH:mm")
fun ZonedDateTime.hm(): String = format(HM)
fun Instant.local(): ZonedDateTime = atZone(ZoneId.systemDefault())

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val prefs = app.getSharedPreferences("quickcal", Context.MODE_PRIVATE)
    private val repo = CalendarRepo(app.contentResolver)

    var data by mutableStateOf(prefs.getString("data", null)?.let { runCatching { appDataFromJson(it) }.getOrNull() } ?: defaults())
        private set
    var calendars by mutableStateOf(listOf<Cal>())
        private set
    var past by mutableStateOf(listOf<Past>())
        private set
    var allowed by mutableStateOf(false)
        private set
    /** What each calendar's events usually notify, by calendar id; missing when there's nothing to go by. */
    var usual by mutableStateOf(mapOf<Long, List<Alert>>())
        private set

    private val noticeChannel = Channel<Notice>(Channel.BUFFERED)
    val notices = noticeChannel.receiveAsFlow()

    fun say(text: String, button: String? = null, action: () -> Unit = {}) {
        noticeChannel.trySend(Notice(text, button, action))
    }

    /** Reads the calendar again: on opening, coming back, and after permission is given. */
    fun refresh() {
        checkAllowed()
        if (!allowed) return
        val mine = data.added.toSet()
        viewModelScope.launch {
            val c = readCalendars()
            val p = withContext(Dispatchers.IO) { runCatching { repo.past() }.getOrDefault(emptyList()) }
            calendars = c
            past = p
            usual = withContext(Dispatchers.IO) {
                c.mapNotNull { cal -> runCatching { repo.usualAlerts(cal.id, mine) }.getOrNull()?.let { cal.id to it } }.toMap()
            }
        }
    }

    private suspend fun readCalendars() = withContext(Dispatchers.IO) { runCatching { repo.calendars() }.getOrDefault(emptyList()) }

    private fun checkAllowed() {
        val app = getApplication<Application>()
        allowed = app.checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED &&
            app.checkSelfPermission(Manifest.permission.WRITE_CALENDAR) == PackageManager.PERMISSION_GRANTED
    }

    /** The one-tap add from a shortcut, which may be what started the app, before any calendar was read. */
    fun quickAdd(p: Preset) {
        checkAllowed()
        if (!allowed) return say("Allow calendar access, then use the shortcut again.")
        viewModelScope.launch {
            // Adding needs only the calendars; the rest of what refresh() reads can come later.
            if (calendars.isEmpty()) calendars = readCalendars()
            if (p.kind == Kind.TRAVEL) addNextRoute(p) else addNow(p)
        }
    }

    init {
        publish()
    }

    private fun publish() {
        // A launcher that refuses must not stop the app from saving.
        runCatching { publishShortcuts(getApplication(), data) }
    }

    fun update(change: (AppData) -> AppData) {
        val before = data
        data = change(data)
        prefs.edit().putString("data", data.toJson()).apply()
        if (data.shortcuts != before.shortcuts || data.presets != before.presets) publish()
    }

    fun preset(id: String) = data.preset(id)
    fun place(id: String) = data.places.firstOrNull { it.id == id }
    fun shortcut(id: String?) = data.shortcuts.firstOrNull { it.id == id }

    /** A trip from or to a place with no address yet can't be looked up. */
    fun needsAddress(p: Preset) = p.kind == Kind.TRAVEL && listOf(p.from, p.to).any { place(it)?.address.isNullOrBlank() }

    fun savePreset(p: Preset) = update { d -> d.copy(presets = d.presets.upsert(p) { it.id }) }

    fun saveShortcut(s: Shortcut) = update { d -> d.copy(shortcuts = d.shortcuts.upsert(s) { it.id }) }

    fun moveShortcutUp(id: String) = update { d ->
        val at = d.shortcuts.indexOfFirst { it.id == id }
        if (at < 1) d else d.copy(shortcuts = d.shortcuts.toMutableList().apply { add(at - 1, removeAt(at)) })
    }

    fun deleteShortcut(s: Shortcut) {
        val before = data.shortcuts
        update { it.copy(shortcuts = it.shortcuts.filterNot { x -> x.id == s.id }) }
        say("Shortcut removed", "Undo") { update { it.copy(shortcuts = it.shortcuts.putBack(before) { x -> x.id == s.id }) } }
    }

    fun pin(s: Shortcut) {
        val preset = preset(s.preset) ?: return
        if (!pinShortcut(getApplication(), s, preset)) say("This home screen can't take shortcuts from apps.")
    }

    fun deletePreset(p: Preset) {
        val at = data.presets.indexOfFirst { it.id == p.id }
        if (at < 0) return
        val shortcuts = data.shortcuts
        update { it.withoutPresets(setOf(p.id)) }
        say("${p.name} deleted", "Undo") {
            update {
                it.copy(
                    presets = it.presets.toMutableList().apply { add(at.coerceAtMost(size), p) },
                    shortcuts = it.shortcuts.putBack(shortcuts) { s -> s.preset == p.id },
                )
            }
        }
    }

    /** Removes a place, the trips that go from or to it and their shortcuts, with one Undo for all of it. */
    fun deletePlace(place: Place) {
        val before = data
        val trips = tripsUsing(place)
        val gone = trips.map { it.id }.toSet()
        update { d -> d.withoutPresets(gone).copy(places = d.places.filterNot { it.id == place.id }) }
        val also = when (trips.size) { 0 -> ""; 1 -> " with 1 trip"; else -> " with ${trips.size} trips" }
        say("${place.name} removed$also", "Undo") {
            update {
                it.copy(places = before.places, presets = before.presets, shortcuts = it.shortcuts.putBack(before.shortcuts) { s -> s.preset in gone })
            }
        }
    }

    fun tripsUsing(place: Place) = data.presets.filter { it.kind == Kind.TRAVEL && (it.from == place.id || it.to == place.id) }

    fun calendarFor(preset: Preset?): Cal? =
        listOfNotNull(preset?.calendarId, data.calendarId).firstNotNullOfOrNull { id -> calendars.firstOrNull { it.id == id } }
            // The personal Google account's own calendar, if there is one.
            ?: calendars.firstOrNull { it.primary && it.account.endsWith("@gmail.com") }
            ?: calendars.firstOrNull { it.primary }
            ?: calendars.firstOrNull()

    fun now(): ZonedDateTime = rounded(ZonedDateTime.now(), data.roundMinutes, data.rounding)

    /** Remembers what went into each field, for next time. */
    fun remember(fields: List<Pair<Field, List<String>>>) = update { d ->
        var m = d.remembered
        fields.filter { it.second.isNotEmpty() }.forEach { (f, v) ->
            m = m + (f.memoryKey() to (v + m[f.memoryKey()].orEmpty()).distinct().take(40))
        }
        d.copy(remembered = m)
    }

    // Reading a year of events for a field is too slow to redo at every keystroke.
    private var readFrom: List<Past>? = null
    private val read = HashMap<Pair<Field, String>, List<Use>>()
    private fun history(field: Field, name: String): List<Use> {
        if (readFrom !== past) {
            read.clear()
            readFrom = past
        }
        return read.getOrPut(field to name) { uses(past, field, name) }
    }

    /** The values this field could take this time, most likely first. */
    fun guesses(field: Field, preset: Preset, now: Situation): List<Guess> =
        guess(history(field, preset.name), field.options + data.remembered[field.memoryKey()].orEmpty(), now, data.weights)

    /** Learns from what was added: [offered] is what each field could have taken, and what it did take. */
    fun learnFrom(offered: List<Pair<List<Guess>, List<String>>>) = update { d ->
        d.copy(weights = offered.fold(d.weights) { w, (guesses, chosen) ->
            // A field left empty says nothing about which value was right.
            if (chosen.isEmpty()) w else learn(w, guesses.take(8), chosen)
        })
    }

    /** Address suggestions for what is being typed; tests put their own answer here. */
    var searchPlaces: suspend (String) -> List<PlaceHit> = { text -> withContext(Dispatchers.IO) { fetchSuggestions(text) } }

    suspend fun places(text: String): List<PlaceHit> = try {
        searchPlaces(text)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        emptyList()
    }

    /** Writes the event, then offers to take it back. [then] runs once it is in the calendar. */
    fun add(e: NewEvent, then: () -> Unit = {}) {
        viewModelScope.launch {
            val mine = data.added.toSet()
            val id = runCatching { withContext(Dispatchers.IO) { repo.add(e, mine) } }
            id.onFailure { say(it.message ?: "Couldn't add the event.") }
            id.onSuccess { eventId ->
                update { it.copy(added = (it.added + eventId).takeLast(500)) }
                val from = Instant.ofEpochMilli(e.start).local()
                val to = Instant.ofEpochMilli(e.end).local()
                say("${e.text.title} · ${from.hm()}–${to.hm()}", "Undo") {
                    viewModelScope.launch {
                        withContext(Dispatchers.IO) { runCatching { repo.delete(eventId) } }
                        refresh()
                    }
                }
                then()
                refresh()
            }
        }
    }

    /** The preset as it stands, starting now: the one-tap add. */
    fun addNow(p: Preset) {
        val cal = calendarFor(p) ?: return say("No calendar to add to.")
        val start = now()
        add(
            NewEvent(
                cal.id, compose(p.name, p.location, p.description, p.fields.map { it to it.fixed() }),
                start.toInstant().toEpochMilli(), start.plusMinutes(p.minutes.toLong()).toInstant().toEpochMilli(), data.reminderFor(p).takeIf { it != NO_REMINDER },
            ),
        )
    }

    /** How routes are looked up; tests put their own answer here. A null departure means now. */
    var lookUp: suspend (from: String, to: String, departure: Instant?) -> List<Route> = { from, to, departure ->
        val page = readMapsPage(getApplication(), directionsPage(from, to, departure))
        withContext(Dispatchers.Default) { parseRoutes(page, departure ?: Instant.now()) }
    }

    /** The time, for telling what has left; tests move it on. */
    var clock: () -> Instant = Instant::now

    /** The ways there that can still be taken. One that has already left is never offered or added. */
    suspend fun routes(from: String, to: String, departure: Instant?): Result<List<Route>> = try {
        // A departure time that has passed means now.
        val found = lookUp(from, to, departure?.takeIf { it.isAfter(clock()) })
        val open = upcoming(found, clock())
        // Not the same as finding no way at all: looking again is likely to help.
        if (open.isEmpty() && found.isNotEmpty()) error("Every departure Google Maps listed has already left. Try again.")
        Result.success(open)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }

    /** Puts the trip in the calendar. False, with nothing written, if it has left by now. */
    fun addRoute(p: Preset, route: Route, from: Place, to: Place, reminder: Int = data.reminderFor(p)): Boolean {
        val current = route.at(clock())
        if (current == null) {
            say("That one has left. Check the new time.")
            return false
        }
        val cal = calendarFor(p)
        if (cal == null) {
            say("No calendar to add to.")
            return true
        }
        val text = EventText(
            "Travel to ${to.name}",
            routeDescription(current, to.name, mapsLink(from.address, to.address)),
            current.boardAt,
        )
        add(NewEvent(cal.id, text, current.leave.toEpochMilli(), current.arrive.toEpochMilli(), reminder.takeIf { it != NO_REMINDER }))
        return true
    }

    /** Trips being looked up by one tap, so that a second tap doesn't add them again. */
    private val looking = mutableSetOf<String>()

    /** One tap on a travel preset: the next departure on the preferred line, or the next one at all. */
    fun addNextRoute(p: Preset) {
        val from = place(p.from) ?: return
        val to = place(p.to) ?: return
        if (!looking.add(p.id)) return
        viewModelScope.launch {
            say("Looking for the next way to ${to.name}…")
            routes(from.address, to.address, null)
                .onFailure { say(it.message ?: "Couldn't reach Google Maps.") }
                .onSuccess { found ->
                    val pick = if (p.line.isBlank()) found.firstOrNull() else found.firstOrNull { it.takes(p.line) }
                    when {
                        pick != null -> addRoute(p, pick, from, to)
                        // Never add a different line without being asked.
                        found.isNotEmpty() -> say("No ${p.line} in the next options. Open the preset to pick another.")
                        else -> say("Google Maps found no way there.")
                    }
                }
        }.invokeOnCompletion { looking.remove(p.id) }
    }
}
