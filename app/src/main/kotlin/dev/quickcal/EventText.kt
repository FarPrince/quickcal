package dev.quickcal

import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit

/** The words of an event, before it has a time. */
data class EventText(val title: String, val description: String, val location: String)

fun Field.write(values: List<String>): String =
    if (values.isEmpty()) "" else prefix + values.joinToString(separator) + suffix

/** Puts each field where its slot says: after the title, after the location, or under the note. */
fun compose(title: String, location: String, note: String, fields: List<Pair<Field, List<String>>>): EventText {
    fun of(slot: Slot) = fields.filter { it.first.slot == slot }.map { (f, v) -> f.write(v) }.filter { it.isNotBlank() }
    return EventText(
        title = (listOf(title.trim()) + of(Slot.TITLE)).filter { it.isNotBlank() }.joinToString(" "),
        description = listOf(note.trim(), of(Slot.DESCRIPTION).joinToString("\n")).filter { it.isNotBlank() }.joinToString("\n\n"),
        location = (listOf(location.trim()) + of(Slot.LOCATION)).filter { it.isNotBlank() }.joinToString(", "),
    )
}

/** [time] moved onto a multiple of [step] minutes, or cut to the whole minute when [step] is 0. */
fun rounded(time: ZonedDateTime, step: Int, way: Rounding = Rounding.NEAREST): ZonedDateTime {
    val minute = time.truncatedTo(ChronoUnit.MINUTES)
    if (step <= 0) return minute
    val hour = time.truncatedTo(ChronoUnit.HOURS)
    val steps = when (way) {
        // Halves go up.
        Rounding.NEAREST -> (ChronoUnit.SECONDS.between(hour, time) + step * 30L) / (step * 60L)
        Rounding.EARLIER -> minute.minute / step.toLong()
        Rounding.LATER -> (minute.minute + step - 1) / step.toLong()
    }
    return hour.plusMinutes(steps * step)
}

/** An event already in the calendar, as far as suggestions care. */
data class Past(val title: String, val description: String = "", val location: String = "", val minutes: Int = 0, val start: Long = 0)

private fun plain(html: String) = html
    .replace(Regex("(?i)<br\\s*/?>|</p>|</li>"), "\n")
    .replace(Regex("<[^>]*>"), "")
    .replace("&nbsp;", " ").replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&")

private fun byUse(values: List<String>): List<String> =
    values.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.map { it.key }

private fun named(title: String, preset: String) =
    title.trim().equals(preset.trim(), ignoreCase = true) || title.trim().startsWith("${preset.trim()} ", ignoreCase = true)

/**
 * What past events put in this field, one entry per event that had something. A description field is found by its
 * prefix ("w/"); a list without one is looked for only in this preset's own events, on lines with its separator.
 * A title field is what follows the preset's name ("Call Ana & Ben").
 */
fun uses(past: List<Past>, field: Field, presetName: String): List<Use> {
    val prefix = field.prefix.trim()
    val cut = field.separator.trim()
    fun values(tail: String): List<String> {
        val s = tail.trim().removeSuffix(field.suffix.trim())
        val parts = if (field.type != FieldType.LIST || cut.isEmpty()) listOf(s) else s.split(cut)
        return parts.map { it.trim() }.filter { it.isNotEmpty() && it.length <= 40 && "http" !in it }
    }
    return past.mapNotNull { p ->
        val own = named(p.title, presetName)
        val tails: List<String> = when (field.slot) {
            Slot.DESCRIPTION -> {
                val lines = plain(p.description).lines().map { it.trim() }
                if (prefix.isNotEmpty()) lines.filter { it.startsWith(prefix, ignoreCase = true) }.map { it.substring(prefix.length) }
                else if (own && cut.isNotEmpty() && field.type == FieldType.LIST) lines.filter { cut in it }
                else emptyList()
            }
            Slot.TITLE -> {
                val head = listOf(presetName.trim(), prefix).filter { it.isNotEmpty() }.joinToString(" ") + " "
                val title = p.title.trim()
                if (title.startsWith(head, ignoreCase = true)) listOf(title.substring(head.length)) else emptyList()
            }
            Slot.LOCATION -> {
                val l = p.location.trim()
                if (l.isNotEmpty() && (prefix.isEmpty() || l.startsWith(prefix))) listOf(l.removePrefix(prefix)) else emptyList()
            }
        }
        val found = tails.flatMap(::values).distinct()
        if (found.isEmpty()) null else Use(found, p.location.trim(), p.start, own)
    }
}

/** The field's past values, most common first; among equals the latest comes first, as [past] is newest first. */
fun suggestions(past: List<Past>, field: Field, presetName: String): List<String> =
    byUse(uses(past, field, presetName).flatMap { it.values })

/** Places this kind of event has been at, most common first. */
fun locations(past: List<Past>, presetName: String): List<String> = byUse(
    past.filter { it.title.trim().equals(presetName, ignoreCase = true) || it.title.startsWith("$presetName ", ignoreCase = true) }
        .map { it.location.trim() }.filter { it.isNotEmpty() },
)

/** A title that keeps coming back, offered as a new preset. */
data class Repeat(val title: String, val times: Int, val minutes: Int, val usesWith: Boolean)

private val TRAVEL_TITLE = Regex("(?i)^(travel to|take transit|walk (to|from)|flight|train) .*")

fun repeats(past: List<Past>, existing: List<Preset>): List<Repeat> {
    val taken = existing.map { it.name.lowercase() }.toSet()
    return past.filter { it.title.isNotBlank() && !TRAVEL_TITLE.matches(it.title) }
        .groupBy { it.title.trim().lowercase() }
        .filter { (key, v) -> v.size >= 3 && key !in taken }
        .map { (_, v) ->
            val lengths = v.map { it.minutes }.filter { it in 1..720 }.sorted()
            Repeat(
                v.first().title.trim(), v.size, lengths.getOrElse(lengths.size / 2) { 30 },
                v.count { plain(it.description).contains("w/ ") } * 3 >= v.size,
            )
        }
        .sortedByDescending { it.times }
}

/** Addresses the calendar's travel events name, to fill in a place with one tap. */
fun knownAddresses(past: List<Past>): List<String> {
    val fromTo = Regex("(?i)^(?:take transit|walk) from (.+?) to (.+)$")
    return byUse(past.flatMap { p -> fromTo.find(p.title.trim())?.let { listOf(it.groupValues[1], it.groupValues[2]) } ?: emptyList() })
}
