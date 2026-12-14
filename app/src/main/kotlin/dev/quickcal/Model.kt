package dev.quickcal

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** Where a field's text goes in the event. */
enum class Slot(val label: String) { TITLE("Title"), DESCRIPTION("Description"), LOCATION("Location") }

/** How a field is filled in: any number of values, one from a list, or a piece of text. */
enum class FieldType(val label: String) { LIST("Several"), CHOICE("Dropdown"), TEXT("Text") }

/**
 * Something filled in each time, written as [prefix] + the values joined by [separator] + [suffix]. With the defaults
 * of [with] that is "w/ Ana, Ben"; a shopping list is the same thing with no prefix and " / " between.
 */
data class Field(
    val id: String = newId(),
    val label: String,
    val prefix: String = "",
    val separator: String = ", ",
    val suffix: String = "",
    val slot: Slot = Slot.DESCRIPTION,
    val type: FieldType = FieldType.LIST,
    /** What a dropdown offers. */
    val options: List<String> = emptyList(),
    /** What a dropdown or text field starts with, and what the one-tap add writes. */
    val value: String = "",
) {
    /** What the field holds before anything is done to it. */
    fun fixed(): List<String> = if (type != FieldType.LIST && value.isNotBlank()) listOf(value) else emptyList()

    companion object {
        fun with() = Field(label = "With", prefix = "w/ ")
        fun list() = Field(label = "Items", separator = " / ")
        fun who() = Field(label = "Who", separator = " & ", slot = Slot.TITLE)
    }
}

enum class Kind { EVENT, TRAVEL }

/** Which way "now" goes when it rounds. */
enum class Rounding(val label: String) { NEAREST("Nearest"), EARLIER("Earlier"), LATER("Later") }

/** A reminder of this many minutes means there is none. */
const val NO_REMINDER = -1
/** Whatever the calendar the event goes into usually gives its events. */
const val CALENDAR_REMINDER = -2

data class Preset(
    val id: String = newId(),
    val name: String,
    val kind: Kind = Kind.EVENT,
    val icon: String = "event",
    val color: Int = PALETTE[0],
    val minutes: Int = 30,
    val location: String = "",
    val description: String = "",
    val fields: List<Field> = emptyList(),
    /** Null for the calendar chosen in Settings. */
    val calendarId: Long? = null,
    /** Minutes before the start, [NO_REMINDER], or null for what Settings says for this kind. */
    val reminder: Int? = null,
    /** Travel only: ids of [Place]s, and the line to prefer ("91"), blank for whichever is next. */
    val from: String = "",
    val to: String = "",
    val line: String = "",
)

data class Place(val id: String = newId(), val name: String, val address: String = "")

/** What tapping a shortcut does. */
enum class Tap(val label: String) { ADD("Add it now"), OPEN("Fill in first") }

/** A launcher shortcut to a preset. A blank [name] means the preset's. */
data class Shortcut(val id: String = newId(), val preset: String, val tap: Tap = Tap.ADD, val name: String = "")

data class AppData(
    val presets: List<Preset>,
    val places: List<Place>,
    val calendarId: Long? = null,
    /** "Now" rounds to the nearest this many minutes; 0 keeps the exact minute. */
    val roundMinutes: Int = 15,
    val rounding: Rounding = Rounding.NEAREST,
    /** Reminders for presets that don't say otherwise, in minutes before, or [NO_REMINDER]. */
    val eventReminder: Int = NO_REMINDER,
    val travelReminder: Int = 10,
    /** What was typed into fields before, newest first, by [memoryKey]. */
    val remembered: Map<String, List<String>> = emptyMap(),
    /** Leaves out the lines of text that only explain things. */
    val hideExplanations: Boolean = false,
    /** What the field guesser has learned, where it differs from where it started. */
    val weights: Map<String, Double> = emptyMap(),
    /** Events this app added, so that they don't count as the calendar's habit. Newest last. */
    val added: List<Long> = emptyList(),
    /** In the order the launcher lists them. */
    val shortcuts: List<Shortcut> = emptyList(),
)

