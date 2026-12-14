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
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.m3e.*
import dev.quickcal.*

private val STEPS = listOf(0, 5, 10, 15, 30)

@Composable
fun SettingsScreen(vm: AppViewModel, back: () -> Unit) {
    var editing by remember { mutableStateOf<Place?>(null) }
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
        ReminderPicker(data.eventReminder, { m -> vm.update { it.copy(eventReminder = m ?: NO_REMINDER) } }, label = "Events")
        ReminderPicker(data.travelReminder, { m -> vm.update { it.copy(travelReminder = m ?: NO_REMINDER) } }, label = "Travel")
        Hint("A preset can have its own, and you can change it while adding.")

        Label("Places")
        Column {
            data.places.forEachIndexed { i, place ->
                SegItem(
                    i, data.places.size, place.name, place.address.ifBlank { "No address yet" },
                    trailing = { Icon(Icons.Rounded.Edit, null) }, onClick = { editing = place },
                )
            }
        }
        AssistChip({ editing = Place(name = "") }, label = { Text("Add a place") }, leadingIcon = { Icon(Icons.Rounded.Add, null, Modifier.size(18.dp)) })

        Label("Google Maps")
        Hint(
            "Departures are read from the Google Maps website, with no account or key. A lookup sends Google the two " +
                "addresses and the time.",
        )
    }

    editing?.let { place ->
        var name by remember(place.id) { mutableStateOf(place.name) }
        var address by remember(place.id) { mutableStateOf(place.address) }
        val known = data.places.any { it.id == place.id }
        val used = data.presets.any { it.from == place.id || it.to == place.id }
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text(if (known) "Place" else "New place") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Input(name, { name = it }, "Name")
                    Input(address, { address = it }, "Address")
                    Suggestions(knownAddresses(vm.past).filter { it != address }.take(4)) { address = it }
                }
            },
            confirmButton = {
                val clash = data.places.any { it.id != place.id && it.name.equals(name.trim(), ignoreCase = true) }
                Button(shapes = ButtonDefaults.shapes(), enabled = name.isNotBlank() && !clash, onClick = {
                    val saved = place.copy(name = name.trim(), address = address.trim())
                    vm.update { d ->
                        d.copy(places = if (known) d.places.map { if (it.id == saved.id) saved else it } else d.places + saved)
                    }
                    editing = null
                }) { Text("Save") }
            },
            dismissButton = {
                Row {
                    // A place a trip still uses can't go.
                    if (known && !used) TextButton(shapes = ButtonDefaults.shapes(), onClick = {
                        vm.update { d -> d.copy(places = d.places.filterNot { it.id == place.id }) }
                        editing = null
                    }) { Text("Remove", color = MaterialTheme.colorScheme.error) }
                    TextButton(shapes = ButtonDefaults.shapes(), onClick = { editing = null }) { Text("Cancel") }
                }
            },
        )
    }
}
