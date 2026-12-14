package dev.quickcal

import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** One part of a journey: a walk, or a ride on one line. */
data class Step(
    val walk: Boolean,
    val seconds: Long,
    val meters: Int = 0,
    val line: String = "",
    val headsign: String = "",
    val from: String = "",
    val to: String = "",
    val stops: Int = 0,
    val headwaySeconds: Long = 0,
    val departs: Instant? = null,
    val arrives: Instant? = null,
)

/** One way of getting there: when to leave, when you arrive, and the steps in between. */
data class Route(val steps: List<Step>, val leave: Instant, val arrive: Instant) {
    val lines get() = steps.filter { !it.walk }.map { it.line }
    val boardAt get() = steps.firstOrNull { !it.walk }?.from.orEmpty()
    val minutes get() = minutesUp(arrive.epochSecond - leave.epochSecond)
    fun takes(line: String) = line.isNotBlank() && lines.any { it.equals(line.trim(), ignoreCase = true) }
}

private fun minutesUp(seconds: Long) = (seconds + 59) / 60

fun mapsLink(from: String, to: String): String {
    fun q(s: String) = URLEncoder.encode(s, "UTF-8")
    return "https://www.google.com/maps/dir/?api=1&origin=${q(from)}&destination=${q(to)}&travelmode=transit"
}

private val CLOCK = DateTimeFormatter.ofPattern("h:mm a", Locale.US)

/** "Take transit from A to B", the title Google Maps gives a trip it puts in the calendar. */
fun routeTitle(route: Route, from: String, to: String) =
    "${if (route.lines.isEmpty()) "Walk" else "Take transit"} from $from to $to"

/**
 * The description in the same style: a line per ride, "90, Here to There, 4:11 PM - 4:21 PM", then the directions.
 * Maps links those through a field only its own events can set, so here the link ends the description; in [html] it is
 * named rather than spelled out.
 */
fun routeDescription(route: Route, link: String, html: Boolean, zone: ZoneId = ZoneId.systemDefault()): String {
    fun clock(t: Instant) = CLOCK.format(t.atZone(zone))
    val rides = route.steps.filter { !it.walk }.map { s ->
        val times = if (s.departs != null && s.arrives != null) ", ${clock(s.departs)} - ${clock(s.arrives)}" else ""
        "${s.line}, ${s.from} to ${s.to}$times"
    }
    fun escape(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
    val directions = if (html) "<a href=\"${escape(link)}\">Google Maps directions</a>" else link
    val lines = (if (html) rides.map(::escape) else rides) + listOfNotNull("".takeIf { rides.isNotEmpty() }, directions)
    return lines.joinToString(if (html) "<br>" else "\n")
}

private fun encode(s: String) = URLEncoder.encode(s.trim(), "UTF-8")

/** The Google Maps web page that lists the ways by public transport. A null [departure] means now. */
fun directionsPage(from: String, to: String, departure: Instant?, zone: ZoneId = ZoneId.systemDefault()): String {
    val data = if (departure == null) "!4m2!4m1!3e3" else {
        // Google reads this as the local clock written as if it were UTC, not as a true timestamp.
        val clock = departure.epochSecond + zone.rules.getOffset(departure).totalSeconds
        "!4m6!4m5!2m3!6e0!7e2!8j$clock!3e3"
    }
    fun part(s: String) = encode(s).replace("+", "%20")
    return "https://www.google.com/maps/dir/${part(from)}/${part(to)}/data=$data?hl=en"
}

// The page's data is nested arrays with no names, so everything is read by position.
private fun Any?.at(vararg path: Int): Any? = path.fold(this) { node, i -> (node as? JSONArray)?.opt(i)?.takeIf { it != JSONObject.NULL } }
private fun Any?.list(vararg path: Int) = at(*path).let { a -> if (a is JSONArray) (0 until a.length()).map { a.at(it) } else emptyList() }
private fun Any?.text(vararg path: Int) = at(*path) as? String
private fun Any?.number(vararg path: Int) = (at(*path) as? Number)?.toLong()
private fun Any?.instant(vararg path: Int) = number(*path)?.let(Instant::ofEpochSecond)

/**
 * The ways listed in the data of a directions page. [asked] is the departure that was requested, used for a journey
 * with no ride in it. Throws when there are journeys but none can be read, which means Google moved things around.
 */
fun parseRoutes(page: String, asked: Instant): List<Route> {
    // The data starts with a guard line, ")]}'", before the first array.
    val trips = JSONArray(page.substring(page.indexOf('['))).list(0, 1)
    val routes = trips.mapNotNull { trip -> route(trip, asked) }
    if (routes.isEmpty() && trips.any { it.at(1, 0, 1) != null }) {
        error("Google Maps changed its page, so its answer can't be read. Open it in Maps instead.")
    }
    return routes.distinctBy { Triple(it.leave, it.arrive, it.lines) }.sortedBy { it.arrive }
}

private fun route(trip: Any?, asked: Instant): Route? {
    val summary = trip.at(0)
    val steps = mutableListOf<Step>()
    // Google says how often a service runs for the journey as a whole, which is the first one you board.
    var headway = trip.number(13, 0) ?: 0
    for (leg in trip.list(1, 0, 1)) {
        val head = leg.at(0)
        val ride = leg.at(5)
        val seconds = head.number(3, 0) ?: return null
        if (ride == null) {
            val walk = Step(true, seconds, head.number(2, 0)?.toInt() ?: 0)
            val last = steps.lastOrNull()
            if (last?.walk == true) steps[steps.lastIndex] = last.copy(seconds = last.seconds + walk.seconds, meters = last.meters + walk.meters)
            else steps += walk
            continue
        }
        // The badge is a list of tagged entries: 5 is the line's name, 7 where it is heading.
        val badge = head.list(14)
        fun tagged(tag: Long) = badge.firstOrNull { it.number(0) == tag }?.text(1, 0)
        steps += Step(
            walk = false,
            seconds = seconds,
            // Some lines are only drawn as a symbol; then the kind of vehicle is all there is to say.
            line = tagged(5) ?: badge.firstNotNullOfOrNull { it.text(2, 3) } ?: return null,
            headsign = tagged(7).orEmpty(),
            from = ride.text(0, 0) ?: return null,
            to = ride.text(1, 0) ?: return null,
            stops = ride.number(2)?.toInt() ?: 0,
            headwaySeconds = headway,
            departs = ride.instant(0, 3, 0) ?: ride.instant(0, 2, 0),
            arrives = ride.instant(1, 2, 0) ?: ride.instant(1, 3, 0),
        )
        headway = 0
    }
    steps.removeAll { it.walk && it.seconds == 0L }
    if (steps.isEmpty()) return null
    val leave = summary.instant(5, 0, 0)
    val arrive = summary.instant(5, 1, 0)
    return if (leave != null && arrive != null) Route(steps, leave, arrive)
    else if (steps.all { it.walk }) Route(steps, asked, asked.plusSeconds(steps.sumOf { it.seconds }))
    else null
}
