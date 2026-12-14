@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package dev.quickcal.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.m3e.*
import dev.quickcal.*
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

private val DAY = DateTimeFormatter.ofPattern("EEE d MMM")

/** A preset being filled in before it goes into the calendar. */
@Composable
fun AddScreen(vm: AppViewModel, presetId: String, open: (Page) -> Unit, back: () -> Unit) {
    val preset = vm.preset(presetId) ?: return
    var title by remember { mutableStateOf(preset.name) }
    var location by remember { mutableStateOf(preset.location) }
    var note by remember { mutableStateOf(preset.description) }
    var minutes by remember { mutableIntStateOf(preset.minutes) }
    var fields by remember { mutableStateOf(preset.fields) }
    val values = remember { mutableStateMapOf<String, List<String>>() }
    // Text still in a field's box counts too: it is easy to type a name and press Add.
    val typed = remember { mutableStateMapOf<String, String>() }
    var picking by remember { mutableStateOf(false) }
    val opened = remember { vm.now() }
    var date by remember { mutableStateOf(opened.toLocalDate()) }
    var time by remember { mutableStateOf(opened.toLocalTime()) }
    var dayDialog by remember { mutableStateOf(false) }
    var timeDialog by remember { mutableStateOf(false) }
    var calendarId by remember { mutableStateOf<Long?>(null) }
    var editing by remember { mutableStateOf<Field?>(null) }
    var reminder by remember { mutableIntStateOf(vm.data.reminderFor(preset)) }
    /** Fields the model filled in, to say so under them. */
    var guessed by remember { mutableStateOf(setOf<String>()) }

    fun chosen(f: Field) = values[f.id] ?: f.fixed()
    fun filled(f: Field): List<String> {
        val box = if (f.type == FieldType.LIST) typed[f.id].orEmpty() else ""
        return (chosen(f) + box).map { it.trim() }.filter { it.isNotEmpty() }.distinct()
    }
    val start: ZonedDateTime = if (picking) ZonedDateTime.of(date, time, ZoneId.systemDefault()) else vm.now()
    val end = start.plusMinutes(minutes.toLong())
    val text = compose(title, location, note, fields.map { it to filled(it) })
    val calendar = vm.calendars.firstOrNull { it.id == calendarId } ?: vm.calendarFor(preset)
    fun guesses(f: Field, time: ZonedDateTime = start) = vm.guesses(f, preset, Situation(time, location, filled(f)))

    // Fill in what is nearly certain. A field already set, even to nothing, is left as it is.
    LaunchedEffect(vm.past, fields) {
        fields.forEach { f ->
            if (values[f.id] != null || !typed[f.id].isNullOrEmpty() || f.fixed().isNotEmpty()) return@forEach
            var sure = guesses(f).filter { it.sure }.map { it.value }
            if (f.type == FieldType.CHOICE) sure = sure.filter { it in f.options }
            sure = sure.take(if (f.type == FieldType.LIST) 6 else 1)
            if (sure.isNotEmpty()) {
                values[f.id] = sure
                guessed = guessed + f.id
            }
        }
    }

    FormPage(
        preset.name, back,
        actions = { IconButton(onClick = { open(Page.Edit(preset.id)) }, shapes = IconButtonDefaults.shapes()) { Icon(Icons.Rounded.Tune, "Edit preset") } },
        bottom = {
            BigButton("Add · ${(if (picking) start else vm.now()).hm()}", icon = Icons.Rounded.Check, enabled = calendar != null && text.title.isNotBlank(), onClick = {
                val cal = calendar ?: return@BigButton
                // "Now" is when you press the button, not when the page opened.
                val from = if (picking) start else vm.now()
                val used = fields.map { it to filled(it) }
                vm.learnFrom(fields.map { guesses(it, from) to filled(it) })
                vm.remember(used)
                vm.add(
                    NewEvent(cal.id, text, from.toInstant().toEpochMilli(), from.plusMinutes(minutes.toLong()).toInstant().toEpochMilli(), reminder.takeIf { it != NO_REMINDER }),
                )
                back()
            })
        },
    ) {
        Label("When")
        Choice(listOf("Now", "Pick a time"), if (picking) 1 else 0) { picking = it == 1 }
        if (picking) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(onClick = { dayDialog = true }, modifier = Modifier.weight(1f), shapes = ButtonDefaults.shapes()) { Text(date.format(DAY)) }
            FilledTonalButton(onClick = { timeDialog = true }, modifier = Modifier.weight(1f), shapes = ButtonDefaults.shapes()) { Text(start.hm()) }
        }
        DurationPicker(minutes) { minutes = it }

        fields.forEach { f ->
            FieldInput(
                f, chosen(f), typed[f.id].orEmpty(), guesses(f),
                onValues = { values[f.id] = it }, onTyped = { typed[f.id] = it }, onEdit = { editing = f },
            )
            if (f.id in guessed && filled(f).isNotEmpty()) Explain("Filled in from what you usually add.")
        }
        Label("Add a field")
        AddFieldChips { fields = fields + it }

        Label("Details")
        Input(title, { title = it }, "Title")
        Input(note, { note = it }, "Description", lines = 2)
        AddressField(vm, location, { location = it }, "Location")
        Suggestions(locations(vm.past, preset.name).filter { it != location }.take(4)) { location = it }
        val labels = calendarLabels(vm.calendars)
        Dropdown("Calendar", labels[calendar?.id].orEmpty(), labels.values.toList(), { picked ->
            calendarId = labels.entries.first { it.value == picked }.key
        })

        ReminderPicker(reminder, { reminder = it ?: NO_REMINDER }, usual = vm.usual[calendar?.id])

        Label("It will say")
        Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, shape = RoundedCornerShape(Corner.lgPlus), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(text.title, style = MaterialTheme.typography.titleMediumEmphasized)
                Text("${start.format(DAY)} · ${start.hm()}–${end.hm()}", style = MaterialTheme.typography.bodyMedium)
                if (text.location.isNotBlank()) Text(text.location, style = MaterialTheme.typography.bodySmall)
                if (text.description.isNotBlank()) Text(text.description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }

    if (dayDialog) DayPickerDialog(date, onPick = { date = it }, onDismiss = { dayDialog = false })
    if (timeDialog) TimeDialog(time, onPick = { time = it }, onDismiss = { timeDialog = false })
    editing?.let { f ->
        FieldDialog(f, onSave = { new -> fields = fields.map { if (it.id == new.id) new else it } }, onDismiss = { editing = null },
            onDelete = { fields = fields.filterNot { it.id == f.id } })
    }
}