fun newId(): String = UUID.randomUUID().toString().take(8)

fun AppData.preset(id: String) = presets.firstOrNull { it.id == id }

/** The shortcuts that still have their preset, each with it. */
fun AppData.liveShortcuts() = shortcuts.mapNotNull { s -> preset(s.preset)?.let { s to it } }

/** A preset's shortcuts go with it. */
fun AppData.withoutPresets(ids: Set<String>) =
    copy(presets = presets.filterNot { it.id in ids }, shortcuts = shortcuts.filterNot { it.preset in ids })

/** This list with those of [before] that were [removed] back where they were. */
fun <T> List<T>.putBack(before: List<T>, removed: (T) -> Boolean): List<T> =
    toMutableList().apply { before.forEachIndexed { i, x -> if (removed(x)) add(i.coerceAtMost(size), x) } }

/** [item] in place of the one with its id, or else at the end. */
fun <T> List<T>.upsert(item: T, id: (T) -> String): List<T> =
    if (any { id(it) == id(item) }) map { if (id(it) == id(item)) item else it } else this + item

/** The reminder a preset's events get, in minutes before, or [NO_REMINDER]. */
fun AppData.reminderFor(p: Preset): Int = p.reminder ?: if (p.kind == Kind.TRAVEL) travelReminder else eventReminder

/** Fields that write the same way share their suggestions. */
fun Field.memoryKey() = "${slot.name}|${prefix.trim()}|${label.lowercase()}"

val PALETTE = listOf(
    0xFF5C6BC0.toInt(), 0xFF00897B.toInt(), 0xFF43A047.toInt(), 0xFFF9A825.toInt(),
    0xFFF4511E.toInt(), 0xFFD81B60.toInt(), 0xFF8E24AA.toInt(), 0xFF039BE5.toInt(),
)

/** What a new install starts with: the events that came up over and over in the calendar. */
fun defaults(): AppData {
    val home = Place("home", "Home")
    val work = Place("work", "Work")
    val bocconi = Place("uni", "Bocconi", "Università Bocconi, Milano")
    fun travel(id: String, from: Place, to: Place) = Preset(
        id, "${from.name} → ${to.name}", Kind.TRAVEL, "transit", PALETTE[7], from = from.id, to = to.id,
    )
    return AppData(
        presets = listOf(
            Preset("breakfast", "Breakfast", icon = "breakfast", color = PALETTE[3], fields = listOf(Field.with())),
            Preset("lunch", "Lunch", icon = "lunch", color = PALETTE[4], fields = listOf(Field.with())),
            Preset("dinner", "Dinner", icon = "dinner", color = PALETTE[5], fields = listOf(Field.with())),
            Preset("shower", "Shower", icon = "shower", color = PALETTE[7]),
            Preset("gym", "Gym", icon = "gym", color = PALETTE[2]),
            Preset("shopping", "Shopping", icon = "shopping", color = PALETTE[1], fields = listOf(Field.list())),
            Preset("cleaning", "Cleaning", icon = "cleaning", color = PALETTE[6], minutes = 60),
            Preset("call", "Call", icon = "call", color = PALETTE[0], fields = listOf(Field.who())),
            travel("home-uni", home, bocconi), travel("uni-home", bocconi, home),
            travel("home-work", home, work), travel("work-home", work, home),
        ),
        places = listOf(home, work, bocconi),
    )
}

// ---------- JSON ----------

private fun <T> JSONArray.map(f: (JSONObject) -> T) = (0 until length()).map { f(getJSONObject(it)) }
private fun JSONArray.strings() = (0 until length()).map { getString(it) }

