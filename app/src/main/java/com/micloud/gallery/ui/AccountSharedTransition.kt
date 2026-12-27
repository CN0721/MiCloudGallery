package com.micloud.gallery.ui

import androidx.compose.ui.unit.dp
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier

@OptIn(ExperimentalSharedTransitionApi::class)
data class SharedNavScope(
    val shared: SharedTransitionScope,
    val visibility: AnimatedVisibilityScope,
)

val LocalSharedNavScope = staticCompositionLocalOf<SharedNavScope?> { null }

@OptIn(ExperimentalSharedTransitionApi::class)
private val AccountBoundsTransform = BoundsTransform { _, _ ->
    spring(dampingRatio = 0.62f, stiffness = 380f)
}

@OptIn(ExperimentalSharedTransitionApi::class)
private val AccountElementBoundsTransform = BoundsTransform { _, _ ->
    spring(dampingRatio = 0.68f, stiffness = 420f)
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun Modifier.sharedAccountBounds(key: String): Modifier {
    val scope = LocalSharedNavScope.current ?: return this
    val state = with(scope.shared) { rememberSharedContentState(key) }
    return with(scope.shared) {
        this@sharedAccountBounds.sharedBounds(
            sharedContentState = state,
            animatedVisibilityScope = scope.visibility,
            enter = fadeIn(tween(100)),
            exit = fadeOut(tween(90)),
            boundsTransform = AccountBoundsTransform,
            resizeMode = SharedTransitionScope.ResizeMode.RemeasureToBounds,
            clipInOverlayDuringTransition = OverlayClip(squircle(26.dp)),
        )
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun Modifier.sharedAccountElement(key: String): Modifier {
    val scope = LocalSharedNavScope.current ?: return this
    val state = with(scope.shared) { rememberSharedContentState(key) }
    return with(scope.shared) {
        this@sharedAccountElement.sharedElement(
            sharedContentState = state,
            animatedVisibilityScope = scope.visibility,
            boundsTransform = AccountElementBoundsTransform,
        )
    }
}
