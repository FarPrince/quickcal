package dev.quickcal

import android.Manifest
import android.app.Application
import android.content.ContentProvider
import android.content.ContentUris
import android.content.ContentValues
import android.content.pm.ShortcutManager
import dev.quickcal.ui.ICONS
import android.database.Cursor
import android.database.MatrixCursor
import android.graphics.Bitmap
import android.net.Uri
import android.os.Looper
import android.provider.CalendarContract
import android.provider.CalendarContract.Calendars
import android.provider.CalendarContract.Events
import android.provider.CalendarContract.Reminders
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.activity.ComponentActivity
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.layout.size
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import dev.m3e.M3ETheme
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.Duration
import java.time.Instant

/** The phone's calendar, as much of it as the app uses. */
class FakeCalendar : ContentProvider() {
    val events = linkedMapOf<Long, ContentValues>()
    val reminders = mutableListOf<ContentValues>()
    private var next = 100L
    /** Minutes before, on every event already there. */
    var habit = listOf<Int>()
    /** How many more dinners with Ana there were lately. */
    var dinners = 0
    override fun onCreate() = true
    override fun getType(uri: Uri): String? = null
    override fun update(uri: Uri, v: ContentValues?, s: String?, a: Array<out String>?) = 0

    override fun query(uri: Uri, projection: Array<out String>?, s: String?, a: Array<out String>?, order: String?): Cursor {
        val cols = projection!!
        val c = MatrixCursor(cols)
        val old = listOf(
            Triple("Dinner", "w/ Ben, Ana", "Trattoria"), Triple("Dinner", "w/ Ana", "Trattoria"), Triple("Lunch", "w/ Cleo", ""),
        ).map { Triple(it.first, it.second, it.third) to 0L } +
            (1..dinners).map { Triple("Dinner", "w/ Ana", "Trattoria") to System.currentTimeMillis() - it * 86_400_000L }
        val rows: List<Map<String, Any?>> = if (uri.path!!.contains("reminders")) old.indices.flatMap { i ->
            habit.map { mapOf(Reminders.EVENT_ID to i + 1L, Reminders.MINUTES to it, Reminders.METHOD to Reminders.METHOD_ALERT) }
        } else if (uri.path!!.contains("calendars")) listOf(
            mapOf(Calendars._ID to 1L, Calendars.CALENDAR_DISPLAY_NAME to "me@gmail.com", Calendars.ACCOUNT_NAME to "me@gmail.com", Calendars.CALENDAR_COLOR to 0, Calendars.IS_PRIMARY to 1),
        ) else old.mapIndexed { i, (event, start) ->
            mapOf(
                Events._ID to i + 1L, Events.TITLE to event.first, Events.DESCRIPTION to event.second,
                Events.EVENT_LOCATION to event.third, Events.DTSTART to start, Events.DTEND to start + 1_800_000L,
            )
        }
        rows.forEach { row -> c.addRow(cols.map { row[it] }) }
        return c
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri {
        if (uri.path!!.contains("reminders")) { reminders += values!!; return ContentUris.withAppendedId(uri, 1) }
        events[++next] = values!!
        return ContentUris.withAppendedId(uri, next)
    }

    override fun delete(uri: Uri, s: String?, a: Array<out String>?): Int = if (events.remove(ContentUris.parseId(uri)) != null) 1 else 0
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ScreensTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()

    private val app: Application = ApplicationProvider.getApplicationContext()
    private lateinit var calendar: FakeCalendar
    private lateinit var vm: AppViewModel

    @Before fun start() {
        app.getSharedPreferences("quickcal", 0).edit().clear().commit()
        calendar = Robolectric.setupContentProvider(FakeCalendar::class.java, CalendarContract.AUTHORITY)
        shadowOf(app).grantPermissions(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR)
        vm = AppViewModel(app)
    }

    private fun show() {
        ui.setContent { M3ETheme(dynamic = false) { androidx.compose.material3.Surface { App(vm) } } }
        ui.waitUntil(5000) { vm.calendars.isNotEmpty() }
    }

    private fun shot(name: String) {
        ui.waitForIdle()
        save(name, ui.onRoot().captureToImage().asAndroidBitmap())
    }

    private fun save(name: String, bitmap: Bitmap) {
        val dir = File("build/screens").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun added(n: Int = 1) {
        ui.waitUntil(5000) { shadowOf(Looper.getMainLooper()).idle(); calendar.events.size == n }
    }

    /** The reminder row is written just after its event. */
    private fun reminded(): Int {
        ui.waitUntil(5000) { shadowOf(Looper.getMainLooper()).idle(); calendar.reminders.isNotEmpty() }
        return calendar.reminders.single().getAsInteger("minutes")
    }

    @Test fun oneTapAddsItNowAndUndoTakesItBack() {
        show()
        shot("home")
        ui.onNodeWithContentDescription("Add Dinner now").performClick()
        added()
        val e = calendar.events.values.single()
        assertEquals("Dinner", e.getAsString(Events.TITLE))
        assertEquals(30 * 60_000L, e.getAsLong(Events.DTEND) - e.getAsLong(Events.DTSTART))
        assertEquals("on a quarter hour", 0L, e.getAsLong(Events.DTSTART) % (15 * 60_000L))
        ui.waitUntil(5000) { ui.onAllNodesWithText("Undo").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("Undo").performClick()
        ui.waitUntil(5000) { calendar.events.isEmpty() }
    }

    @Test fun fillInWhoBeforeAdding() {
        show()
        ui.onNodeWithText("Dinner").performClick()
        ui.onNodeWithText("Ben").performScrollTo().performClick()
        // Typed but not confirmed still counts.
        ui.onNodeWithText("Add with").performScrollTo().performTextInput("Mia")
        shot("add")
        ui.onNode(hasText("Add · ", substring = true) and hasClickAction()).performClick()
        added()
        assertEquals("w/ Ben, Mia", calendar.events.values.single().getAsString(Events.DESCRIPTION))
        assertEquals(listOf("Ben", "Mia"), vm.data.remembered.values.single())
    }

    @Test fun pickALineAndItIsWrittenLikeMaps() {
        fillAddresses()
        vm.lookUp = { _, _, _ -> leavingIn(10) }
        show()
        ui.onNodeWithText("Home → Bocconi").performScrollTo().performClick()
        ui.waitUntil(5000) { ui.onAllNodesWithText("3 → 9", substring = true).fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("Preferred line or bus (optional)").performTextInput("9")
        shot("travel")
        ui.onNode(hasText("Add · leave", substring = true) and hasClickAction()).performClick()
        added()
        val e = calendar.events.values.single()
        assertEquals("Travel to Bocconi", e.getAsString(Events.TITLE))
        assertEquals("Centrale Fs", e.getAsString(Events.EVENT_LOCATION))
        val text = e.getAsString(Events.DESCRIPTION)
        assert(text.startsWith("Walk 3 min (345 m)\n\n\nTake 3 San Donato")) { text }
        assertEquals(10, reminded())
        assertEquals("9", vm.preset("home-uni")!!.line)
    }

    private fun fillAddresses() = vm.update { d ->
        d.copy(places = d.places.map { if (it.address.isBlank()) it.copy(address = "${it.name} street 1") else it })
    }

    /** The recorded answer, moved so that its first departure is [minutes] from now; negative is in the past. */
    private fun leavingIn(minutes: Long): List<Route> {
        val found = parseRoutes(answer(), Instant.now())
        val by = Duration.between(found.minOf { it.leave }, Instant.now().plusSeconds(minutes * 60))
        return found.map { it.copy(leave = it.leave.plus(by), arrive = it.arrive.plus(by)) }
    }

    @Test fun travelNeverAddsOneThatHasLeft() {
        fillAddresses()
        val gone = leavingIn(-30).first()
        val ahead = leavingIn(20).first()
        vm.lookUp = { _, _, _ -> listOf(gone, ahead) }
        show()
        ui.onNodeWithContentDescription("Add the next Home → Bocconi").performScrollTo().performClick()
        added()
        assertEquals(ahead.leave.toEpochMilli(), calendar.events.values.single().getAsLong(Events.DTSTART))

        vm.lookUp = { _, _, _ -> listOf(gone) }
        ui.onNodeWithContentDescription("Add the next Home → Bocconi").performSemanticsAction(SemanticsActions.OnClick)
        waitFor("has already left")
        assertEquals(1, calendar.events.size)
    }

    private fun Route.shifted(minutes: Long) = copy(leave = leave.plusSeconds(minutes * 60), arrive = arrive.plusSeconds(minutes * 60))
    private fun row(r: Route) = "${r.leave.local().hm()} – ${r.arrive.local().hm()}"
    private fun listed(r: Route) = ui.onAllNodesWithText(row(r), substring = true).fetchSemanticsNodes().isNotEmpty()

    /** Opens the trip's page on [found], then lets twenty minutes go by. */
    private fun openTripAndWait(vararg found: Route) {
        fillAddresses()
        vm.lookUp = { _, _, _ -> found.toList() }
        show()
        ui.onNodeWithText("Home → Bocconi").performScrollTo().performClick()
        ui.waitUntil(5000) { listed(found.first()) }
        vm.clock = { Instant.now().plusSeconds(20 * 60) }
    }

    @Test fun travelPageRefusesOneThatHasLeft() {
        val soon = leavingIn(10).first()
        val next = soon.shifted(30)
        openTripAndWait(soon, next)
        val add = ui.onNode(hasText("Add · leave", substring = true) and hasClickAction())
        add.performClick()
        waitFor("That one has left")
        assertEquals(0, calendar.events.size)
        assert(!listed(soon) && listed(next))
        add.performSemanticsAction(SemanticsActions.OnClick)
        added()
        assertEquals(next.leave.toEpochMilli(), calendar.events.values.single().getAsLong(Events.DTSTART))
    }

    @Test fun laterDeparturesDropsThoseThatHaveLeft() {
        val soon = leavingIn(10).first()
        val next = soon.shifted(30)
        val last = soon.shifted(60)
        openTripAndWait(soon, next)
        vm.lookUp = { _, _, _ -> listOf(last) }
        ui.onNodeWithText("Later departures").performScrollTo().performClick()
        ui.waitUntil(5000) { listed(last) }
        assert(!listed(soon) && listed(next))
    }

    @Test fun oneTapTravelNeverSwapsInAnotherLine() {
        fillAddresses()
        vm.lookUp = { _, _, _ -> leavingIn(10) }
        vm.savePreset(vm.preset("home-uni")!!.copy(line = "91"))
        show()
        ui.onNodeWithContentDescription("Add the next Home → Bocconi").performScrollTo().performClick()
        ui.waitUntil(5000) { ui.onAllNodesWithText("No 91", substring = true).fetchSemanticsNodes().isNotEmpty() }
        assertEquals(0, calendar.events.size)
        vm.savePreset(vm.preset("home-uni")!!.copy(line = "9"))
        // The message just shown can lie over the button, so press it directly rather than by touch.
        ui.onNodeWithContentDescription("Add the next Home → Bocconi").performSemanticsAction(SemanticsActions.OnClick)
        added()
        assertEquals("Travel to Bocconi", calendar.events.values.single().getAsString(Events.TITLE))
    }

    @Test fun remindersAndRoundingFollowSettings() {
        show()
        ui.onNodeWithContentDescription("Settings").performClick()
        ui.onNodeWithText("30").performScrollTo().performClick()
        ui.onNodeWithText("Later").performScrollTo().performClick()
        ui.onNodeWithText("Events").performScrollTo().performClick()
        ui.onNodeWithText("15 min before").performClick()
        shot("settings")
        ui.onNodeWithContentDescription("Back").performClick()
        ui.onNodeWithContentDescription("Add Lunch now").performScrollTo().performClick()
        added()
        assertEquals(15, reminded())
        assertEquals("on a half hour", 0L, calendar.events.values.single().getAsLong(Events.DTSTART) % (30 * 60_000L))
        assert(calendar.events.values.single().getAsLong(Events.DTSTART) >= System.currentTimeMillis() - 60_000)
    }

    @Test fun aPresetOrOneEventCanDiffer() {
        vm.update { it.copy(eventReminder = 30) }
        vm.savePreset(vm.preset("gym")!!.copy(reminder = NO_REMINDER))
        show()
        ui.onNodeWithText("Dinner").performScrollTo().performClick()
        ui.onNodeWithText("30 min before").performScrollTo().performClick()
        ui.onNodeWithText("1 h before").performClick()
        ui.onNode(hasText("Add · ", substring = true) and hasClickAction()).performClick()
        added()
        assertEquals(60, reminded())
        calendar.reminders.clear()
        // The message just shown can lie over the button, so press it directly rather than by touch.
        ui.onNodeWithContentDescription("Add Gym now").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        added(2)
        ui.waitUntil(5000) { ui.onAllNodesWithText("Gym · ", substring = true).fetchSemanticsNodes().isNotEmpty() }
        assertEquals(0, calendar.reminders.size)
    }

    @Config(sdk = [36], qualifiers = "w411dp-h891dp-night-xxhdpi")
    @Test fun dark() {
        show()
        shot("home-dark")
    }

    private fun waitFor(text: String) =
        ui.waitUntil(5000) { shadowOf(Looper.getMainLooper()).idle(); ui.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }

    @Test fun removingAPlaceTakesItsTripsAndUndoBringsThemBack() {
        show()
        val before = vm.data
        ui.onNodeWithContentDescription("Settings").performClick()
        ui.onNodeWithText("Home").performScrollTo().performClick()
        shot("remove-place")
        ui.onNodeWithText("Removing it also removes", substring = true).assertExists()
        ui.onNodeWithText("Remove").performClick()
        ui.waitForIdle()
        assertEquals(listOf("work", "uni"), vm.data.places.map { it.id })
        assertEquals(0, vm.data.presets.count { it.from == "home" || it.to == "home" })
        waitFor("Home removed with 4 trips")
        ui.onNodeWithText("Undo").performSemanticsAction(SemanticsActions.OnClick)
        ui.waitForIdle()
        assertEquals(before.places, vm.data.places)
        assertEquals(before.presets, vm.data.presets)
    }

    @Test fun addressesDropDownAsYouType() {
        val asked = mutableListOf<String>()
        vm.searchPlaces = { asked += it; listOf(PlaceHit("Via Roberto Sarfatti, 25, Milan", "Via Roberto Sarfatti, 25", "Milan")) }
        show()
        ui.onNodeWithContentDescription("Settings").performClick()
        ui.onNodeWithText("Home").performScrollTo().performClick()
        ui.onNode(hasText("Address") and hasSetTextAction()).performTextInput("via sarf")
        waitFor("Via Roberto Sarfatti, 25")
        shot("address")
        ui.onNodeWithText("Via Roberto Sarfatti, 25").performClick()
        ui.onNodeWithText("Save").performClick()
        ui.waitForIdle()
        assertEquals("Via Roberto Sarfatti, 25, Milan", vm.place("home")!!.address)
        assertEquals(listOf("via sarf"), asked)
    }

    @Test fun dropdownAndTextFieldsWriteThemselves() {
        val where = Field("where", "Where", type = FieldType.CHOICE, options = listOf("Mensa", "Sushi bar"), value = "Mensa", slot = Slot.LOCATION)
        val note = Field("note", "Note", type = FieldType.TEXT, value = "Bring cash")
        vm.savePreset(vm.preset("dinner")!!.copy(fields = listOf(where, note)))
        show()
        ui.onNodeWithContentDescription("Add Dinner now").performClick()
        added()
        assertEquals("Mensa", calendar.events.values.single().getAsString(Events.EVENT_LOCATION))
        assertEquals("Bring cash", calendar.events.values.single().getAsString(Events.DESCRIPTION))
        ui.onNodeWithText("Dinner").performClick()
        ui.onAllNodesWithText("Mensa").onFirst().performScrollTo().performClick()
        ui.onNodeWithText("Sushi bar").performClick()
        ui.onNode(hasText("Text for note") and hasSetTextAction()).performScrollTo().performTextReplacement("Window seat")
        shot("fields")
        ui.onNode(hasText("Add · ", substring = true) and hasClickAction()).performClick()
        added(2)
        val last = calendar.events.values.last()
        assertEquals("Sushi bar", last.getAsString(Events.EVENT_LOCATION))
        assertEquals("Window seat", last.getAsString(Events.DESCRIPTION))
    }

    @Test fun whoNearlyAlwaysComesIsFilledIn() {
        calendar.dinners = 6
        show()
        ui.waitUntil(5000) { vm.past.size > 3 }
        ui.onNodeWithText("Dinner").performClick()
        waitFor("Filled in from what you usually add.")
        shot("add")
        ui.onNode(hasText("Add · ", substring = true) and hasClickAction()).performClick()
        added()
        assertEquals("w/ Ana", calendar.events.values.single().getAsString(Events.DESCRIPTION))
    }

    @Test fun calendarDefaultCopiesWhatItsEventsHave() {
        calendar.habit = listOf(30)
        vm.update { it.copy(eventReminder = CALENDAR_REMINDER) }
        show()
        ui.waitUntil(5000) { shadowOf(Looper.getMainLooper()).idle(); vm.usual.isNotEmpty() }
        ui.onNodeWithContentDescription("Settings").performClick()
        ui.onNodeWithText("Calendar default (30 min before)").assertExists()
        ui.onNodeWithContentDescription("Back").performClick()
        ui.onNodeWithContentDescription("Add Dinner now").performClick()
        assertEquals(30, reminded())
        assertEquals(Reminders.METHOD_ALERT, calendar.reminders.single().getAsInteger(Reminders.METHOD))
    }

    @Test fun explanationsCanBeHidden() {
        show()
        ui.onNodeWithContentDescription("Settings").performClick()
        ui.onNodeWithText("Google Maps is read", substring = true).assertExists()
        ui.onNode(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch)).performScrollTo().performClick()
        ui.waitForIdle()
        shot("settings-bare")
        ui.onNodeWithText("Google Maps is read", substring = true).assertDoesNotExist()
        ui.onNodeWithText("A preset can have its own", substring = true).assertDoesNotExist()
        assertEquals(true, vm.data.hideExplanations)
    }

    private val launcher get() = app.getSystemService(ShortcutManager::class.java)
    private fun published() = launcher.dynamicShortcuts.sortedBy { it.rank }.map { it.shortLabel.toString() }

    @Test fun shortcutsAreChosenInSettings() {
        show()
        ui.onNodeWithContentDescription("Settings").performClick()
        ui.onNodeWithText("Add a shortcut").performScrollTo().performClick()
        ui.onNodeWithText("Breakfast").performClick()
        ui.onNodeWithText("Dinner").performClick()
        ui.onNode(hasText("Name (", substring = true) and hasSetTextAction()).performTextInput("Supper")
        shot("shortcut")
        ui.onNodeWithText("Save").performClick()
        ui.waitForIdle()
        assertEquals(listOf("Supper"), published())
        val s = vm.data.shortcuts.single()
        assertEquals("dinner", s.preset)
        assertEquals(s.id, launcher.dynamicShortcuts.single().intent!!.getStringExtra("shortcut"))

        vm.saveShortcut(Shortcut(preset = "lunch", tap = Tap.OPEN))
        ui.waitForIdle()
        ui.onNodeWithContentDescription("Move Lunch up").performScrollTo()
        shot("shortcuts")
        ui.onNodeWithContentDescription("Move Lunch up").performClick()
        ui.waitForIdle()
        assertEquals(listOf("Lunch", "Supper"), published())

        // A deleted preset takes its shortcut off the launcher, and Undo puts it back.
        vm.deletePreset(vm.preset("dinner")!!)
        assertEquals(listOf("Lunch"), published())
        assertEquals(1, vm.data.shortcuts.size)
        waitFor("Undo")
        ui.onNodeWithText("Undo").performSemanticsAction(SemanticsActions.OnClick)
        ui.waitForIdle()
        assertEquals(listOf("Lunch", "Supper"), published())
    }

    @Test fun aTappedShortcutAddsOrOpens() {
        vm.saveShortcut(Shortcut("add", "dinner"))
        vm.saveShortcut(Shortcut("open", "lunch", Tap.OPEN))
        // The intent the launcher fires, as it would arrive with the app closed.
        val tapped = launcher.dynamicShortcuts.first { it.id == "add" }.intent!!
        Robolectric.buildActivity(ShortcutActivity::class.java, tapped).create()
        assertEquals(MainActivity::class.java.name, shadowOf(app).nextStartedActivity.component!!.className)
        show()
        added()
        assertEquals("Dinner", calendar.events.values.single().getAsString(Events.TITLE))
        Launch.pending.value = "open"
        ui.waitForIdle()
        ui.onNodeWithText("Add · ", substring = true).assertExists()
        assertEquals(1, calendar.events.size)
    }

    @Test fun iconsAreThePresetsBadge() {
        save("shortcut-icon", shortcutIcon(app, vm.preset("dinner")!!))
        // Every icon a preset can have draws something.
        ICONS.keys.forEach { name ->
            val bitmap = shortcutIcon(app, vm.preset("dinner")!!.copy(icon = name))
            val corner = bitmap.getPixel(0, 0)
            val pixels = IntArray(bitmap.width * bitmap.height).also { bitmap.getPixels(it, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height) }
            assert(pixels.any { it != corner }) { name }
        }
    }

    @Test fun otherPages() {
        show()
        ui.onNodeWithContentDescription("Settings").performClick()
        shot("settings")
        ui.onNodeWithContentDescription("Back").performClick()
        ui.onNodeWithText("New preset").performClick()
        shot("new-preset")
        ui.onNodeWithContentDescription("Back").performClick()
        ui.onNodeWithText("Dinner").performTouchInput { longClick() }
        shot("edit")
        ui.onNodeWithText("Save").performClick()
    }

    /** The README pictures: every one is the same fixed-size phone frame, with invented place names. */
    @Test fun readmeShots() {
        vm.update { d ->
            d.copy(
                places = d.places.map { if (it.id == "uni") it.copy(name = "Campus", address = "Sample Campus") else it },
                presets = d.presets.map { it.copy(name = it.name.replace("Bocconi", "Campus")) },
            )
        }
        ui.setContent {
            M3ETheme(dynamic = false) {
                androidx.compose.material3.Surface(Modifier.size(411.dp, 891.dp).testTag("frame")) { App(vm) }
            }
        }
        ui.waitUntil(5000) { vm.calendars.isNotEmpty() }
        fun frame(name: String) {
            ui.waitForIdle()
            save(name, ui.onNodeWithTag("frame").captureToImage().asAndroidBitmap())
        }
        frame("readme-home")
        ui.onNodeWithText("Dinner").performClick()
        frame("readme-new-event")
        ui.onNodeWithContentDescription("Back").performClick()
        ui.onNodeWithText("Dinner").performTouchInput { longClick() }
        frame("readme-edit-preset")
    }
}
