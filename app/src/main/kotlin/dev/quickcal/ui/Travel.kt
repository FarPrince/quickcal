@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package dev.quickcal.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.m3e.*
import dev.quickcal.*
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

/** The next ways to get somewhere; pick one and it goes into the calendar the way Google Maps writes it. */
@Composable
fun TravelScreen(vm: AppViewModel, presetId: String, open: (Page) -> Unit, back: () -> Unit) {
    val preset = vm.preset(presetId) ?: return
    var fromId by remember { mutableStateOf(preset.from) }
    var toId by remember { mutableStateOf(preset.to) }
    var line by remember { mutableStateOf(preset.line) }
    var picking by remember { mutableStateOf(false) }
    var date by remember { mutableStateOf(LocalDate.now()) }
    var time by remember { mutableStateOf(vm.now().toLocalTime()) }
    var dayDialog by remember { mutableStateOf(false) }
    var timeDialog by remember { mutableStateOf(false) }
    var routes by remember { mutableStateOf<List<Route>?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var chosen by remember { mutableStateOf<Route?>(null) }
    var asked by remember { mutableIntStateOf(0) }
    var reminder by remember { mutableIntStateOf(vm.data.reminderFor(preset)) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    val from = vm.place(fromId)
    val to = vm.place(toId)
    val ready = !from?.address.isNullOrBlank() && !to?.address.isNullOrBlank() && fromId != toId

    fun departure(): Instant? = if (picking) ZonedDateTime.of(date, time, ZoneId.systemDefault()).toInstant() else null

    /** [later] adds the options after the last one already shown. */
    fun search(later: Boolean) {
        if (from == null || to == null) return
        val mine = ++asked
        val after = if (later) routes?.maxOfOrNull { it.leave }?.plusSeconds(60) else null
        busy = true
        problem = null
        if (!later) { routes = null; chosen = null }
        scope.launch {
            val result = vm.routes(from.address, to.address, after ?: departure())
            // An answer to an older question (the places changed since) is thrown away.
            if (mine != asked) return@launch
            busy = false
            result.onFailure { problem = it.message ?: "Couldn't reach Google Maps." }
            result.onSuccess { found ->
                // Those listed earlier may have left since.
                val now = vm.clock()
                val all = upcoming(routes.orEmpty() + found, now).distinctBy { Triple(it.leave, it.arrive, it.lines) }
                routes = all
                // A walk moves with the clock, so the chosen one is moved the same way before looking for it.
                val kept = chosen?.at(now)?.takeIf { it in all }
                chosen = kept?.takeUnless { later && line.isNotBlank() && !it.takes(line) }
                    ?: all.firstOrNull { it.takes(line) } ?: kept ?: all.firstOrNull()
            }
        }
    }
    LaunchedEffect(fromId, toId, picking, date, time, from?.address, to?.address) {
        asked++
        busy = false
        routes = null
        chosen = null
        if (ready) search(false)
    }

    FormPage(
        preset.name, back,
        actions = { IconButton(onClick = { open(Page.Edit(preset.id)) }, shapes = IconButtonDefaults.shapes()) { Icon(Icons.Rounded.Tune, "Edit preset") } },
        bottom = {
            FilledTonalIconButton(
                onClick = {
                    if (from != null && to != null) {
                        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(mapsLink(from.address, to.address)))) }
                            .onFailure { vm.say("Couldn't open Google Maps.") }
                    }
                },
                modifier = Modifier.size(56.dp), shapes = IconButtonDefaults.shapes(),
            ) { Icon(Icons.Rounded.Map, "Open in Google Maps") }
            BigButton(chosen?.let { "Add · leave ${it.leave.local().hm()}" } ?: "Add to calendar", icon = Icons.Rounded.Check, enabled = chosen != null, onClick = {
                val route = chosen ?: return@BigButton
                if (from == null || to == null) return@BigButton
                if (!vm.addRoute(preset, route, from, to, reminder)) {
                    // The page was open long enough for it to go.
                    val left = upcoming(routes.orEmpty(), vm.clock())
                    routes = left
                    chosen = left.firstOrNull { it.takes(line) } ?: left.firstOrNull()
                    if (left.isEmpty()) search(false)
                    return@BigButton
                }
                // The line typed here is the one to look for next time.
                vm.savePreset(preset.copy(line = line.trim()))
                back()
            })
        },
    ) {
        val names = vm.data.places.map { it.name }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Dropdown("From", from?.name.orEmpty(), names, { n -> fromId = vm.data.places.first { it.name == n }.id })
                Dropdown("To", to?.name.orEmpty(), names, { n -> toId = vm.data.places.first { it.name == n }.id })
            }
            IconButton(onClick = { fromId = toId.also { toId = fromId } }, shapes = IconButtonDefaults.shapes()) { Icon(Icons.Rounded.SwapVert, "Swap") }
        }
        listOfNotNull(from, to).distinct().filter { it.address.isBlank() }.forEach { AddressInput(vm, it) }

        Choice(listOf("Leave now", "Leave later"), if (picking) 1 else 0) { picking = it == 1 }
        if (picking) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(onClick = { dayDialog = true }, modifier = Modifier.weight(1f), shapes = ButtonDefaults.shapes()) { Text(date.format(DateTimeFormatter.ofPattern("EEE d MMM"))) }
            FilledTonalButton(onClick = { timeDialog = true }, modifier = Modifier.weight(1f), shapes = ButtonDefaults.shapes()) { Text(time.format(DateTimeFormatter.ofPattern("HH:mm"))) }
        }
        if (departure()?.isBefore(vm.clock().truncatedTo(ChronoUnit.MINUTES)) == true) Hint("That time has passed, so this looks from now.")
        Input(line, { new ->
            line = new
            routes?.firstOrNull { it.takes(new) }?.let { chosen = it }
        }, "Preferred line or bus (optional)")

        if (fromId == toId) Hint("Pick two different places.")
        problem?.let { WarningCard("No departures", listOf(it)) }

        val found = routes
        if (found != null) {
            if (found.isEmpty()) Hint("Google Maps found no way there at that time.")
            else if (line.isNotBlank() && found.none { it.takes(line) }) Hint("No ${line.trim()} among these. Look later, or pick another.")
            Column {
                found.forEachIndexed { i, r ->
                    val on = r == chosen
                    val how = r.lines.joinToString(" → ").ifEmpty { "Walk" }
                    ListItem(
                        headlineContent = { Text("${r.leave.local().hm()} – ${r.arrive.local().hm()} · $how") },
                        supportingContent = { Text("${r.minutes} min" + if (r.boardAt.isNotEmpty()) " · from ${r.boardAt}" else "") },
                        trailingContent = if (on) ({ Icon(Icons.Rounded.Check, "Chosen") }) else null,
                        colors = ListItemDefaults.colors(containerColor = if (on) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainer),
                        modifier = Modifier.fillMaxWidth().padding(bottom = SegGap).rowClicks(segShape(i, found.size), { chosen = r }, null),
                    )
                }
            }
        }
        if (busy) Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { ContainedLoadingIndicator() }
        else if (ready) OutlinedButton(onClick = { search(!routes.isNullOrEmpty()) }, modifier = Modifier.fillMaxWidth(), shapes = ButtonDefaults.shapes()) {
            Text(if (routes.isNullOrEmpty()) "Look again" else "Later departures")
        }
        ReminderPicker(reminder, { reminder = it ?: NO_REMINDER }, usual = vm.usual[vm.calendarFor(preset)?.id])
    }

    if (dayDialog) DayPickerDialog(date, onPick = { date = it }, onDismiss = { dayDialog = false })
    if (timeDialog) TimeDialog(time, onPick = { time = it }, onDismiss = { timeDialog = false })
}

/** A place that has no address yet: type it, or take one your calendar already knows. */
@Composable
fun AddressInput(vm: AppViewModel, place: Place) {
    var text by remember(place.id) { mutableStateOf("") }
    fun save(address: String) = vm.update { d ->
        d.copy(places = d.places.map { if (it.id == place.id) it.copy(address = address.trim()) else it })
    }
    AddressField(
        vm, text, { text = it }, "Address of ${place.name}", onPick = ::save, onDone = { if (text.isNotBlank()) save(text) },
        trailing = if (text.isBlank()) null else ({ TextButton(onClick = { save(text) }, shapes = ButtonDefaults.shapes()) { Text("Save") } }),
    )
    Suggestions(knownAddresses(vm.past).take(4)) { save(it) }
}
