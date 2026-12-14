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
        val r = parseRoutes(answer(), at)[0]
        assertEquals("Take transit from Centrale to Bocconi", routeTitle(r, "Centrale", "Bocconi"))
        assertEquals("3, Centrale Fs to Porta Romana, 8:03 AM - 8:13 AM\n9, P.Ta Romana M3 to Via Bocconi, 8:19 AM - 8:24 AM\n\nLINK", routeDescription(r, "LINK", false, ZoneId.of("Europe/Rome")))
        val html = routeDescription(r, "https://x/?a=1&b=2", true, ZoneId.of("Europe/Rome"))
        assertTrue(html, html.endsWith("<br><br><a href=\"https://x/?a=1&amp;b=2\">Google Maps directions</a>"))
    }

    @Test fun aWalkIsNotCalledTransit() {
        val walk = Route(listOf(Step(true, 600)), at, at.plusSeconds(600))
        assertEquals("Walk from A to B", routeTitle(walk, "A", "B"))
        assertEquals("LINK", routeDescription(walk, "LINK", false))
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
