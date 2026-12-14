@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package dev.m3e

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animate
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import java.time.LocalDate
import androidx.compose.ui.unit.IntOffset
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.roundToInt

/*
 * The Material 3 Expressive pieces PCRM and Budget share, as one file so they stay alike: the corner scale and
 * segmented-list shapes, the search pill, picker menus, swipe rows, section headers, empty states, floating tabs,
 * bottom actions and the selection bar, and the small parts every screen uses (dialog buttons, hints, titles).
 * See docs/13-patterns.md for how they behave and why.
 */

object Corner {
    val xs = 4.dp
    val sm = 8.dp
    val md = 12.dp
    val lg = 16.dp
    val lgPlus = 20.dp
    val xl = 28.dp
}

/** Every text field's outline, dropdowns and date fields included. */
val FieldShape = RoundedCornerShape(Corner.lg)

/** Space between the rows of a segmented list. */
val SegGap = 2.dp

/** Shape for row [index] of [count] in a segmented list: large outer corners, small inner ones. */
fun segShape(index: Int, count: Int): Shape {
    val top = if (index == 0) Corner.lgPlus else Corner.xs
    val bottom = if (index == count - 1) Corner.lgPlus else Corner.xs
    return RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom)
}

/** The search field: a filled pill with no underline. */
@Composable
fun SearchPill(
    value: String, onValueChange: (String) -> Unit, placeholder: String, modifier: Modifier = Modifier,
    container: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
) {
    TextField(
        value = value, onValueChange = onValueChange, singleLine = true,
        placeholder = { Text(placeholder, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
        trailingIcon = if (value.isNotEmpty()) ({
            IconButton(shapes = IconButtonDefaults.shapes(), onClick = { onValueChange("") }) { Icon(Icons.Default.Close, contentDescription = "Clear search") }
        }) else null,
        shape = CircleShape,
        colors = TextFieldDefaults.colors(
            focusedContainerColor = container,
            unfocusedContainerColor = container,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
        ),
        modifier = modifier,
    )
}

/**
 * The picker menu: rounded, with the current choice filled and ticked, and an optional colour dot per option
 * ([colorOf], for categories and accounts). Anchor it in a Box next to what opens it.
 */
@Composable
fun PickerMenu(
    open: Boolean, onClose: () -> Unit, options: List<String>, selected: String?, onPick: (String) -> Unit,
    colorOf: ((String) -> Color?)? = null,
) {
    MenuSurface(open, onClose) {
        options.forEach { o -> MenuRow(o, o == selected, colorOf?.invoke(o)) { onPick(o); onClose() } }
    }
}

/**
 * The [PickerMenu] for choosing several: each tap ticks or unticks and the menu stays open. "Any" at the top clears
 * the choice, so it reads like the single-choice menus next to it.
 */
@Composable
fun MultiPickerMenu(
    open: Boolean, onClose: () -> Unit, options: List<String>, chosen: Set<String>, onChange: (Set<String>) -> Unit,
    any: String = "Any", colorOf: ((String) -> Color?)? = null,
) {
    MenuSurface(open, onClose) {
        MenuRow(any, chosen.isEmpty(), null) { onChange(emptySet()); onClose() }
        HorizontalDivider(Modifier.padding(vertical = 4.dp, horizontal = 8.dp))
        options.forEach { o -> MenuRow(o, o in chosen, colorOf?.invoke(o)) { onChange(if (o in chosen) chosen - o else chosen + o) } }
    }
}

@Composable
private fun MenuSurface(open: Boolean, onClose: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    DropdownMenu(expanded = open, onDismissRequest = onClose, shape = RoundedCornerShape(Corner.xl), containerColor = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Column(Modifier.widthIn(min = 200.dp, max = 320.dp).padding(horizontal = 8.dp), content = content)
    }
}

/** One option of a picker menu: filled and ticked when chosen, with its colour dot if it has one. */
@Composable
private fun MenuRow(text: String, on: Boolean, dot: Color?, onClick: () -> Unit) {
    val haptic = LocalHapticFeedback.current
    val c = MaterialTheme.colorScheme
    Surface(
        onClick = { haptic.performHapticFeedback(HapticFeedbackType.VirtualKey); onClick() },
        shape = RoundedCornerShape(Corner.lgPlus),
        color = if (on) c.secondaryContainer else Color.Transparent,
        contentColor = if (on) c.onSecondaryContainer else c.onSurface,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.heightIn(min = 48.dp).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            dot?.let { ColorDot(it); Spacer(Modifier.width(12.dp)) }
            Text(text, style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            // The tick's room is kept on every row, so ticking one doesn't widen the menu.
            Spacer(Modifier.width(12.dp))
            if (on) Icon(Icons.Default.Check, contentDescription = "Chosen", Modifier.size(20.dp)) else Spacer(Modifier.size(20.dp))
        }
    }
}

/** A read-only field that opens the [PickerMenu] of [options]. */
@Composable
fun Dropdown(
    label: String?, value: String, options: List<String>, onSelect: (String) -> Unit, modifier: Modifier = Modifier,
    isError: Boolean = false, colorOf: ((String) -> Color?)? = null,
) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        OutlinedTextField(
            value = value, onValueChange = {}, readOnly = true, label = label?.let { { Text(it) } }, isError = isError,
            leadingIcon = colorOf?.invoke(value)?.let { dot -> { ColorDot(dot) } },
            trailingIcon = { Icon(Icons.Default.ArrowDropDown, null) }, modifier = Modifier.fillMaxWidth().skipFocus(),
            shape = FieldShape,
        )
        // Covers the field (below the label, which sits on its border) so a tap anywhere on it opens the menu.
        Box(Modifier.matchParentSize().padding(top = if (label != null) 8.dp else 0.dp).clip(FieldShape).clickable { open = true })
        // Anchored to the field's right end, so the menu lines up on the right, in reach of a right thumb.
        Box(Modifier.align(Alignment.BottomEnd)) { PickerMenu(open, { open = false }, options, value, onSelect, colorOf) }
    }
}