/** One field, by its kind, with what the model thinks likely under it. */
@Composable
private fun FieldInput(
    field: Field, chosen: List<String>, typed: String, guesses: List<Guess>,
    onValues: (List<String>) -> Unit, onTyped: (String) -> Unit, onEdit: () -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Label(field.label, Modifier.weight(1f))
        IconButton(onClick = onEdit, shapes = IconButtonDefaults.shapes()) { Icon(Icons.Rounded.Edit, "Change how ${field.label} is written", Modifier.size(18.dp)) }
    }
    when (field.type) {
        FieldType.CHOICE -> Dropdown(
            null, chosen.firstOrNull() ?: "Nothing", listOf("Nothing") + field.options,
            { v -> onValues(if (v in field.options) listOf(v) else emptyList()) },
        )
        FieldType.TEXT -> {
            val now = chosen.firstOrNull().orEmpty()
            fun set(v: String) = onValues(if (v.isEmpty()) emptyList() else listOf(v))
            Input(now, ::set, "Text for ${field.label.lowercase()}")
            // Once one is taken whole, there's nothing left to complete.
            if (guesses.none { it.value == now }) Suggestions(matching(guesses, now).map { it.value }.take(4), ::set)
        }
        FieldType.LIST -> {
            fun take(text: String) {
                val v = text.trim()
                if (v.isNotEmpty()) onValues((chosen + v).distinct())
                onTyped("")
            }
            if (chosen.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                chosen.forEach { v ->
                    InputChip(true, { onValues(chosen - v) }, label = { Text(v) }, shape = CircleShape,
                        trailingIcon = { Icon(Icons.Rounded.Close, "Remove $v", Modifier.size(18.dp)) })
                }
            }
            Input(
                typed,
                { new ->
                    // Typing the separator finishes a value, as in an email's address box.
                    val cut = field.separator.trim()
                    if (cut.isNotEmpty() && new.endsWith(cut)) take(new.removeSuffix(cut)) else onTyped(new)
                },
                "Add ${field.label.lowercase()}",
                onDone = { take(typed) },
                trailing = if (typed.isBlank()) null else ({
                    IconButton(onClick = { take(typed) }, shapes = IconButtonDefaults.shapes()) { Icon(Icons.Rounded.Add, "Add $typed") }
                }),
            )
            Suggestions(matching(guesses, typed).map { it.value }.filter { it !in chosen }.take(8), ::take)
        }
    }
}
