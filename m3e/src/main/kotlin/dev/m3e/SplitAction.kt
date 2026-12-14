@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package dev.m3e

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SplitButtonDefaults
import androidx.compose.material3.SplitButtonLayout
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/**
 * One action and its variants, as PCRM's Done and its snooze lengths: the action on the left, a menu half on the right
 * whose arrow turns while its [PickerMenu] of [options] is open. Use it instead of a row of equal buttons.
 */
@Composable
fun SplitAction(
    text: String, onClick: () -> Unit, options: List<String>, onPick: (String) -> Unit, modifier: Modifier = Modifier,
    icon: ImageVector? = null, menuDescription: String = "More options",
) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        SplitButtonLayout(
            leadingButton = {
                SplitButtonDefaults.LeadingButton(onClick = onClick) {
                    if (icon != null) {
                        Icon(icon, contentDescription = null, modifier = Modifier.size(SplitButtonDefaults.LeadingIconSize))
                        Spacer(Modifier.width(6.dp))
                    }
                    Text(text, maxLines = 1)
                }
            },
            trailingButton = {
                SplitButtonDefaults.TrailingButton(
                    checked = open, onCheckedChange = { open = it },
                    modifier = Modifier.semantics { contentDescription = menuDescription },
                ) {
                    val turn by animateFloatAsState(if (open) 180f else 0f, MaterialTheme.motionScheme.defaultSpatialSpec(), label = "turn")
                    Icon(
                        Icons.Default.KeyboardArrowDown, contentDescription = null,
                        modifier = Modifier.size(SplitButtonDefaults.TrailingIconSize).graphicsLayer { rotationZ = turn },
                    )
                }
            },
        )
        PickerMenu(open, { open = false }, options, null, onPick)
    }
}
