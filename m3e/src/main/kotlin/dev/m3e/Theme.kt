@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package dev.m3e

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.expressiveLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

/**
 * The expressive theme both apps use: the wallpaper's colours (dynamic colour, Android 12 and newer), light or dark
 * as the system says, and the expressive motion scheme, whose springs every component here reads. [pureBlack] makes
 * the dark surfaces black, for OLED screens.
 */
@Composable
fun M3ETheme(
    dark: Boolean = isSystemInDarkTheme(), dynamic: Boolean = true, pureBlack: Boolean = false,
    content: @Composable () -> Unit,
) {
    val ctx = LocalContext.current
    val scheme = remember(dark, dynamic, pureBlack, ctx.resources.configuration) {
        val base = when {
            dynamic && Build.VERSION.SDK_INT >= 31 -> if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
            dark -> darkColorScheme()
            else -> expressiveLightColorScheme()
        }
        if (dark && pureBlack) base.pureBlack() else base
    }
    MaterialExpressiveTheme(colorScheme = scheme, motionScheme = MotionScheme.expressive(), content = content)
}

/** The dark scheme with black surfaces; the containers keep their steps so cards still stand apart. */
fun ColorScheme.pureBlack(): ColorScheme = copy(
    background = Color.Black, surface = Color.Black, surfaceContainerLowest = Color.Black,
)