/** A filter chip that opens a [PickerMenu]; [labels] are what the menu lists, [selected] the one in use. */
@Composable
fun MenuChip(label: String, active: Boolean, labels: List<String>, selected: Int, leading: Color? = null, onPick: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    StillMenu(open, chip = {
        FilterChip(active, { open = true }, label = { Text(label) }, shape = CircleShape,
            leadingIcon = leading?.let { { ColorDot(it) } }, trailingIcon = { Icon(Icons.Default.ArrowDropDown, null) })
    }) { PickerMenu(open, { open = false }, labels, labels.getOrNull(selected), { onPick(labels.indexOf(it)) }) }
}

/**
 * Shows [menu] where [chip] was when it opened, and keeps it there: picking changes the chip's label, the chips
 * wrap differently, and a menu tied to its chip would jump with it. Once closed, it opens at the chip's new place.
 */
@Composable
private fun StillMenu(open: Boolean, chip: @Composable () -> Unit, menu: @Composable () -> Unit) {
    var bounds by remember { mutableStateOf(IntRect.Zero) }
    Box(Modifier.onGloballyPositioned { c ->
        val r = c.boundsInWindow()
        bounds = IntRect(r.left.toInt(), r.top.toInt(), r.right.toInt(), r.bottom.toInt())
    }) { chip() }
    // Where the chip was at the moment it opened.
    val at = remember(open) { if (open) bounds else null } ?: return
    val still = remember(at) {
        object : PopupPositionProvider {
            override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize) = at.topLeft
        }
    }
    // A stand-in the chip's size that doesn't move, for the menu to hang from.
    Popup(popupPositionProvider = still) {
        with(LocalDensity.current) { Box(Modifier.size(at.width.toDp(), at.height.toDp())) { menu() } }
    }
}

/** A filter chip like [MenuChip] for choosing several of [options]; it reads [none] when nothing is chosen. */
@Composable
fun MultiMenuChip(none: String, plural: String, options: List<String>, chosen: Set<String>, onChange: (Set<String>) -> Unit, colorOf: ((String) -> Color?)? = null) {
    var open by remember { mutableStateOf(false) }
    val one = chosen.singleOrNull()
    StillMenu(open, chip = {
        FilterChip(
            chosen.isNotEmpty(), { open = true }, shape = CircleShape,
            label = { Text(if (chosen.isEmpty()) none else one ?: "${chosen.size} $plural") },
            leadingIcon = one?.let { colorOf?.invoke(it) }?.let { d -> { ColorDot(d) } },
            trailingIcon = { Icon(Icons.Default.ArrowDropDown, null) },
        )
    }) { MultiPickerMenu(open, { open = false }, options, chosen, onChange, "Any ${none.lowercase()}", colorOf) }
}

@Composable
fun ColorDot(color: Color, size: androidx.compose.ui.unit.Dp = 12.dp) {
    Box(Modifier.size(size).clip(CircleShape).background(color))
}

/** A small rounded label in a category's or account's colour. */
@Composable
fun NameTag(text: String, tone: NameTone?, modifier: Modifier = Modifier) {
    if (text.isBlank()) return
    val bg = tone?.container ?: MaterialTheme.colorScheme.surfaceContainerHighest
    val fg = tone?.content ?: MaterialTheme.colorScheme.onSurfaceVariant
    Text(
        text, color = fg, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
        modifier = modifier.clip(RoundedCornerShape(Corner.sm)).background(bg).padding(horizontal = 8.dp, vertical = 2.dp),
    )
}

/** A name's colour as a light chip with dark text, or the other way round in the dark; [dot] is the hue at full strength. */
data class NameTone(val dot: Color, val container: Color, val content: Color)

