@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package dev.quickcal.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.m3e.BottomActions
import dev.m3e.Dropdown
import dev.m3e.FieldShape
import dev.m3e.Hint
import dev.m3e.SegItem
import dev.m3e.toneOf
import dev.quickcal.Alert
import dev.quickcal.AppViewModel
import dev.quickcal.CALENDAR_REMINDER
import dev.quickcal.Cal
import dev.quickcal.Field
import dev.quickcal.FieldType
import dev.quickcal.NO_REMINDER
import dev.quickcal.PlaceHit
import dev.quickcal.Preset
import dev.quickcal.Slot
import dev.quickcal.write
import kotlinx.coroutines.delay
import java.time.LocalTime

val ICONS: Map<String, ImageVector> = linkedMapOf(
    "event" to Icons.Rounded.Event,
    "breakfast" to Icons.Rounded.BreakfastDining,
    "lunch" to Icons.Rounded.LunchDining,
    "dinner" to Icons.Rounded.Restaurant,
    "coffee" to Icons.Rounded.LocalCafe,
    "bar" to Icons.Rounded.LocalBar,
    "shower" to Icons.Rounded.Shower,
    "gym" to Icons.Rounded.FitnessCenter,
    "shopping" to Icons.Rounded.ShoppingBag,
    "cleaning" to Icons.Rounded.CleaningServices,
    "call" to Icons.Rounded.Call,
    "haircut" to Icons.Rounded.ContentCut,
    "movie" to Icons.Rounded.Movie,
    "work" to Icons.Rounded.Work,
    "study" to Icons.Rounded.School,
    "flight" to Icons.Rounded.Flight,
    "pack" to Icons.Rounded.Luggage,
    "home" to Icons.Rounded.Home,
    "transit" to Icons.Rounded.DirectionsTransit,
)

fun iconFor(name: String): ImageVector = ICONS[name] ?: Icons.Rounded.Event

/** The preset's icon in its colour, on a soft cookie (an event) or a circle (a journey). */
@Composable
fun PresetBadge(icon: String, color: Int, size: Dp = 48.dp, modifier: Modifier = Modifier) {
    val tone = toneOf(color, isSystemInDarkTheme())
    val shape = if (icon == "transit") CircleShape else MaterialShapes.Cookie9Sided.toShape()
    Box(modifier.size(size).clip(shape).background(tone.container), contentAlignment = Alignment.Center) {
        Icon(iconFor(icon), null, Modifier.size(size * 0.5f), tint = tone.content)
    }
}

fun Preset.summary(): String {
    val length = duration(minutes)
    val extra = fields.joinToString(" · ") { it.label.lowercase() }
    return if (extra.isEmpty()) length else "$length · $extra"
}

fun duration(minutes: Int): String = when {
    minutes < 60 -> "$minutes min"
    minutes % 60 == 0 -> "${minutes / 60} h"
    else -> "${minutes / 60} h ${minutes % 60} min"
}

/** A page with a back button, a scrolling form and its main buttons pinned at the bottom. */
@Composable
fun FormPage(
    title: String,
    back: () -> Unit,
    bottom: (@Composable RowScope.() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(Modifier.fillMaxSize().statusBarsPadding().imePadding()) {
        Row(Modifier.padding(horizontal = 4.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = back, shapes = IconButtonDefaults.shapes()) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") }
            Text(title, style = MaterialTheme.typography.titleLargeEmphasized, modifier = Modifier.weight(1f).padding(start = 4.dp), maxLines = 1)
            actions()
        }
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = content,
        )
        if (bottom != null) BottomActions(Modifier.navigationBarsPadding(), content = bottom)
        else Spacer(Modifier.navigationBarsPadding())
    }
}

@Composable
fun Label(text: String, modifier: Modifier = Modifier) {
    Text(text, style = MaterialTheme.typography.titleSmallEmphasized, color = MaterialTheme.colorScheme.primary, modifier = modifier.padding(top = 4.dp))
}

/** A connected button group: one of a few, always one chosen. */
@Composable
fun Choice(options: List<String>, selected: Int, modifier: Modifier = Modifier, onPick: (Int) -> Unit) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)) {
        options.forEachIndexed { i, o ->
            ToggleButton(
                checked = i == selected, onCheckedChange = { onPick(i) }, modifier = Modifier.weight(1f),
                shapes = when (i) {
                    0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                    options.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                    else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                },
            ) { Text(o, maxLines = 1) }
        }
    }
}

@Composable
fun DurationPicker(minutes: Int, onChange: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        FilledTonalIconButton(onClick = { onChange((minutes - 15).coerceAtLeast(5)) }, shapes = IconButtonDefaults.shapes()) { Icon(Icons.Rounded.Remove, "Shorter") }
        Text(duration(minutes), style = MaterialTheme.typography.titleLargeEmphasized, modifier = Modifier.weight(1f).wrapContentWidth())
        FilledTonalIconButton(onClick = { onChange(if (minutes < 15) 15 else minutes + 15) }, shapes = IconButtonDefaults.shapes()) { Icon(Icons.Rounded.Add, "Longer") }
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(15, 30, 45, 60, 90, 120).forEach { m ->
            FilterChip(minutes == m, { onChange(m) }, label = { Text(duration(m)) }, shape = CircleShape)
        }
    }
}

