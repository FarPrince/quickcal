@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalSharedTransitionApi::class)

package dev.m3e

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.SeekableTransitionState
import androidx.compose.animation.core.rememberTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import kotlin.coroutines.cancellation.CancellationException

/** How long going back takes, and so how far a back swipe has to travel. Shared elements use the same time. */
const val BACK_MS = 400

/** The page transition in progress, so an avatar or cover can travel between pages with [sharedBetweenPages]. */
val LocalPageShared = staticCompositionLocalOf<SharedTransitionScope?> { null }
val LocalPageAnim = staticCompositionLocalOf<AnimatedVisibilityScope?> { null }

/**
 * A stack of pages, as PCRM and Budget have: [stack] is the pages from the root to the one on top, [pop] removes the
 * top one. Opening a page grows it in over the last (0.94 → 1, fading in, the old one growing to 1.04 and fading out);
 * going back reverses it.
 *
 * Back follows the finger. While a back swipe is in progress the page underneath shows at once, the page on top stays
 * solid and shrinks to 0.9 with the finger, and it only fades in the last quarter, which the gesture reaches after the
 * user lets go. Fading it with the finger made an early release look like a failed back. These are tweens of
 * [BACK_MS], since the gesture maps the finger to time. Swiping away cancels, and the page springs back.
 *
 * [key] tells pages apart (give each page a stable key); [page] draws one.
 */
@Composable
fun <P : Any> PageStack(
    stack: List<P>, pop: () -> Unit, modifier: Modifier = Modifier,
    key: (P) -> Any = { it }, page: @Composable (P) -> Unit,
) {
    val target = stack.last() to stack.size
    val seek = remember { SeekableTransitionState(target) }
    LaunchedEffect(target) { seek.animateTo(target) }
    PredictiveBackHandler(enabled = stack.size > 1) { progress ->
        val previous = stack[stack.lastIndex - 1] to stack.size - 1
        try {
            progress.collect { seek.seekTo(it.progress, targetState = previous) }
            pop()
        } catch (e: CancellationException) {
            seek.animateTo(seek.currentState)
            throw e
        }
    }
    val transition = rememberTransition(seek, label = "pages")
    val motion = MaterialTheme.motionScheme
    SharedTransitionLayout(modifier) {
        transition.AnimatedContent(
            contentKey = { key(it.first) },
            transitionSpec = {
                if (targetState.second >= initialState.second) {
                    (fadeIn(motion.defaultEffectsSpec()) + scaleIn(motion.defaultSpatialSpec(), initialScale = 0.94f) togetherWith
                        fadeOut(motion.fastEffectsSpec()) + scaleOut(motion.defaultSpatialSpec(), targetScale = 1.04f))
                        .apply { targetContentZIndex = 1f }
                } else {
                    (fadeIn(tween(BACK_MS / 4)) + scaleIn(tween(BACK_MS), initialScale = 1.04f) togetherWith
                        scaleOut(tween(BACK_MS), targetScale = 0.9f) + fadeOut(tween(BACK_MS / 4, delayMillis = BACK_MS * 3 / 4)))
                        .apply { targetContentZIndex = 0f }
                }
            },
        ) { (p, _) ->
            CompositionLocalProvider(LocalPageShared provides this@SharedTransitionLayout, LocalPageAnim provides this) {
                Surface(color = MaterialTheme.colorScheme.surface) { page(p) }
            }
        }
    }
}

/**
 * Marks something (an avatar, a cover) that moves between two pages of a [PageStack] under the same [key]. It moves on
 * the back time, so during a back swipe it travels with the finger. Does nothing outside a page transition.
 */
@Composable
fun Modifier.sharedBetweenPages(key: String?): Modifier {
    val shared = LocalPageShared.current
    val anim = LocalPageAnim.current
    if (shared == null || anim == null || key == null) return this
    return with(shared) {
        this@sharedBetweenPages.sharedElement(
            rememberSharedContentState(key), anim,
            boundsTransform = { _, _ -> tween(BACK_MS, easing = FastOutSlowInEasing) },
        )
    }
}