/**
 * A chip whose colours come from elsewhere (a spreadsheet's dropdown chip, say): exactly its [fill] and [text] in light
 * mode; in dark mode the same hue and saturation made dark, with light text, as Google Sheets does.
 */
fun chipTone(fill: Int, text: Int, dark: Boolean): NameTone {
    val (h, s, _) = argbToHsl(fill)
    return if (dark) NameTone(Color(hslToArgb(h, s, 0.65f)), Color(hslToArgb(h, s * 0.6f, 0.24f)), Color(hslToArgb(h, s, 0.86f)))
    else NameTone(Color(hslToArgb(h, s, 0.45f)), Color(fill), Color(text))
}

fun toneOf(argb: Int, dark: Boolean): NameTone {
    val (h, s, _) = argbToHsl(argb)
    val sat = s.coerceIn(0.25f, 0.85f)
    return if (dark) NameTone(Color(hslToArgb(h, sat, 0.65f)), Color(hslToArgb(h, sat * 0.7f, 0.24f)), Color(hslToArgb(h, sat, 0.86f)))
    else NameTone(Color(hslToArgb(h, sat, 0.45f)), Color(hslToArgb(h, sat, 0.90f)), Color(hslToArgb(h, sat, 0.22f)))
}

fun argbToHsl(argb: Int): Triple<Float, Float, Float> {
    val r = ((argb shr 16) and 0xFF) / 255f; val g = ((argb shr 8) and 0xFF) / 255f; val b = (argb and 0xFF) / 255f
    val max = maxOf(r, g, b); val min = minOf(r, g, b); val l = (max + min) / 2
    if (max == min) return Triple(0f, 0f, l)
    val d = max - min
    val s = if (l > 0.5f) d / (2 - max - min) else d / (max + min)
    val h = when (max) { r -> (g - b) / d + (if (g < b) 6 else 0); g -> (b - r) / d + 2; else -> (r - g) / d + 4 } * 60f
    return Triple(h, s, l)
}

fun hslToArgb(h: Float, s: Float, l: Float): Int {
    val c = (1 - abs(2 * l - 1)) * s
    val x = c * (1 - abs((h / 60f) % 2 - 1))
    val m = l - c / 2
    val (r, g, b) = when {
        h < 60 -> Triple(c, x, 0f); h < 120 -> Triple(x, c, 0f); h < 180 -> Triple(0f, c, x)
        h < 240 -> Triple(0f, x, c); h < 300 -> Triple(x, 0f, c); else -> Triple(c, 0f, x)
    }
    fun ch(v: Float) = ((v + m) * 255).roundToInt().coerceIn(0, 255)
    return (0xFF shl 24) or (ch(r) shl 16) or (ch(g) shl 8) or ch(b)
}

// ---------- Swipe rows ----------

/** What a swipe means, for its colour: green says yes, red takes something away, blue opens or adds. */
enum class SwipeTone(val base: Long?) { YES(0xFF2E7D32), LATER(0xFF9A5B00), REMOVE(null), OPEN(null) }

/** One way to swipe a row: [leaves] when the row goes away afterwards, rather than springing back. */
class Swipe(val label: String, val icon: ImageVector, val tone: SwipeTone = SwipeTone.OPEN, val leaves: Boolean = false, val action: () -> Unit)

@Composable
private fun swipeColors(tone: SwipeTone, armed: Boolean): Pair<Color, Color> {
    val c = MaterialTheme.colorScheme
    val base = tone.base ?: return when (tone) {
        SwipeTone.REMOVE -> if (armed) c.error to c.onError else c.errorContainer to c.onErrorContainer
        else -> if (armed) c.primary to c.onPrimary else c.primaryContainer to c.onPrimaryContainer
    }
    val dark = isSystemInDarkTheme()
    val t = toneOf(base.toInt(), dark)
    return when {
        !armed -> t.container to t.content
        dark -> argbToHsl(base.toInt()).let { (h, s, _) -> Color(hslToArgb(h, s, 0.70f)) to Color(hslToArgb(h, s, 0.10f)) }
        else -> Color(base) to Color.White
    }
}

private val PillHeight = 48.dp

/**
 * A row you can swipe right ([start]) or left ([end]). A pill grows out from the edge as the row moves; once it has
 * gone [distance] of the row's width it fills with colour and the phone ticks. Only that distance decides: letting go
 * short of it springs back, however fast the flick.
 */
