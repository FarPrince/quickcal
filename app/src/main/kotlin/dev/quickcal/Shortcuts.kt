package dev.quickcal

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.drawable.Icon
import android.os.Bundle
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.graphics.vector.VectorGroup
import androidx.compose.ui.graphics.vector.VectorPath
import dev.m3e.toneOf
import dev.quickcal.ui.ICONS
import kotlinx.coroutines.flow.MutableStateFlow
import android.graphics.Path as AndroidPath

/** How many the launcher shows when the app's icon is long-pressed. */
const val SHOWN_SHORTCUTS = 4

private const val EXTRA = "shortcut"

/** The shortcut that was just tapped, waiting for the app to act on it. */
object Launch {
    val pending = MutableStateFlow<String?>(null)
}

/**
 * Where shortcuts point. It isn't exported, so only the launcher acting for this app can open it: were the main
 * screen to take "add an event" from its intent, any app on the phone could write to the calendar.
 */
class ShortcutActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Not on a recreation: that would add the same event again.
        if (savedInstanceState == null) intent.getStringExtra(EXTRA)?.let { Launch.pending.value = it }
        startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        finish()
    }
}

fun AppData.shortcutName(s: Shortcut): String = s.name.ifBlank { presets.firstOrNull { it.id == s.preset }?.name.orEmpty() }

private fun info(context: Context, data: AppData, s: Shortcut, rank: Int): ShortcutInfo? {
    val preset = data.presets.firstOrNull { it.id == s.preset } ?: return null
    val name = data.shortcutName(s)
    return ShortcutInfo.Builder(context, s.id)
        .setShortLabel(name)
        .setLongLabel(name)
        .setIcon(Icon.createWithAdaptiveBitmap(shortcutIcon(context, preset)))
        .setIntent(Intent(context, ShortcutActivity::class.java).setAction(Intent.ACTION_VIEW).putExtra(EXTRA, s.id))
        .setRank(rank)
        .build()
}

/** Brings the launcher in line with the list: the first few in the menu, and any on the home screen up to date. */
fun publishShortcuts(context: Context, data: AppData) {
    val manager = context.getSystemService(ShortcutManager::class.java) ?: return
    val all = data.shortcuts.mapIndexedNotNull { i, s -> info(context, data, s, i) }
    val ids = all.map { it.id }.toSet()
    val pinned = manager.pinnedShortcuts.map { it.id }.toSet()
    // One that was deleted or lost its preset may be back, by Undo.
    manager.enableShortcuts(pinned.filter { it in ids })
    manager.dynamicShortcuts = all.take(minOf(SHOWN_SHORTCUTS, manager.maxShortcutCountPerActivity))
    manager.updateShortcuts(all.filter { it.id in pinned })
    // Home screen icons can't be taken away, only greyed out.
    (pinned - ids).takeIf { it.isNotEmpty() }?.let { manager.disableShortcuts(it.toList(), "No longer in Quickcal") }
}

/** Asks the launcher to put [s] on the home screen; false where it can't. */
fun pinShortcut(context: Context, data: AppData, s: Shortcut): Boolean {
    val manager = context.getSystemService(ShortcutManager::class.java) ?: return false
    if (!manager.isRequestPinShortcutSupported) return false
    val info = info(context, data, s, 0) ?: return false
    return manager.requestPinShortcut(info, null)
}

/** The preset's badge as an adaptive icon: its symbol on its colour, inside the part no launcher mask cuts off. */
fun shortcutIcon(context: Context, preset: Preset): Bitmap {
    val size = (108 * context.resources.displayMetrics.density).toInt()
    val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val tone = toneOf(preset.color, false)
    canvas.drawColor(tone.container.toArgb())
    val vector = ICONS[preset.icon] ?: ICONS.getValue("event")
    val glyph = size * 44 / 108f
    canvas.translate((size - glyph) / 2, (size - glyph) / 2)
    canvas.scale(glyph / vector.viewportWidth, glyph / vector.viewportHeight)
    draw(canvas, vector.root, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = tone.content.toArgb() })
    return bitmap
}

/** Material's icons are filled paths in plain groups, so there is nothing else to draw. */
private fun draw(canvas: Canvas, group: VectorGroup, paint: Paint) {
    for (node in group) when (node) {
        is VectorGroup -> draw(canvas, node, paint)
        is VectorPath -> {
            val path = PathParser().addPathNodes(node.pathData).toPath().asAndroidPath()
            if (node.pathFillType == PathFillType.EvenOdd) path.fillType = AndroidPath.FillType.EVEN_ODD
            canvas.drawPath(path, paint)
        }
    }
}
