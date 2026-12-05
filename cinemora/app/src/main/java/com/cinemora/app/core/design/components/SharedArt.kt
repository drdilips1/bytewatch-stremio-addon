package com.cinemora.app.core.design.components

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.material3.MaterialTheme
import java.util.UUID

/** Set by the navigation host; absent in previews and tests, where shared artwork is simply left out. */
@OptIn(ExperimentalSharedTransitionApi::class)
val LocalSharedScope = staticCompositionLocalOf<SharedTransitionScope?> { null }
val LocalNavScope = compositionLocalOf<AnimatedVisibilityScope?> { null }

/**
 * Remembers which card was tapped. The same poster can sit in several rows at once, and only
 * the one the user touched should fly to the title page.
 */
object SharedArt {
    var tapped by mutableStateOf<String?>(null)
    fun key(titleId: String) = "art-$titleId"
}

/** A stable id for one card on screen, kept across navigation so the poster can fly back. */
@Composable
fun rememberCardInstance(): String = rememberSaveable { UUID.randomUUID().toString() }

/** Shares bounds with the matching artwork on the next screen when both scopes are present. */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun Modifier.sharedArt(key: String?, enabled: Boolean = true): Modifier {
    val shared = LocalSharedScope.current
    val nav = LocalNavScope.current
    if (key == null || !enabled || shared == null || nav == null) return this
    return with(shared) {
        this@sharedArt.sharedBounds(
            rememberSharedContentState(key),
            animatedVisibilityScope = nav,
            clipInOverlayDuringTransition = OverlayClip(MaterialTheme.shapes.small),
        )
    }
}
