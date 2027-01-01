package com.henriquesebastiao.downtify.ui.navigation

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import com.henriquesebastiao.downtify.core.model.PodcastShow
import com.henriquesebastiao.downtify.core.designsystem.component.ArtworkPreviews
import com.henriquesebastiao.downtify.core.designsystem.component.LocalArtworkPreviews
import com.henriquesebastiao.downtify.ui.common.LocalCoverUrls

private class Host(val shared: SharedTransitionScope, val nav: NavHostController)
private class Page(val entry: NavBackStackEntry, val visibility: AnimatedVisibilityScope)
private val LocalHost = staticCompositionLocalOf<Host?> { null }
private val LocalPage = staticCompositionLocalOf<Page?> { null }

// Keep the exact originating tile with this detail page, including when another
// page is pushed on top. Never retain the original composable, bitmap or screen.
internal class CoverOrigin : ViewModel() {
    var key: String? = null
    var show: PodcastShow? = null
}

@Composable
internal fun CoverMotionHost(nav: NavHostController, content: @Composable () -> Unit) {
    val previews = remember(nav, LocalCoverUrls.current) { ArtworkPreviews() }
    SharedTransitionLayout(Modifier.background(MaterialTheme.colorScheme.surface)) {
        CompositionLocalProvider(
            LocalArtworkPreviews provides previews,
            LocalHost provides remember(this, nav) { Host(this, nav) },
            content = content,
        )
    }
}

internal inline fun <reified T : Any> NavGraphBuilder.coverPage(
    crossinline content: @Composable (NavBackStackEntry) -> Unit,
) {
    composable<T>(
        enterTransition = {
            if (initialState.detail() || targetState.detail()) fadeIn(tween(275, delayMillis = 72, easing = LinearOutSlowInEasing)) else null
        },
        exitTransition = {
            if (initialState.detail() || targetState.detail()) fadeOut(tween(196, easing = LinearEasing)) else null
        },
    ) { entry -> CoverPage(this, entry) { content(entry) } }
}

internal fun NavBackStackEntry.detail() = destination.hasRoute<PlaylistRoute>() ||
    destination.hasRoute<AlbumRoute>() || destination.hasRoute<LikedRoute>() || destination.hasRoute<ShowRoute>()

@Composable
internal fun CoverPage(scope: AnimatedVisibilityScope, entry: NavBackStackEntry, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalPage provides remember(scope, entry) { Page(entry, scope) }, content = content)
}

// Keep the outgoing art opaque until the incoming one is in place. Scale the
// two real renderings (including mosaics) without resizing image requests each frame.
private val coverTravel = BoundsTransform { _, _ -> tween(390, easing = FastOutSlowInEasing) }

@Composable
private fun Host.movingCover(page: Page, key: String) = with(shared) {
    Modifier.sharedBounds(
        sharedContentState = rememberSharedContentState(key),
        animatedVisibilityScope = page.visibility,
        boundsTransform = coverTravel,
        resizeMode = SharedTransitionScope.ResizeMode.scaleToBounds(),
        enter = fadeIn(tween(150, delayMillis = 140)),
        exit = fadeOut(tween(100, delayMillis = 275)),
    )
}

internal class CoverLink(val artwork: Modifier, val open: () -> Unit)

@Composable
internal fun coverLink(id: String?, onClick: () -> Unit, show: PodcastShow? = null): CoverLink {
    val host = LocalHost.current
    val page = LocalPage.current
    if (id == null || host == null || page == null) return CoverLink(Modifier, onClick)
    val key = "${page.entry.id}/$id"
    return CoverLink(host.movingCover(page, key)) {
        if (host.nav.currentBackStackEntry === page.entry) {
            onClick()
            val next = host.nav.currentBackStackEntry
            if (next != null && next !== page.entry && next.detail()) {
                val origin = ViewModelProvider.create(next)[CoverOrigin::class]
                origin.key = key
                origin.show = show
            }
        }
    }
}

@Composable
internal fun coverOrigin(): CoverOrigin? {
    val entry = LocalPage.current?.entry ?: return null
    return remember(entry) { ViewModelProvider.create(entry)[CoverOrigin::class] }
}

@Composable
internal fun Modifier.destinationCover(): Modifier {
    val host = LocalHost.current ?: return this
    val page = LocalPage.current ?: return this
    val key = coverOrigin()?.key ?: return this
    return then(host.movingCover(page, key))
}