@Composable
fun SwipeRow(start: Swipe?, end: Swipe?, modifier: Modifier = Modifier, shape: Shape = RoundedCornerShape(Corner.lg), distance: Float = 0.35f, content: @Composable () -> Unit) {
    val haptic = LocalHapticFeedback.current
    val spatial = MaterialTheme.motionScheme.fastSpatialSpec<Float>()
    var width by remember { mutableFloatStateOf(0f) }
    var dx by remember { mutableFloatStateOf(0f) }
    val fromStart = dx > 0f
    val s = if (fromStart) start else if (dx < 0f) end else null
    val armed = s != null && width > 0f && abs(dx) >= width * distance
    LaunchedEffect(armed) { if (armed) haptic.performHapticFeedback(HapticFeedbackType.VirtualKey) }
    val drag = rememberDraggableState { d -> dx = (dx + d).coerceIn(if (end != null) -width else 0f, if (start != null) width else 0f) }
    Box(modifier.onSizeChanged { width = it.width.toFloat() }) {
        if (s != null) {
            val c = MaterialTheme.colorScheme
            val (tint, onTint) = swipeColors(s.tone, armed = false)
            val (solid, onSolid) = swipeColors(s.tone, armed = true)
            val fill by animateFloatAsState(if (armed) 1f else 0f, MaterialTheme.motionScheme.defaultSpatialSpec(), label = "fill")
            val fg = lerp(onTint, onSolid, fill.coerceIn(0f, 1f))
            val iconScale by animateFloatAsState(if (armed) 1.15f else 1f, MaterialTheme.motionScheme.fastSpatialSpec(), label = "icon")
            val gap = with(LocalDensity.current) { abs(dx).toDp() } - 12.dp
            val grow = (gap / PillHeight).coerceIn(0f, 1f)
            val labelled = gap >= PillHeight + 64.dp
            Box(
                Modifier.matchParentSize().clip(shape).background(c.surfaceContainerLow).padding(horizontal = 12.dp),
                contentAlignment = if (fromStart) Alignment.CenterStart else Alignment.CenterEnd,
            ) {
                Row(
                    Modifier
                        .width(gap.coerceAtLeast(PillHeight))
                        .height(PillHeight)
                        .graphicsLayer {
                            alpha = grow
                            scaleX = 0.5f + grow / 2; scaleY = scaleX
                            transformOrigin = TransformOrigin(if (fromStart) 0f else 1f, 0.5f)
                        }
                        .clip(CircleShape)
                        .background(tint)
                        .drawBehind {
                            val f = fill.coerceIn(0f, 1f)
                            if (f > 0f) {
                                val w = size.height + (size.width - size.height) * f
                                drawRoundRect(
                                    solid, alpha = (f * 4f).coerceAtMost(1f),
                                    topLeft = Offset(if (fromStart) 0f else size.width - w, 0f),
                                    size = Size(w, size.height), cornerRadius = CornerRadius(size.height / 2),
                                )
                            }
                        }
                        .padding(horizontal = (PillHeight - 24.dp) / 2),
                    horizontalArrangement = if (fromStart) Arrangement.Start else Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val label: @Composable () -> Unit = {
                        AnimatedVisibility(
                            labelled,
                            enter = fadeIn(MaterialTheme.motionScheme.fastEffectsSpec()) +
                                expandHorizontally(MaterialTheme.motionScheme.fastSpatialSpec(), expandFrom = if (fromStart) Alignment.Start else Alignment.End),
                            exit = fadeOut(MaterialTheme.motionScheme.fastEffectsSpec()) +
                                shrinkHorizontally(MaterialTheme.motionScheme.fastSpatialSpec(), shrinkTowards = if (fromStart) Alignment.Start else Alignment.End),
                        ) {
                            Text(s.label, color = fg, style = MaterialTheme.typography.labelLarge, maxLines = 1, softWrap = false,
                                modifier = Modifier.padding(start = if (fromStart) 10.dp else 0.dp, end = if (fromStart) 0.dp else 10.dp))
                        }
                    }
                    val icon: @Composable () -> Unit = {
                        Icon(s.icon, null, tint = fg, modifier = Modifier.size(24.dp).graphicsLayer { scaleX = iconScale; scaleY = iconScale })
                    }
                    if (fromStart) { icon(); label() } else { label(); icon() }
                }
            }
        }
        Box(
            Modifier
                .offset { IntOffset(dx.roundToInt(), 0) }
                .draggable(
                    state = drag,
                    orientation = Orientation.Horizontal,
                    enabled = start != null || end != null,
                    onDragStopped = {
                        val swipe = if (dx > 0f) start else if (dx < 0f) end else null
                        suspend fun move(to: Float) = animate(dx, to, animationSpec = spatial) { v, _ -> dx = v }
                        if (swipe == null || width <= 0f || abs(dx) < width * distance) {
                            move(0f)
                        } else if (swipe.leaves) {
                            move(if (dx > 0f) width else -width)
                            haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                            swipe.action()
                            dx = 0f
                        } else {
                            haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                            swipe.action()
                            move(0f)
                        }
                    },
                ),
        ) { content() }
    }
}