fun AppData.toJson(): String = JSONObject()
    .put("presets", JSONArray(presets.map { it.json() }))
    .put("places", JSONArray(places.map { JSONObject().put("id", it.id).put("name", it.name).put("address", it.address) }))
    .put("calendarId", calendarId)
    .put("roundMinutes", roundMinutes)
    .put("rounding", rounding.name)
    .put("eventReminder", eventReminder)
    .put("travelReminder", travelReminder)
    .put("remembered", JSONObject().also { o -> remembered.forEach { (k, v) -> o.put(k, JSONArray(v)) } })
    .put("hideExplanations", hideExplanations)
    .put("weights", JSONObject().also { o -> weights.forEach { (k, v) -> o.put(k, v) } })
    .put("added", JSONArray(added))
    .put("shortcuts", JSONArray(shortcuts.map { JSONObject().put("id", it.id).put("preset", it.preset).put("tap", it.tap.name).put("name", it.name) }))
    .toString()

private fun Preset.json() = JSONObject()
    .put("id", id).put("name", name).put("kind", kind.name).put("icon", icon).put("color", color)
    .put("minutes", minutes).put("location", location).put("description", description)
    .put("calendarId", calendarId).put("reminder", reminder)
    .put("from", from).put("to", to).put("line", line)
    .put("fields", JSONArray(fields.map {
        JSONObject().put("id", it.id).put("label", it.label).put("prefix", it.prefix)
            .put("separator", it.separator).put("suffix", it.suffix).put("slot", it.slot.name)
            .put("type", it.type.name).put("options", JSONArray(it.options)).put("value", it.value)
    }))

fun appDataFromJson(text: String): AppData {
    val o = JSONObject(text)
    val remembered = o.optJSONObject("remembered")
    // Data saved before there was a default for travel wrote its 10 minutes on every travel preset.
    val old = !o.has("travelReminder")
    return AppData(
        presets = o.getJSONArray("presets").map { p ->
            Preset(
                id = p.getString("id"), name = p.getString("name"), kind = Kind.valueOf(p.getString("kind")),
                icon = p.getString("icon"), color = p.getInt("color"), minutes = p.getInt("minutes"),
                location = p.getString("location"), description = p.getString("description"),
                calendarId = if (p.has("calendarId")) p.getLong("calendarId") else null,
                reminder = (if (p.has("reminder")) p.getInt("reminder") else null)
                    ?.takeUnless { old && it == 10 && p.getString("kind") == Kind.TRAVEL.name },
                from = p.getString("from"), to = p.getString("to"), line = p.getString("line"),
                fields = p.getJSONArray("fields").map { f ->
                    Field(
                        f.getString("id"), f.getString("label"), f.getString("prefix"), f.getString("separator"),
                        f.getString("suffix"), Slot.valueOf(f.getString("slot")),
                        FieldType.entries.firstOrNull { it.name == f.optString("type") } ?: FieldType.LIST,
                        f.optJSONArray("options")?.strings().orEmpty(), f.optString("value"),
                    )
                },
            )
        },
        places = o.getJSONArray("places").map { Place(it.getString("id"), it.getString("name"), it.getString("address")) },
        calendarId = if (o.has("calendarId")) o.getLong("calendarId") else null,
        roundMinutes = o.optInt("roundMinutes", 15),
        rounding = Rounding.entries.firstOrNull { it.name == o.optString("rounding") } ?: Rounding.NEAREST,
        eventReminder = o.optInt("eventReminder", NO_REMINDER),
        travelReminder = o.optInt("travelReminder", 10),
        hideExplanations = o.optBoolean("hideExplanations"),
        weights = o.optJSONObject("weights")?.let { w -> w.keys().asSequence().associateWith { w.getDouble(it) } } ?: emptyMap(),
        shortcuts = o.optJSONArray("shortcuts")?.map {
            Shortcut(it.getString("id"), it.getString("preset"), Tap.entries.firstOrNull { t -> t.name == it.optString("tap") } ?: Tap.ADD, it.optString("name"))
        }.orEmpty(),
        added = o.optJSONArray("added")?.let { a -> (0 until a.length()).map { a.getLong(it) } }.orEmpty(),
        remembered = remembered?.keys()?.asSequence()?.associateWith { remembered.getJSONArray(it).strings() } ?: emptyMap(),
    ).let { d -> d.copy(shortcuts = d.liveShortcuts().map { it.first }) }
}