@Composable
fun TimeDialog(initial: LocalTime, onPick: (LocalTime) -> Unit, onDismiss: () -> Unit) {
    val state = rememberTimePickerState(initial.hour, initial.minute, is24Hour = true)
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(shapes = ButtonDefaults.shapes(), onClick = { onPick(LocalTime.of(state.hour, state.minute)); onDismiss() }) { Text("OK") } },
        dismissButton = { TextButton(shapes = ButtonDefaults.shapes(), onClick = onDismiss) { Text("Cancel") } },
        text = { TimePicker(state) },
    )
}

private val REMINDERS = listOf(NO_REMINDER, CALENDAR_REMINDER, 0, 5, 10, 15, 30, 60, 120, 1440)

private fun ahead(minutes: Int) = when (minutes) {
    0 -> "at the start"
    1440 -> "1 day before"
    else -> "${duration(minutes)} before"
}

/** [usual] is what the calendar's events normally have, shown beside "Calendar default" when it is known. */
fun reminderLabel(minutes: Int, usual: List<Alert>? = null): String = when {
    minutes == CALENDAR_REMINDER -> {
        val known = usual?.map { it.minutes }?.filter { it >= 0 }?.distinct()?.joinToString(", ") { ahead(it) }
        "Calendar default" + when {
            usual == null -> ""
            usual.isEmpty() -> " (none)"
            known.isNullOrEmpty() -> ""
            else -> " ($known)"
        }
    }
    minutes < 0 -> "None"
    else -> ahead(minutes).replaceFirstChar { it.uppercase() }
}

/** When to be reminded. With a [default], "leave it to Settings" (a null [value]) is one of the choices. */
@Composable
fun ReminderPicker(value: Int?, onPick: (Int?) -> Unit, default: Int? = null, label: String = "Reminder", usual: List<Alert>? = null) {
    val unset = default?.let { "Default: ${reminderLabel(it, usual).replaceFirstChar { c -> c.lowercase() }}" }
    val choices: List<Int?> = (if (default == null) emptyList<Int?>() else listOf(null)) + REMINDERS
    fun name(m: Int?) = if (m == null) unset.orEmpty() else reminderLabel(m, usual)
    Dropdown(label, name(value), choices.map(::name), { picked -> onPick(choices.first { name(it) == picked }) })
}

/** False when Settings says to leave out the text that only explains things. */
val LocalExplain = compositionLocalOf { true }

@Composable
fun Explain(text: String, modifier: Modifier = Modifier) {
    if (LocalExplain.current) Hint(text, modifier)
}

/** A text box for an address, with Google Maps' suggestions dropping down under it as you type. */
@Composable
fun AddressField(
    vm: AppViewModel, value: String, onChange: (String) -> Unit, label: String, onPick: (String) -> Unit = {},
    onDone: (() -> Unit)? = null, trailing: (@Composable () -> Unit)? = null,
) {
    // Only what was typed is looked up, not an address that was already there or one tapped from a list.
    var typed by remember { mutableStateOf<String?>(null) }
    var hits by remember { mutableStateOf(listOf<PlaceHit>()) }
    LaunchedEffect(value, typed) {
        val text = value.trim()
        if (value != typed || text.length < 3) {
            hits = emptyList()
            return@LaunchedEffect
        }
        // Wait for a pause in the typing.
        delay(300)
        hits = vm.places(text).take(5)
    }
    Column {
        Input(value, { typed = it; onChange(it) }, label, onDone = onDone, trailing = trailing)
        if (hits.isNotEmpty()) Column(Modifier.padding(top = 4.dp)) {
            hits.forEachIndexed { i, h ->
                SegItem(i, hits.size, h.name, h.area, onClick = {
                    typed = null
                    hits = emptyList()
                    onChange(h.address)
                    onPick(h.address)
                })
            }
        }
    }
}

/** A single-line or multi-line text field with the app's outline. */
@Composable
fun Input(
    value: String, onChange: (String) -> Unit, label: String, modifier: Modifier = Modifier, lines: Int = 1,
    onDone: (() -> Unit)? = null, trailing: (@Composable () -> Unit)? = null,
) {
    OutlinedTextField(
        value, onChange, label = { Text(label) }, shape = FieldShape, modifier = modifier.fillMaxWidth(),
        singleLine = lines == 1, minLines = lines, trailingIcon = trailing,
        keyboardOptions = KeyboardOptions(imeAction = if (lines > 1) ImeAction.Default else ImeAction.Done),
        keyboardActions = onDone?.let { d -> KeyboardActions(onDone = { d() }) } ?: KeyboardActions.Default,
    )
}

