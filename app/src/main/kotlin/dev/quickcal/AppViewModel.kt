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

    private val noticeChannel = Channel<Notice>(Channel.BUFFERED)
    val notices = noticeChannel.receiveAsFlow()

    fun say(text: String, button: String? = null, action: () -> Unit = {}) {
        noticeChannel.trySend(Notice(text, button, action))
    }

    /** Reads the calendar again: on opening, coming back, and after permission is given. */
    fun refresh() {
        val app = getApplication<Application>()
        allowed = app.checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED &&
            app.checkSelfPermission(Manifest.permission.WRITE_CALENDAR) == PackageManager.PERMISSION_GRANTED
        if (!allowed) return
        viewModelScope.launch {
            val (c, p) = withContext(Dispatchers.IO) {
                runCatching { repo.calendars() to repo.past() }.getOrDefault(emptyList<Cal>() to emptyList())
            }
            calendars = c
            past = p
        }
    }

    fun update(change: (AppData) -> AppData) {
        data = change(data)
        prefs.edit().putString("data", data.toJson()).apply()
    }

    fun preset(id: String) = data.presets.firstOrNull { it.id == id }
    fun place(id: String) = data.places.firstOrNull { it.id == id }

    fun savePreset(p: Preset) = update { d ->
        d.copy(presets = if (d.presets.any { it.id == p.id }) d.presets.map { if (it.id == p.id) p else it } else d.presets + p)
    }

    fun deletePreset(p: Preset) {
        val at = data.presets.indexOfFirst { it.id == p.id }
        if (at < 0) return
        update { it.copy(presets = it.presets.filterNot { x -> x.id == p.id }) }
        say("${p.name} deleted", "Undo") { update { it.copy(presets = it.presets.toMutableList().apply { add(at.coerceAtMost(size), p) }) } }
    }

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

    fun suggestionsFor(field: Field, preset: Preset): List<String> =
        (data.remembered[field.memoryKey()].orEmpty() + suggestions(past, field, preset.name)).distinct().take(12)

    /** Writes the event, then offers to take it back. [then] runs once it is in the calendar. */
    fun add(e: NewEvent, then: () -> Unit = {}) {
        viewModelScope.launch {
            val id = runCatching { withContext(Dispatchers.IO) { repo.add(e) } }
            id.onFailure { say(it.message ?: "Couldn't add the event.") }
            id.onSuccess { eventId ->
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
                cal.id, compose(p.name, p.location, p.description, emptyList()),
                start.toInstant().toEpochMilli(), start.plusMinutes(p.minutes.toLong()).toInstant().toEpochMilli(), data.reminderFor(p).takeIf { it >= 0 },
            ),
        )
    }

    /** How routes are looked up; tests put their own answer here. A null departure means now. */
    var lookUp: suspend (from: String, to: String, departure: Instant?) -> List<Route> = { from, to, departure ->
        val page = readMapsPage(getApplication(), directionsPage(from, to, departure))
        withContext(Dispatchers.Default) { parseRoutes(page, departure ?: Instant.now()) }
    }

    suspend fun routes(from: String, to: String, departure: Instant?): Result<List<Route>> = try {
        Result.success(lookUp(from, to, departure))
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }

    fun addRoute(p: Preset, route: Route, from: Place, to: Place, reminder: Int = data.reminderFor(p)) {
        val cal = calendarFor(p) ?: return say("No calendar to add to.")
        val text = EventText(
            "Travel to ${to.name}",
            routeDescription(route, to.name, mapsLink(from.address, to.address)),
            route.boardAt,
        )
        add(NewEvent(cal.id, text, route.leave.toEpochMilli(), route.arrive.toEpochMilli(), reminder.takeIf { it >= 0 }))
    }

    /** One tap on a travel preset: the next departure on the preferred line, or the next one at all. */
    fun addNextRoute(p: Preset) {
        val from = place(p.from) ?: return
        val to = place(p.to) ?: return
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
        }
    }
}