// ---------- More PCRM pieces: section headers, empty states, action cards, settings rows, dates, floating tabs ----------

/** A small pill with a number, for section headers. */
@Composable
fun CountPill(n: Int, container: Color = MaterialTheme.colorScheme.secondaryContainer, content: Color = MaterialTheme.colorScheme.onSecondaryContainer) {
    Surface(color = container, contentColor = content, shape = CircleShape) {
        Text("$n", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 10.dp, vertical = 2.dp))
    }
}

/**
 * A section header that stays at the top while its section scrolls under it (put it in a stickyHeader), with how many
 * rows the section holds. [urgent] turns it red; [hint] is a quieter line under it.
 */
@Composable
fun PinnedHeader(title: String, count: Int?, modifier: Modifier = Modifier, urgent: Boolean = false, hint: String? = null, trailing: (@Composable () -> Unit)? = null) {
    val c = MaterialTheme.colorScheme
    val tint = if (urgent) c.error else c.primary
    Surface(color = c.surface, modifier = modifier.fillMaxWidth()) {
        Column(Modifier.padding(start = 6.dp, end = 4.dp, top = 12.dp, bottom = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, style = MaterialTheme.typography.titleSmallEmphasized, color = tint, modifier = Modifier.weight(1f))
                if (trailing != null) trailing()
                if (count != null) {
                    Spacer(Modifier.width(8.dp))
                    if (urgent) CountPill(count, c.errorContainer, c.onErrorContainer) else CountPill(count)
                }
            }
            if (hint != null) Text(hint, style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
        }
    }
}

/** A switch that ticks as it flips, like the phone's own settings. */
@Composable
fun HapticSwitch(checked: Boolean, onCheckedChange: (Boolean) -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val haptic = LocalHapticFeedback.current
    Switch(
        checked = checked, enabled = enabled, modifier = modifier,
        onCheckedChange = {
            haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
            onCheckedChange(it)
        },
    )
}

/**
 * What a list shows when there is nothing in it: an expressive shape with an icon that springs in, a title, a line of
 * explanation and, if there is one, the thing to do about it.
 */
@Composable
fun EmptyState(
    icon: ImageVector, title: String, body: String, modifier: Modifier = Modifier,
    shape: androidx.graphics.shapes.RoundedPolygon = MaterialShapes.Cookie9Sided,
    action: (@Composable () -> Unit)? = null,
) {
    val grow = remember { androidx.compose.animation.core.Animatable(0.6f) }
    val spec = MaterialTheme.motionScheme.slowSpatialSpec<Float>()
    LaunchedEffect(Unit) { grow.animateTo(1f, spec) }
    Column(
        modifier.fillMaxWidth().padding(top = 40.dp, bottom = 24.dp, start = 24.dp, end = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            Modifier
                .size(112.dp)
                .graphicsLayer { scaleX = grow.value; scaleY = grow.value; rotationZ = (1f - grow.value) * -60f }
                .clip(shape.toShape())
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(48.dp))
        }
        Spacer(Modifier.height(4.dp))
        Text(title, style = MaterialTheme.typography.headlineSmallEmphasized, textAlign = TextAlign.Center)
        Text(body, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        if (action != null) action()
    }
}

/** Something a list needs you to do, as a tinted card at its top with one button. */
@Composable
fun ActionCard(title: String, body: String, button: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        onClick = onClick,
        color = MaterialTheme.colorScheme.tertiaryContainer,
        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
        shape = RoundedCornerShape(Corner.lgPlus),
        modifier = modifier.fillMaxWidth().padding(bottom = 4.dp),
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(body, style = MaterialTheme.typography.bodyMedium)
            }
            Spacer(Modifier.width(8.dp))
            Button(
                onClick = onClick, shapes = ButtonDefaults.shapes(),
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.tertiary, contentColor = MaterialTheme.colorScheme.onTertiary),
            ) { Text(button) }
        }
    }
}

/**
 * One row of a segmented settings list: row [index] of [count], with large outer corners, small inner ones and a
 * thin gap between rows. Built on ListItem so it takes the same slots.
 */