/** Suggestions as chips; tapping one hands it back. */
@Composable
fun Suggestions(values: List<String>, onPick: (String) -> Unit) {
    if (values.isEmpty()) return
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        values.forEach { v -> SuggestionChip({ onPick(v) }, label = { Text(v, maxLines = 1) }, shape = CircleShape) }
    }
}

/** A field's kind, its choices, the characters around and between what it writes, and where that goes. */
@Composable
fun FieldDialog(initial: Field, onSave: (Field) -> Unit, onDismiss: () -> Unit, onDelete: (() -> Unit)? = null) {
    var f by remember { mutableStateOf(initial) }
    var lines by remember { mutableStateOf(initial.options.joinToString("\n")) }
    val options = lines.lines().map { it.trim() }.filter { it.isNotEmpty() }.distinct()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Field") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Input(f.label, { f = f.copy(label = it) }, "Name")
                Choice(FieldType.entries.map { it.label }, f.type.ordinal) { f = f.copy(type = FieldType.entries[it], value = "") }
                when (f.type) {
                    FieldType.CHOICE -> {
                        Input(lines, { lines = it }, "Choices, one per line", lines = 3)
                        Dropdown("Starts as", f.value.takeIf { it in options } ?: "Nothing", listOf("Nothing") + options, { v ->
                            f = f.copy(value = if (v in options) v else "")
                        })
                    }
                    FieldType.TEXT -> {
                        Input(f.value, { f = f.copy(value = it) }, "Text it adds")
                        Explain("Leave it empty to type something each time.")
                    }
                    FieldType.LIST -> {}
                }
                Input(f.prefix, { f = f.copy(prefix = it) }, "Before")
                if (f.type == FieldType.LIST) Input(f.separator, { f = f.copy(separator = it) }, "Between")
                Input(f.suffix, { f = f.copy(suffix = it) }, "After")
                Text("Goes into", style = MaterialTheme.typography.titleSmall)
                Choice(Slot.entries.map { it.label }, f.slot.ordinal) { f = f.copy(slot = Slot.entries[it]) }
                Text("Looks like: ${f.sample(options)}", style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {
            val ready = f.label.isNotBlank() && (f.type != FieldType.CHOICE || options.isNotEmpty())
            Button(shapes = ButtonDefaults.shapes(), enabled = ready, onClick = {
                onSave(
                    f.copy(
                        options = if (f.type == FieldType.CHOICE) options else emptyList(),
                        value = when (f.type) {
                            FieldType.CHOICE -> f.value.takeIf { it in options }.orEmpty()
                            FieldType.TEXT -> f.value.trim()
                            FieldType.LIST -> ""
                        },
                    ),
                )
                onDismiss()
            }) { Text("Save") }
        },
        dismissButton = {
            Row {
                if (onDelete != null) TextButton(shapes = ButtonDefaults.shapes(), onClick = { onDelete(); onDismiss() }) {
                    Text("Remove", color = MaterialTheme.colorScheme.error)
                }
                TextButton(shapes = ButtonDefaults.shapes(), onClick = onDismiss) { Text("Cancel") }
            }
        },
    )
}

/** What the field would write, with made-up values where it has none. */
fun Field.sample(choices: List<String> = options): String = when (type) {
    FieldType.LIST -> write(listOf("Ana", "Ben"))
    FieldType.CHOICE -> write(listOf(value.ifBlank { choices.firstOrNull() ?: "a choice" }))
    FieldType.TEXT -> write(listOf(value.ifBlank { "your text" }))
}

@Composable
fun IconChip(label: String, icon: ImageVector, shape: Shape = AssistChipDefaults.shape, onClick: () -> Unit) =
    AssistChip(onClick, label = { Text(label) }, leadingIcon = { Icon(icon, null, Modifier.size(18.dp)) }, shape = shape)

/** "Add field", with the two common kinds ready made; dropdowns and text are under "Custom field". */
@Composable
fun AddFieldChips(onAdd: (Field) -> Unit) {
    var custom by remember { mutableStateOf(false) }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        IconChip("w/ people", Icons.Rounded.Add, CircleShape) { onAdd(Field.with()) }
        IconChip("List (a / b / c)", Icons.Rounded.Add, CircleShape) { onAdd(Field.list()) }
        IconChip("Custom field", Icons.Rounded.Tune, CircleShape) { custom = true }
    }
    if (custom) FieldDialog(Field(label = ""), onAdd, { custom = false })
}

/** Calendar names, with the account added where two share a name. */
fun calendarLabels(calendars: List<Cal>): Map<Long, String> {
    val twice = calendars.groupBy { it.name }.filter { it.value.size > 1 }.keys
    return calendars.associate { it.id to if (it.name in twice) "${it.name} · ${it.account}" else it.name }
}
