package dev.quickcal

import java.time.DayOfWeek
import java.time.Instant
import java.time.ZonedDateTime
import kotlin.math.abs
import kotlin.math.exp

/*
 * Which value goes in a field this time. The design is Budget's decision model: a small linear model over named
 * signals that starts from hand-set weights, so it works on the first day, and moves them only as far as what you
 * actually add pushes them. A guess that is sure enough is filled in; the rest are offered in order.
 */

/** How sure a guess must be to be filled in, and how often it must have been seen with this preset. */
const val PREFILL = 0.8
const val PREFILL_SEEN = 3

/** One past event that had something in the field. [ownPreset] when it was this preset's own event. */
data class Use(val values: List<String>, val location: String, val start: Long, val ownPreset: Boolean)

/** What is known about the event being added. */
data class Situation(val time: ZonedDateTime, val location: String = "", val picked: List<String> = emptyList())

data class Guess(val value: String, val p: Double, val seen: Int, val signals: Map<String, Double>) {
    val sure get() = p >= PREFILL && seen >= PREFILL_SEEN
}

val PRIOR: Map<String, Double> = mapOf(
    "bias" to -3.0,
    "often" to 0.6,    // how common it is in this field at all
    "preset" to 3.0,   // share of this preset's events that had it
    "recent" to 0.8,   // fades over about a month
    "hour" to 0.8,     // used around this time of day
    "weekend" to 0.3,  // used on this kind of day
    "place" to 1.0,    // used at this location
    "with" to 1.5,     // used together with what is already picked
)

private fun ZonedDateTime.weekend() = dayOfWeek == DayOfWeek.SATURDAY || dayOfWeek == DayOfWeek.SUNDAY

private fun share(of: List<Use>, test: (Use) -> Boolean) = if (of.isEmpty()) 0.0 else of.count(test).toDouble() / of.size

private fun signals(value: String, uses: List<Use>, most: Int, now: Situation): Map<String, Double> {
    fun Use.has(v: String) = values.any { it.equals(v, ignoreCase = true) }
    val mine = uses.filter { it.has(value) }
    val own = uses.filter { it.ownPreset }
    fun at(u: Use) = Instant.ofEpochMilli(u.start).atZone(now.time.zone)
    val timed = mine.filter { it.start > 0 }
    val days = timed.maxOfOrNull { it.start }?.let { abs(now.time.toInstant().toEpochMilli() - it) / 86_400_000.0 }
    val minuteNow = now.time.hour * 60 + now.time.minute
    return mapOf(
        "bias" to 1.0,
        "often" to if (most == 0) 0.0 else mine.size.toDouble() / most,
        "preset" to share(own) { it.has(value) },
        "recent" to (days?.let { exp(-it / 30) } ?: 0.0),
        "hour" to share(timed) { u ->
            val t = at(u)
            val gap = abs(t.hour * 60 + t.minute - minuteNow)
            minOf(gap, 1440 - gap) <= 120
        },
        "weekend" to share(timed) { at(it).weekend() == now.time.weekend() },
        "place" to if (now.location.isBlank()) 0.0 else share(mine) { it.location.equals(now.location.trim(), ignoreCase = true) },
        "with" to (now.picked.filterNot { it.equals(value, ignoreCase = true) }.maxOfOrNull { other ->
            share(uses.filter { it.has(other) }) { it.has(value) }
        } ?: 0.0),
    )
}

private fun sigmoid(x: Double) = 1 / (1 + exp(-x))

private fun chance(signals: Map<String, Double>, weights: Map<String, Double>) =
    sigmoid(signals.entries.sumOf { (k, x) -> (weights[k] ?: PRIOR[k] ?: 0.0) * x })

/**
 * Every value this field has had, plus [extra] ones never seen in the calendar, most likely first. [extra] keeps its
 * order among values the model can't tell apart.
 */
fun guess(uses: List<Use>, extra: List<String>, now: Situation, weights: Map<String, Double> = emptyMap()): List<Guess> {
    val values = (extra + uses.flatMap { it.values }).distinctBy { it.lowercase() }
    val counts = uses.flatMap { u -> u.values.map { it.lowercase() }.distinct() }.groupingBy { it }.eachCount()
    val most = counts.values.maxOrNull() ?: 0
    return values.map { v ->
        val s = signals(v, uses, most, now)
        val seenHere = uses.count { u -> u.ownPreset && u.values.any { it.equals(v, ignoreCase = true) } }
        Guess(v, chance(s, weights), seenHere, s)
    }.sortedByDescending { it.p }
}

/**
 * One step of learning from what was actually added: [offered] values that are in [chosen] go up, and likely ones that
 * were passed over go down. Unlikely ones passed over teach nothing: there are many of them each time, and counting
 * them would drag down every signal they share with the value that was picked.
 */
fun learn(weights: Map<String, Double>, offered: List<Guess>, chosen: List<String>): Map<String, Double> {
    val w = HashMap(PRIOR + weights)
    for (g in offered) {
        val took = chosen.any { it.equals(g.value, ignoreCase = true) }
        val p = chance(g.signals, w)
        if (!took && p < 0.5) continue
        val error = p - if (took) 1.0 else 0.0
        for ((k, x) in g.signals) {
            val now = w[k] ?: 0.0
            w[k] = now - 0.1 * (error * x + 0.01 * (now - (PRIOR[k] ?: 0.0)))
        }
    }
    return w.filter { (k, v) -> PRIOR[k] != v }
}

/** Values that start with what is typed come first, then those with a later word that does. */
fun matching(guesses: List<Guess>, typed: String): List<Guess> {
    val q = typed.trim()
    if (q.isEmpty()) return guesses
    fun level(v: String) = when {
        v.startsWith(q, ignoreCase = true) -> 0
        v.split(' ', '-', '/', '&', '(', '.', ',').drop(1).any { it.startsWith(q, ignoreCase = true) } -> 1
        else -> 2
    }
    return guesses.filter { level(it.value) < 2 }.sortedBy { level(it.value) }
}