@Composable
fun SegItem(
    index: Int, count: Int, headline: String, supporting: String? = null, modifier: Modifier = Modifier,
    supportingColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    leading: (@Composable () -> Unit)? = null, trailing: (@Composable () -> Unit)? = null, onClick: (() -> Unit)? = null,
) {
    val shape = segShape(index, count)
    ListItem(
        headlineContent = { Text(headline) },
        supportingContent = supporting?.let { { Text(it, color = supportingColor) } },
        leadingContent = leading, trailingContent = trailing,
        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = modifier
            .fillMaxWidth()
            .padding(bottom = SegGap)
            .clip(shape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
    )
}

/** The calendar in a dialog, starting on [initial]; [allowed] greys out days you can't pick. */
@Composable
fun DayPickerDialog(
    initial: LocalDate, onPick: (LocalDate) -> Unit, onDismiss: () -> Unit,
    allowed: (LocalDate) -> Boolean = { true }, title: String? = null, confirm: String = "OK",
) {
    val utc = java.time.ZoneOffset.UTC
    val day = { ms: Long -> java.time.Instant.ofEpochMilli(ms).atZone(utc).toLocalDate() }
    val state = rememberDatePickerState(
        initialSelectedDateMillis = initial.atStartOfDay(utc).toInstant().toEpochMilli(),
        selectableDates = object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long) = allowed(day(utcTimeMillis))
        },
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(shapes = ButtonDefaults.shapes(), onClick = {
                state.selectedDateMillis?.let { onPick(day(it)) }
                onDismiss()
            }) { Text(confirm) }
        },
        dismissButton = { TextButton(shapes = ButtonDefaults.shapes(), onClick = onDismiss) { Text("Cancel") } },
    ) {
        if (title == null) DatePicker(state) else DatePicker(state, title = { Text(title, Modifier.padding(start = 24.dp, top = 16.dp)) })
    }
}

/** One tab of [FloatingTabs]. */
class TabDest(val title: String, val on: ImageVector, val off: ImageVector)

/**
 * The tabs as a floating pill centred at the bottom, as in M3 Expressive: the tab you are on is a filled pill with its
 * name, the others just their icons, and the filled pill slides and grows as you switch. [badges] gives a count per tab.
 */
