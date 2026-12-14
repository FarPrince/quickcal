@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class)

package dev.quickcal.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.m3e.*
import dev.quickcal.*

private val STEPS = listOf(0, 5, 10, 15, 30)

@Composable
fun SettingsScreen(vm: AppViewModel, open: (Page) -> Unit, back: () -> Unit) {
    val data = vm.data
    FormPage("Settings", back) {
        Label("Calendar")
        val labels = calendarLabels(vm.calendars)
        Dropdown("New events go to", labels[vm.calendarFor(null)?.id].orEmpty(), labels.values.toList(), { picked ->
            vm.update { it.copy(calendarId = labels.entries.first { e -> e.value == picked }.key) }
        })

        Label("\"Now\" rounds to (minutes)")
        Choice(STEPS.map { if (it == 0) "Exact" else "$it" }, STEPS.indexOf(data.roundMinutes).coerceAtLeast(0)) { i ->
            vm.update { it.copy(roundMinutes = STEPS[i]) }
        }
        if (data.roundMinutes > 0) Choice(Rounding.entries.map { it.label }, data.rounding.ordinal) { i ->
            vm.update { it.copy(rounding = Rounding.entries[i]) }
        }

        Label("Reminders")
        val usual = vm.usual[vm.calendarFor(null)?.id]
        ReminderPicker(data.eventReminder, { m -> vm.update { it.copy(eventReminder = m ?: NO_REMINDER) } }, label = "Events", usual = usual)
        ReminderPicker(data.travelReminder, { m -> vm.update { it.copy(travelReminder = m ?: NO_REMINDER) } }, label = "Travel", usual = usual)
        Explain("A preset can have its own, and you can change it while adding. Calendar default copies what events in that calendar usually have.")

        Label("Places")
        Column {
            data.places.forEachIndexed { i, place ->
                SegItem(
                    i, data.places.size, place.name, place.address.ifBlank { "No address yet" },
                    trailing = { Icon(Icons.Rounded.Edit, null) }, onClick = { open(Page.Place(place.id)) },
                )
            }
        }
        AssistChip({ open(Page.Place(null)) }, label = { Text("Add a place") }, leadingIcon = { Icon(Icons.Rounded.Add, null, Modifier.size(18.dp)) })

        Label("Text")
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Hide explanations", Modifier.weight(1f))
            HapticSwitch(data.hideExplanations, { on -> vm.update { it.copy(hideExplanations = on) } })
        }

        Explain(
            "Google Maps is read with no account or key. A trip lookup sends Google the two addresses and the time, and " +
                "what you type into an address or location box is sent for suggestions.",
        )
    }
}

/** One saved place: its name and address, and removing it. [id] is null for a new one. */
@Composable
fun PlaceScreen(vm: AppViewModel, id: String?, back: () -> Unit) {
    val place = remember(id) { id?.let { vm.place(it) } ?: Place(name = "") }
    var name by remember(place.id) { mutableStateOf(place.name) }
    var address by remember(place.id) { mutableStateOf(place.address) }
    var mapsName by remember(place.id) { mutableStateOf(place.mapsName) }
    val known = id != null
    val trips = vm.tripsUsing(place)
    val clash = vm.data.places.any { it.id != place.id && it.name.equals(name.trim(), ignoreCase = true) }
    FormPage(if (known) "Place" else "New place", back, bottom = {
        if (known) BigButton("Remove", { vm.deletePlace(place); back() }, tonal = true, destructive = true)
        BigButton("Save", {
            val saved = place.copy(name = name.trim(), address = address.trim(), mapsName = mapsName)
            vm.update { d ->
                d.copy(places = if (known) d.places.map { if (it.id == saved.id) saved else it } else d.places + saved)
            }
            back()
        }, enabled = name.isNotBlank() && !clash)
    }) {
        Input(name, { name = it }, "Name")
        // Typing over an address forgets Maps' name for the old one.
        AddressField(vm, address, { address = it; mapsName = "" }, "Address", onPick = { mapsName = it.name })
        // These come from the titles of Maps' own events, so they are its names too.
        Suggestions(knownAddresses(vm.past).filter { it != address }.take(4)) { address = it; mapsName = it }
        if (known && trips.isNotEmpty()) Hint("Removing it also removes ${trips.joinToString { it.name }}.")
    }
}
