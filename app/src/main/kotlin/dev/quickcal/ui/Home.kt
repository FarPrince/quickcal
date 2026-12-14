@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalFoundationApi::class)

package dev.quickcal.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.m3e.*
import dev.quickcal.AppViewModel
import dev.quickcal.Kind
import dev.quickcal.Page
import dev.quickcal.Preset
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun HomeScreen(vm: AppViewModel, open: (Page) -> Unit, askPermission: () -> Unit) {
    val events = vm.data.presets.filter { it.kind == Kind.EVENT }
    val trips = vm.data.presets.filter { it.kind == Kind.TRAVEL }
    val haptic = LocalHapticFeedback.current
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        LazyVerticalGrid(
            GridCells.Adaptive(160.dp), Modifier.weight(1f).padding(horizontal = 16.dp),
            contentPadding = PaddingValues(bottom = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column(Modifier.padding(start = 4.dp, top = 16.dp, bottom = 12.dp)) {
                    Text("Quickcal", style = MaterialTheme.typography.headlineMediumEmphasized)
                    Text(
                        LocalDate.now().format(DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.getDefault())),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (!vm.allowed) item(span = { GridItemSpan(maxLineSpan) }) {
                ActionCard("Calendar access", "Needed to add events and suggest what you usually type.", "Allow", askPermission, Modifier.padding(bottom = 8.dp))
            } else if (vm.calendars.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                WarningCard("No calendar found", listOf("Add your Google account to the phone and turn on calendar sync."), Modifier.padding(bottom = 8.dp))
            }
            if (events.isEmpty() && trips.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                EmptyState(Icons.Rounded.CalendarMonth, "No presets", if (LocalExplain.current) "Make one for anything you add often." else "")
            }
            items(events, key = { it.id }) { p ->
                PresetCard(
                    p, Modifier.animateItem().padding(bottom = 8.dp),
                    onClick = { open(Page.Add(p.id)) },
                    onLongClick = { haptic.performHapticFeedback(HapticFeedbackType.LongPress); open(Page.Edit(p.id)) },
                    onNow = { haptic.performHapticFeedback(HapticFeedbackType.Confirm); vm.addNow(p) },
                )
            }
            if (trips.isNotEmpty()) item(span = { GridItemSpan(maxLineSpan) }) { PinnedHeader("Travel", null) }
            itemsIndexed(trips, key = { _, p -> p.id }, span = { _, _ -> GridItemSpan(maxLineSpan) }) { i, p ->
                val shape = segShape(i, trips.size)
                val from = vm.place(p.from)
                val to = vm.place(p.to)
                ListItem(
                    headlineContent = { Text(p.name) },
                    supportingContent = {
                        Text(
                            when {
                                from?.address.isNullOrBlank() || to?.address.isNullOrBlank() -> "Needs an address"
                                p.line.isNotBlank() -> "Next ${p.line}"
                                else -> "Next departure"
                            },
                        )
                    },
                    leadingContent = { PresetBadge(p.icon, p.color, 40.dp) },
                    trailingContent = {
                        FilledTonalIconButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                                // Without an address there is nothing to look up; the page says what's missing.
                                if (from?.address.isNullOrBlank() || to?.address.isNullOrBlank()) open(Page.Travel(p.id))
                                else vm.addNextRoute(p)
                            },
                            shapes = IconButtonDefaults.shapes(),
                        ) { Icon(Icons.Rounded.Add, "Add the next ${p.name}") }
                    },
                    colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                    modifier = Modifier.animateItem().padding(bottom = SegGap).rowClicks(shape, { open(Page.Travel(p.id)) }, { open(Page.Edit(p.id)) }),
                )
            }
            item(span = { GridItemSpan(maxLineSpan) }) {
                Explain("Tap + to add it starting now. Tap a preset to fill it in first; hold it to change it.", Modifier.padding(4.dp, 12.dp))
            }
        }
        BottomActions(Modifier.navigationBarsPadding()) {
            FilledTonalIconButton(onClick = { open(Page.Settings) }, modifier = Modifier.size(56.dp), shapes = IconButtonDefaults.shapes()) {
                Icon(Icons.Rounded.Settings, "Settings")
            }
            BigButton("New preset", { open(Page.Edit(null)) }, icon = Icons.Rounded.Add)
        }
    }
}

@Composable
private fun PresetCard(p: Preset, modifier: Modifier, onClick: () -> Unit, onLongClick: () -> Unit, onNow: () -> Unit) {
    Column(
        modifier.fillMaxWidth().clip(RoundedCornerShape(Corner.lgPlus)).background(MaterialTheme.colorScheme.surfaceContainer)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick).padding(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            PresetBadge(p.icon, p.color)
            Spacer(Modifier.weight(1f))
            FilledIconButton(onClick = onNow, shapes = IconButtonDefaults.shapes()) { Icon(Icons.Rounded.Add, "Add ${p.name} now") }
        }
        Spacer(Modifier.height(10.dp))
        Text(p.name, style = MaterialTheme.typography.titleMediumEmphasized, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(p.summary(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