@Composable
fun FloatingTabs(dests: List<TabDest>, tab: Int, badges: (Int) -> Int, go: (Int) -> Unit, modifier: Modifier = Modifier) {
    val c = MaterialTheme.colorScheme
    val motion = MaterialTheme.motionScheme
    val haptic = LocalHapticFeedback.current
    Surface(shape = CircleShape, color = c.surfaceContainerHighest, shadowElevation = 3.dp, modifier = modifier) {
        Row(Modifier.padding(8.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            dests.forEachIndexed { i, d ->
                val selected = tab == i
                val bg by animateColorAsState(if (selected) c.secondaryContainer else Color.Transparent, motion.defaultEffectsSpec(), label = "tabBg")
                Surface(
                    onClick = { if (!selected) haptic.performHapticFeedback(HapticFeedbackType.VirtualKey); go(i) },
                    shape = CircleShape, color = bg,
                    contentColor = if (selected) c.onSecondaryContainer else c.onSurfaceVariant,
                    modifier = Modifier.semantics { this.selected = selected; role = Role.Tab },
                ) {
                    Row(
                        Modifier.animateContentSize(motion.defaultSpatialSpec()).height(48.dp).padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val n = badges(i)
                        Box {
                            Icon(if (selected) d.on else d.off, contentDescription = if (selected) null else d.title)
                            if (n > 0) Badge(Modifier.align(Alignment.TopEnd).offset(x = 8.dp, y = (-4).dp)) { Text(if (n > 99) "99+" else "$n") }
                        }
                        if (selected) {
                            Spacer(Modifier.width(8.dp))
                            Text(d.title, style = MaterialTheme.typography.labelLarge, maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}


// ---------- Bottom actions and selecting several ----------

/**
 * The screen's main buttons, pinned to the bottom where a thumb reaches them (as in PCRM), on the screen's colour so
 * the list scrolls away under it. Put it last in a Column under a weight(1f) list.
 */
@Composable
fun BottomActions(modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.surface, content: @Composable RowScope.() -> Unit) {
    Surface(color = color, modifier = modifier.fillMaxWidth()) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically, content = content)
    }
}

/** A big full-width button for [BottomActions]. */
@Composable
fun RowScope.BigButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, tonal: Boolean = false, icon: ImageVector? = null, destructive: Boolean = false) {
    val inner: @Composable RowScope.() -> Unit = {
        icon?.let { Icon(it, null, Modifier.size(20.dp)); Spacer(Modifier.width(8.dp)) }
        Text(text, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    val m = modifier.weight(1f).heightIn(min = 56.dp)
    val c = MaterialTheme.colorScheme
    if (tonal) FilledTonalButton(onClick = onClick, modifier = m, enabled = enabled, shapes = ButtonDefaults.shapes(), content = inner,
        colors = if (destructive) ButtonDefaults.filledTonalButtonColors(containerColor = c.errorContainer, contentColor = c.onErrorContainer) else ButtonDefaults.filledTonalButtonColors())
    else Button(onClick = onClick, modifier = m, enabled = enabled, shapes = ButtonDefaults.shapes(), content = inner)
}

/** The main button of [BottomActions] as just its icon (filled, in the accent colour), at the right end. */
@Composable
fun IconBigButton(icon: ImageVector, description: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    Button(onClick = onClick, modifier = modifier.heightIn(min = 56.dp).widthIn(min = 72.dp), enabled = enabled, shapes = ButtonDefaults.shapes()) {
        Icon(icon, description, Modifier.size(24.dp))
    }
}

/**
 * Shown at the bottom while rows are selected: how many (and [summary], e.g. their total), a way out, and what can be
 * done to all of them at once.
 */
@Composable
fun SelectionBar(count: Int, summary: String?, onClear: () -> Unit, modifier: Modifier = Modifier, actions: @Composable RowScope.() -> Unit) {
    Surface(color = MaterialTheme.colorScheme.secondaryContainer, contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        shape = RoundedCornerShape(Corner.xl), shadowElevation = 3.dp, modifier = modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
        Row(Modifier.padding(start = 4.dp, end = 12.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onClear, shapes = IconButtonDefaults.shapes()) { Icon(Icons.Default.Close, "Stop selecting") }
            Column(Modifier.weight(1f)) {
                // One line each, cut short if need be: wrapping squeezes them into a tall, narrow column.
                Text("$count selected", style = MaterialTheme.typography.titleSmall, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                summary?.let { Text(it, style = MaterialTheme.typography.bodySmall, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically, content = actions)
        }
    }
}

/** A row's tap and long press, clipped to [shape] so the press highlight has the row's rounded corners. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
fun Modifier.rowClicks(shape: Shape, onClick: (() -> Unit)?, onLongClick: (() -> Unit)?): Modifier =
    if (onClick == null && onLongClick == null) this.clip(shape)
    else this.clip(shape).combinedClickable(onClick = onClick ?: {}, onLongClick = onLongClick)

// ---------- Shared bits so every screen looks and behaves the same ----------

/** Every named thing's colour (categories, accounts, tiers), provided once at the root so any field or row can show it. */
val LocalTones = staticCompositionLocalOf<(String) -> NameTone?> { { null } }

/** The colour dot for a name, for [Dropdown]s and chips. */
@Composable
fun nameDots(): (String) -> Color? { val t = LocalTones.current; return { t(it)?.dot } }

/** A dialog's main button: filled, and red when it takes something away. */
@Composable
fun ConfirmButton(text: String, onClick: () -> Unit, enabled: Boolean = true, destructive: Boolean = false) {
    Button(
        onClick = onClick, enabled = enabled, shapes = ButtonDefaults.shapes(),
        colors = if (destructive) ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error, contentColor = MaterialTheme.colorScheme.onError)
        else ButtonDefaults.buttonColors(),
    ) { Text(text) }
}

/** A dialog's way out. */
@Composable
fun DismissButton(text: String = "Cancel", onClick: () -> Unit) {
    TextButton(onClick = onClick, shapes = ButtonDefaults.shapes()) { Text(text) }
}

/** A quiet line explaining how something works. */
@Composable
fun Hint(text: String, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.onSurfaceVariant) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = color, modifier = modifier)
}

/** The title at the top of a form, in a sheet or a page. */
@Composable
fun FormTitle(text: String, modifier: Modifier = Modifier) {
    Text(text, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, modifier = modifier)
}

/** A heading inside a settings section, quieter than [SectionTitle]. */
@Composable
fun SubTitle(text: String, modifier: Modifier = Modifier) {
    Text(text, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.padding(start = 16.dp, top = 12.dp, bottom = 8.dp))
}

/** A small label that says what state something is in; not a button. */
@Composable
fun StatusPill(text: String, modifier: Modifier = Modifier) {
    Text(
        text, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSecondaryContainer,
        modifier = modifier.clip(CircleShape).background(MaterialTheme.colorScheme.secondaryContainer).padding(horizontal = 12.dp, vertical = 6.dp),
    )
}

/** Something wrong the screen needs you to know about, as a red card: a title and its details. */
@Composable
fun WarningCard(title: String, lines: List<String> = emptyList(), modifier: Modifier = Modifier) {
    Surface(color = MaterialTheme.colorScheme.errorContainer, contentColor = MaterialTheme.colorScheme.onErrorContainer,
        shape = RoundedCornerShape(Corner.lgPlus), modifier = modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            lines.forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
        }
    }
}


/** A "⋮" menu of actions, in the same rounded style as the picker menus. */
@Composable
fun ActionMenu(enabled: Boolean = true, content: @Composable ActionMenuScope.() -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }, enabled = enabled, shapes = IconButtonDefaults.shapes()) { Icon(Icons.Default.MoreVert, "More") }
        MenuSurface(open, { open = false }) { ActionMenuScope(this) { open = false }.content() }
    }
}

class ActionMenuScope(private val column: ColumnScope, val close: () -> Unit) : ColumnScope by column {
    /** One action: its icon, its name, red when it takes something away. */
    @Composable
    fun Action(text: String, icon: ImageVector, enabled: Boolean = true, destructive: Boolean = false, onClick: () -> Unit) {
        val c = MaterialTheme.colorScheme
        val fg = when { !enabled -> c.onSurface.copy(alpha = 0.38f); destructive -> c.error; else -> c.onSurface }
        Surface(onClick = { close(); onClick() }, enabled = enabled, shape = RoundedCornerShape(Corner.lgPlus), color = Color.Transparent, contentColor = fg, modifier = Modifier.fillMaxWidth()) {
            Row(Modifier.heightIn(min = 48.dp).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, null, Modifier.size(20.dp)); Spacer(Modifier.width(12.dp))
                Text(text, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

/**
 * A round button that jumps a list back to where it starts (the top, or with [up] false the newest at the bottom),
 * shown once you've scrolled away; it opens out at the left of the bottom bar, the bar's other buttons making room.
 */
@Composable
fun RowScope.JumpButton(visible: Boolean, up: Boolean = true, onClick: () -> Unit) =
    SlideButton(visible, if (up) Icons.Default.ArrowUpward else Icons.Default.ArrowDownward, if (up) "Back to the top" else "Back to the newest", onClick)

/**
 * A round icon button at the left of a bottom bar that slides in when [visible], pushing what's beside it over: the
 * [JumpButton], or a ✕ that clears a search's filters once any are set.
 */
@Composable
fun RowScope.SlideButton(visible: Boolean, icon: ImageVector, description: String, onClick: () -> Unit) {
    val m = MaterialTheme.motionScheme
    val haptic = LocalHapticFeedback.current
    androidx.compose.animation.AnimatedVisibility(
        visible,
        enter = androidx.compose.animation.expandHorizontally(m.defaultSpatialSpec()) + fadeIn(m.defaultEffectsSpec()),
        exit = androidx.compose.animation.shrinkHorizontally(m.defaultSpatialSpec()) + fadeOut(m.fastEffectsSpec()),
    ) {
        Box(Modifier.padding(end = 8.dp)) {
            FilledTonalIconButton(onClick = { haptic.performHapticFeedback(HapticFeedbackType.VirtualKey); onClick() }, modifier = Modifier.size(56.dp), shapes = IconButtonDefaults.shapes()) {
                Icon(icon, description)
            }
        }
    }
}

/**
 * The bin in a [SelectionBar]: an icon in the error colour, greyed while nothing is selected. Use the same one on
 * every screen that removes rows, and confirm before removing several.
 */
@Composable
fun DeleteAction(count: Int, onClick: () -> Unit) {
    IconButton(onClick = onClick, enabled = count > 0, shapes = IconButtonDefaults.shapes()) {
        Icon(Icons.Outlined.Delete, "Delete $count", tint = if (count > 0) MaterialTheme.colorScheme.error else LocalContentColor.current.copy(alpha = 0.38f))
    }
}

/**
 * For fields you only tap (dates, dropdowns): Enter in the box before goes past them to the next one you type in. A
 * tap still opens them, through a clickable laid over them.
 */
fun Modifier.skipFocus(): Modifier = focusProperties { canFocus = false }

/**
 * Back while rows are selected stops selecting. With predictive back the selection bar sinks and fades as you swipe
 * (read [State.value] in [backProgress]), and the selection clears when you let go; swipe away to keep it.
 */
@Composable
fun selectionBack(active: Boolean, clear: () -> Unit): State<Float> {
    val progress = remember { mutableFloatStateOf(0f) }
    androidx.activity.compose.PredictiveBackHandler(enabled = active) { events ->
        try {
            events.collect { progress.floatValue = it.progress }
            clear()
        } finally {
            progress.floatValue = 0f
        }
    }
    return progress
}

/** Moves a selection bar down and fades it with a back swipe's [progress] (from [selectionBack]). */
fun Modifier.backProgress(progress: State<Float>): Modifier = graphicsLayer {
    val p = progress.value
    translationY = p * 24.dp.toPx()
    alpha = 1f - 0.5f * p
    scaleX = 1f - 0.05f * p; scaleY = scaleX
}

/**
 * The bottom of a list screen: its usual [BottomActions], or the [SelectionBar] while rows are picked, sliding
 * between the two.
 */
@Composable
fun SwapBottom(selecting: Boolean, selection: @Composable () -> Unit, normal: @Composable () -> Unit) {
    val m = MaterialTheme.motionScheme
    androidx.compose.animation.AnimatedContent(
        selecting,
        transitionSpec = {
            (fadeIn(m.defaultEffectsSpec()) + androidx.compose.animation.slideInVertically(m.defaultSpatialSpec()) { it / 2 }) togetherWith
                (fadeOut(m.fastEffectsSpec()) + androidx.compose.animation.slideOutVertically(m.fastSpatialSpec()) { it / 2 })
        },
        label = "bottom",
    ) { if (it) selection() else normal() }
}
