@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package dev.quickcal.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import dev.m3e.*
import dev.quickcal.*

/** Makes or changes a preset. */
@Composable
fun EditScreen(vm: AppViewModel, presetId: String?, back: () -> Unit) {
    var p by remember { mutableStateOf(presetId?.let { vm.preset(it) } ?: Preset(name = "")) }
    var editing by remember { mutableStateOf<Field?>(null) }
    val new = presetId == null
    val places = vm.data.places

    FormPage(
        if (new) "New preset" else "Edit preset", back,
        bottom = {
            if (!new) {
                FilledTonalIconButton(
                    onClick = { vm.preset(p.id)?.let { vm.deletePreset(it) }; back(); back() },
                    modifier = Modifier.size(56.dp), shapes = IconButtonDefaults.shapes(),
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer, contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    ),
                ) { Icon(Icons.Rounded.Delete, "Delete preset") }
            }
            BigButton("Save", icon = Icons.Rounded.Check, enabled = p.name.isNotBlank() && (p.kind == Kind.EVENT || (p.from.isNotEmpty() && p.to.isNotEmpty() && p.from != p.to)), onClick = {
                vm.savePreset(p.copy(name = p.name.trim()))
                back()
            })
        },
    ) {
        if (new) Choice(listOf("Event", "Travel"), p.kind.ordinal) { i ->
            val travel = i == Kind.TRAVEL.ordinal
            p = p.copy(kind = Kind.entries[i], icon = if (travel) "transit" else "event", reminder = null)
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            PresetBadge(p.icon, p.color, 56.dp)
            Input(p.name, { p = p.copy(name = it) }, "Name")
        }

        if (new && p.kind == Kind.EVENT) {
            val often = repeats(vm.past, vm.data.presets).take(8)
            if (often.isNotEmpty()) {
                Label("From your calendar")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    often.forEach { r ->
                        SuggestionChip(
                            { p = p.copy(name = r.title, minutes = r.minutes, fields = if (r.usesWith) listOf(Field.with()) else emptyList()) },
                            label = { Text("${r.title} · ${r.times}×", maxLines = 1) }, shape = CircleShape,
                        )
                    }
                }
            }
        }

        if (p.kind == Kind.TRAVEL) {
            val names = places.map { it.name }
            Dropdown("From", vm.place(p.from)?.name.orEmpty(), names, { n -> p = p.copy(from = places.first { it.name == n }.id) })
            Dropdown("To", vm.place(p.to)?.name.orEmpty(), names, { n -> p = p.copy(to = places.first { it.name == n }.id) })
            Explain("Add places and their addresses in Settings.")
            Input(p.line, { p = p.copy(line = it) }, "Preferred line or bus (optional)")
        } else {
            Label("Length")
            DurationPicker(p.minutes) { p = p.copy(minutes = it) }
            AddressField(vm, p.location, { p = p.copy(location = it) }, "Location (optional)")
            Input(p.description, { p = p.copy(description = it) }, "Description (optional)", lines = 2)

            Label("Fields to fill in")
            if (p.fields.isNotEmpty()) Column {
                p.fields.forEachIndexed { i, f ->
                    SegItem(
                        i, p.fields.size, f.label, "${f.sample()} → ${f.slot.label.lowercase()}",
                        trailing = { Icon(Icons.Rounded.Edit, null) }, onClick = { editing = f },
                    )
                }
            }
            AddFieldChips { p = p.copy(fields = p.fields + it) }
        }

        Label("Look")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ICONS.keys.forEach { key ->
                Box(
                    Modifier.size(48.dp).clip(CircleShape)
                        .background(if (p.icon == key) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
                        .clickable { p = p.copy(icon = key) },
                    contentAlignment = Alignment.Center,
                ) { Icon(ICONS.getValue(key), key) }
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            PALETTE.forEachIndexed { i, c ->
                Box(
                    Modifier.size(40.dp).clip(CircleShape).background(Color(c))
                        .border(if (p.color == c) 3.dp else 0.dp, if (p.color == c) MaterialTheme.colorScheme.onSurface else Color.Transparent, CircleShape)
                        .clickable(onClickLabel = "Colour ${i + 1}") { p = p.copy(color = c) },
                )
            }
        }

        Label("Calendar")
        val labels = calendarLabels(vm.calendars)
        Dropdown("Calendar", p.calendarId?.let { labels[it] } ?: "Default", listOf("Default") + labels.values, { picked ->
            p = p.copy(calendarId = labels.entries.firstOrNull { it.value == picked }?.key)
        })
        ReminderPicker(p.reminder, { p = p.copy(reminder = it) }, default = if (p.kind == Kind.TRAVEL) vm.data.travelReminder else vm.data.eventReminder, usual = vm.usual[vm.calendarFor(p)?.id])
    }

    editing?.let { f ->
        FieldDialog(
            f, onSave = { n -> p = p.copy(fields = p.fields.map { if (it.id == n.id) n else it }) }, onDismiss = { editing = null },
            onDelete = { p = p.copy(fields = p.fields.filterNot { it.id == f.id }) },
        )
    }
}
