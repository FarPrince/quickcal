package dev.quickcal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

/** Milano Centrale to Bocconi on a Monday morning, as the Google Maps page gave it. */
fun answer(): String = TransitTest::class.java.getResource("/maps-transit.txt")!!.readText()

class TransitTest {
    private val at = Instant.ofEpochSecond(1797231600)
    private fun epoch(s: Long) = Instant.ofEpochSecond(s)

    @Test fun dropsWhatHasLeftButKeepsThisMinute() {
        val now = at.plusSeconds(30)
        val start = at.epochSecond
        fun ride(leave: Long) = Route(listOf(Step(false, 600, line = "3")), epoch(leave), epoch(leave + 600))
        val walk = Route(listOf(Step(true, 300)), epoch(start - 600), epoch(start - 300))
        assertEquals(
            listOf(Route(walk.steps, now, now.plusSeconds(300)), ride(start), ride(start + 300)),
            upcoming(listOf(ride(start - 1), ride(start), ride(start + 300), walk), now),
        )
    }

    @Test fun readsTimesLinesAndStops() {
        val routes = parseRoutes(answer(), at)
        assertEquals(listOf(listOf("3", "9"), listOf("3")), routes.map { it.lines })
        val r = routes[0]
        assertEquals("Centrale Fs", r.boardAt)
        assertEquals(epoch(1797231645), r.leave)
        assertEquals(epoch(1797233356), r.arrive)
        assertEquals(29, r.minutes)
        assertTrue(r.takes(" 9 "))
    }

    @Test fun writesItTheWayMapsDoes() {
        assertEquals(
            listOf(
                "Walk 3 min (345 m)",
                "Take 3 San Donato from Centrale Fs, leaves every 5 min, get off at Porta Romana (11 min, 7 stops)",
                "Walk 2 min",
                "Take 9 P.Ta Genova M2 from P.Ta Romana M3, get off at Via Bocconi (6 min, 4 stops)",
                "Walk 5 min (354 m)",
                "Arrive at Bocconi",
                "LINK",
            ).joinToString("\n\n\n"),
            routeDescription(parseRoutes(answer(), at)[0], "Bocconi", "LINK"),
        )
    }

    @Test fun asksForNowOrALocalClockTime() {
        val rome = ZoneId.of("Europe/Rome")
        assertEquals("https://www.google.com/maps/dir/A%20%26%20B%2F1/C/data=!4m2!4m1!3e3?hl=en", directionsPage("A & B/1", "C", null, rome))
        // 08:00 in Rome goes as 08:00 UTC would.
        assertTrue("!2m3!6e0!7e2!8j1797235200!3e3" in directionsPage("A", "C", epoch(1797231600), rome))
        assertTrue("origin=A+%26+B" in mapsLink("A & B", "C"))
    }

    @Test fun nothingFoundIsEmptyButAMovedPageSaysSo() {
        assertEquals(emptyList<Route>(), parseRoutes(")]}'\n[[null,null]]", at))
        assertThrows(IllegalStateException::class.java) { parseRoutes(")]}'\n[[null,[[[],[[null,[[[]]]]]]]]]", at) }
    }
}
