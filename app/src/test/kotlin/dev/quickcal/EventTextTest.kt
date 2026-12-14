package dev.quickcal

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class EventTextTest {
    @Test fun peopleGoInTheDescriptionUnderTheNote() {
        val t = compose("Dinner", "Mensa", "Birthday", listOf(Field.with() to listOf("Ana", "Ben")))
        assertEquals(EventText("Dinner", "Birthday\n\nw/ Ana, Ben", "Mensa"), t)
    }

    @Test fun titleFieldsAndEmptyFields() {
        val t = compose("Call", "", "", listOf(Field.who() to listOf("Sudhi", "Julia"), Field.with() to emptyList()))
        assertEquals(EventText("Call Sudhi & Julia", "", ""), t)
    }

    @Test fun anyCharactersAroundAndBetween() {
        val f = Field(label = "Seats", prefix = "Seats: ", separator = " | ", suffix = ".")
        assertEquals("Seats: C10 | C11.", compose("Film", "", "", listOf(f to listOf("C10", "C11"))).description)
    }

    @Test fun nowRoundsToTheNearestStep() {
        fun at(h: Int, m: Int, s: Int = 0) = ZonedDateTime.of(2026, 12, 13, h, m, s, 0, ZoneId.of("Europe/Rome"))
        assertEquals(at(19, 15), rounded(at(19, 8), 15))
        assertEquals(at(19, 0), rounded(at(19, 7, 29), 15))
        assertEquals(at(19, 10), rounded(at(19, 8, 40), 5))
        assertEquals(at(19, 8), rounded(at(19, 8, 59), 0))
        assertEquals(at(20, 0), rounded(at(19, 58), 15))
    }

    @Test fun nowCanAlwaysGoEarlierOrLater() {
        fun at(h: Int, m: Int, s: Int = 0) = ZonedDateTime.of(2026, 12, 13, h, m, s, 0, ZoneId.of("Europe/Rome"))
        assertEquals(at(19, 0), rounded(at(19, 14), 15, Rounding.EARLIER))
        assertEquals(at(19, 15), rounded(at(19, 1), 15, Rounding.LATER))
        assertEquals(at(19, 0), rounded(at(19, 0, 40), 15, Rounding.LATER))
        assertEquals(at(20, 0), rounded(at(19, 41), 30, Rounding.LATER))
    }

    @Test fun olderDataLetsTravelFollowTheDefault() {
        val saved = defaults().let { d -> d.copy(presets = d.presets.map { if (it.kind == Kind.TRAVEL) it.copy(reminder = 10) else it }) }
        val old = JSONObject(saved.toJson()).apply { remove("travelReminder"); remove("eventReminder") }.toString()
        assertEquals(null, appDataFromJson(old).presets.first { it.kind == Kind.TRAVEL }.reminder)
        assertEquals(10, appDataFromJson(saved.toJson()).presets.first { it.kind == Kind.TRAVEL }.reminder)
    }

    private val past = listOf(
        Past("Dinner", "w/ Ana, Ben", "Trattoria", 60),
        Past("Lunch", "<p>w/ Ana</p>", "", 30),
        Past("Visit Turin", "w/ Ben<br> <br><a href=\"https://x\">https://x</a>", "", 0),
        Past("Call Sudhi & Julia", minutes = 60),
        Past("Call Sudhi", minutes = 45),
        Past("Dinner", "Seats", "Trattoria", 30),
        Past("Dinner", "", "Mensa", 120),
        Past("Travel to Home", minutes = 30), Past("Travel to Home", minutes = 30), Past("Travel to Home", minutes = 30),
    )

    @Test fun suggestsNamesFromEarlierEvents() {
        assertEquals(listOf("Ana", "Ben"), suggestions(past, Field.with(), "Dinner"))
        assertEquals(listOf("Sudhi", "Julia"), suggestions(past, Field.who(), "Call"))
        assertEquals(emptyList<String>(), suggestions(past, Field.list(), "Shopping"))
        assertEquals(listOf("Trattoria", "Mensa"), locations(past, "Dinner"))
    }

    @Test fun offersTitlesThatKeepComingBack() {
        val found = repeats(past, emptyList())
        assertEquals(listOf("Dinner"), found.map { it.title })
        assertEquals(60, found[0].minutes)
        assertEquals(emptyList<Repeat>(), repeats(past, listOf(Preset(name = "dinner"))))
    }

    @Test fun addressesFromTravelEvents() {
        val p = listOf(Past("Take transit from Zumbini 6 to Bocconi"), Past("Take transit from Bocconi to Zumbini 6"), Past("Walk from Zumbini 6 to Barber"))
        assertEquals("Zumbini 6", knownAddresses(p).first())
    }

    @Test fun dataSurvivesSaving() {
        val d = defaults().copy(rounding = Rounding.LATER, eventReminder = 5, travelReminder = NO_REMINDER, calendarId = 7, remembered = mapOf("a" to listOf("b")),
            hideExplanations = true, weights = mapOf("preset" to 2.5), added = listOf(4L),
            shortcuts = listOf(Shortcut("a", "dinner", Tap.OPEN, "Supper")))
            .let { it.copy(presets = it.presets.map { p -> p.copy(fields = p.fields + Field(label = "Where", type = FieldType.CHOICE, options = listOf("A", "B"), value = "B")) }) }
        assertEquals(d, appDataFromJson(d.toJson()))
    }
}
