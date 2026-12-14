package dev.quickcal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class GuesserTest {
    private val now = ZonedDateTime.of(2026, 12, 14, 20, 0, 0, 0, ZoneId.of("Europe/Rome"))
    private fun daysAgo(d: Long, hour: Int = 20) = now.minusDays(d).withHour(hour).toInstant().toEpochMilli()
    private fun dinner(who: String, ago: Long) = Past("Dinner", "w/ $who", "Mensa", 30, daysAgo(ago))

    // Ana at nearly every dinner, Ben at some, Cleo only at breakfast.
    private val past = listOf(
        dinner("Ana", 1), dinner("Ana, Ben", 2), dinner("Ana", 3), dinner("Ana, Ben", 5), dinner("Ana", 8), dinner("Ana", 9),
        Past("Breakfast", "w/ Cleo", "", 30, daysAgo(2, 8)), Past("Breakfast", "w/ Cleo", "", 30, daysAgo(4, 8)),
    )
    private val who = Field.with()
    private fun guesses(at: ZonedDateTime = now, weights: Map<String, Double> = emptyMap()) =
        guess(uses(past, who, "Dinner"), emptyList(), Situation(at), weights)

    @Test fun fillsInOnlyWhoNearlyAlwaysComes() {
        val g = guesses()
        assertEquals(listOf("Ana", "Ben", "Cleo"), g.map { it.value })
        assertTrue("${g[0].p}", g[0].sure)
        assertTrue("${g[1].p}", !g[1].sure && g[1].p > g[2].p)
    }

    @Test fun aGuessThatKeepsBeingChangedStopsBeingFilledIn() {
        var weights = emptyMap<String, Double>()
        repeat(20) { weights = learn(weights, guesses(weights = weights), listOf("Ben")) }
        val ana = guesses(weights = weights).first { it.value == "Ana" }
        assertTrue("${ana.p}", !ana.sure)
        assertTrue(weights.isNotEmpty())
    }

    @Test fun aGuessThatKeepsBeingTakenGetsSurer() {
        var weights = emptyMap<String, Double>()
        repeat(20) { weights = learn(weights, guesses(weights = weights), listOf("Ana")) }
        assertTrue(guesses(weights = weights)[0].p > guesses()[0].p)
    }

    @Test fun typingNarrowsToStartsThenLaterWords() {
        val g = guess(emptyList(), listOf("San Siro", "Sirani", "Nas"), Situation(now))
        assertEquals(listOf("Sirani", "San Siro"), matching(g, "sir").map { it.value })
    }

    @Test fun aListWithoutAPrefixIsReadFromItsOwnPreset() {
        val shop = listOf(Past("Shopping", "Milk / Eggs"), Past("Dinner", "Half / half"), Past("Shopping", "Bring a bag"))
        assertEquals(listOf("Milk", "Eggs"), suggestions(shop, Field.list(), "Shopping"))
    }

    @Test fun readsPlaceSuggestionsAndLeavesOutSearches() {
        val answer = GuesserTest::class.java.getResource("/maps-suggest.txt")!!.readText()
        val hits = parseSuggestions(answer)
        assertEquals(listOf("Via Roberto Sarfatti, 25", "Università Bocconi"), hits.map { it.name })
        assertEquals("Via Roberto Sarfatti, 25, Milano, Metropolitan City of Milan", hits[0].address)
        assertTrue("q=Via+S" in suggestUrl("Via S") && "%212i5" in suggestUrl("Via S"))
    }

    @Test fun calendarDefaultSaysWhatItWillBe() {
        assertEquals("Calendar default (30 min before, 1 day before)", dev.quickcal.ui.reminderLabel(CALENDAR_REMINDER, listOf(Alert(30, 1), Alert(1440, 2))))
        assertEquals("Calendar default (none)", dev.quickcal.ui.reminderLabel(CALENDAR_REMINDER, emptyList()))
        assertEquals("Calendar default", dev.quickcal.ui.reminderLabel(CALENDAR_REMINDER, listOf(DEFAULT_ALERT)))
    }
}
