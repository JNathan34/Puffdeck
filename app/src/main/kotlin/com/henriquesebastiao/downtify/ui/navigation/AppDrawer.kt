package com.henriquesebastiao.downtify.ui.navigation

import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemGestures
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DrawerState
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.henriquesebastiao.downtify.R
import com.henriquesebastiao.downtify.core.designsystem.component.PhonePreviews
import com.henriquesebastiao.downtify.core.designsystem.theme.DowntifyShape
import com.henriquesebastiao.downtify.core.designsystem.theme.DowntifyTheme
import com.henriquesebastiao.downtify.core.designsystem.theme.Spacing
import com.henriquesebastiao.downtify.core.network.SocialProfile
import kotlin.math.abs
import kotlinx.coroutines.launch

/** Let child scroll and swipe handlers claim a drag first, including at the ends of a carousel. */
@Composable
private fun Modifier.openDrawerFromEdge(state: DrawerState, enabled: Boolean): Modifier {
    // Keep the animation alive when the gesture detector detaches as opening begins.
    val scope = rememberCoroutineScope()
    if (!enabled || !state.isClosed || state.isAnimationRunning) return this
    val gestures = WindowInsets.systemGestures
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    val rtl = direction == LayoutDirection.Rtl
    return pointerInput(state, gestures, rtl, density) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val start = if (rtl) size.width - down.position.x else down.position.x
            // Android can reserve the outermost pixels for Back. Also accept the strip just inside it.
            val inset = if (rtl) gestures.getRight(density, direction) else gestures.getLeft(density, direction)
            if (start > inset + 24.dp.toPx()) return@awaitEachGesture
            while (true) {
                val change = awaitPointerEvent().changes.singleOrNull() ?: break
                if (!change.pressed || change.id != down.id || change.isConsumed) break
                val delta = change.position - down.position
                val travel = if (rtl) -delta.x else delta.x
                if (delta.getDistance() < viewConfiguration.touchSlop) continue
                if (travel <= abs(delta.y) * 1.5f) break
                if (travel >= 40.dp.toPx()) {
                    change.consume()
                    scope.launch { state.open() }
                    break
                }
            }
        }
    }
}

/** A modal drawer above the navigation bar and mini player. Material handles closing gestures. */
@Composable
fun AppDrawer(
    drawerState: DrawerState,
    selected: DrawerDestination?,
    onSelect: (DrawerDestination) -> Unit,
    modifier: Modifier = Modifier,
    destinations: List<DrawerDestination> = DrawerDestination.entries,
    username: String = "",
    account: String = "",
    synced: SocialProfile? = null,
    edgeSwipeEnabled: Boolean = true,
    onProfile: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val local = rememberProfile(username, account)
    val avatar = remember(synced?.avatar) {
        synced?.avatar?.takeIf { it.isNotBlank() }?.let {
            runCatching { android.util.Base64.decode(it, android.util.Base64.DEFAULT) }.getOrNull()
        }
    }
    val profile = if (synced == null) local else Profile(synced.displayName, avatar, onProfile ?: local.choosePhoto)
    CompositionLocalProvider(LocalProfile provides profile) {
        ModalNavigationDrawer(
            drawerContent = { AppDrawerSheet(drawerState, selected, onSelect, destinations, onProfile) },
            modifier = modifier,
            drawerState = drawerState,
            gesturesEnabled = drawerState.isOpen,
        ) {
            Box(Modifier.fillMaxSize().openDrawerFromEdge(drawerState, edgeSwipeEnabled)) { content() }
        }
    }
}

/** The profile over Material's drawer items, outlined at rest and filled when selected. */
@Composable
private fun AppDrawerSheet(
    drawerState: DrawerState,
    selected: DrawerDestination?,
    onSelect: (DrawerDestination) -> Unit,
    destinations: List<DrawerDestination>,
    onProfile: (() -> Unit)?,
) {
    ModalDrawerSheet(drawerState = drawerState, drawerShape = DowntifyShape.Drawer) {
        androidx.compose.foundation.layout.Column(Modifier.verticalScroll(rememberScrollState())) {
            Row(
                Modifier.then(if (onProfile != null) Modifier.clickable(onClick = onProfile) else Modifier).padding(start = HEADER_INSET, end = Spacing.xl, top = Spacing.xl, bottom = Spacing.lg),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.md),
            ) {
                val profile = LocalProfile.current
                ProfileButton(profile.choosePhoto, editing = true)
                androidx.compose.foundation.layout.Column {
                    Text(
                        profile.username.ifBlank { stringResource(R.string.profile_name) },
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    )
                    if (onProfile != null) Text("View profile", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary)
                }
            }
            destinations.forEach { destination ->
                val isSelected = destination == selected
                NavigationDrawerItem(
                    label = { Text(stringResource(destination.label)) },
                    selected = isSelected,
                    onClick = { onSelect(destination) },
                    icon = {
                        Icon(
                            painterResource(if (isSelected) destination.selectedIcon else destination.icon),
                            contentDescription = null,
                        )
                    },
                    modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding),
                )
            }
        }
    }
}

// Lined up with the items' icons: their 12 dp padding plus the item's own 16 dp.
private val HEADER_INSET = 28.dp

@PhonePreviews
@Composable
private fun AppDrawerPreview() {
    DowntifyTheme {
        AppDrawer(
            drawerState = rememberDrawerState(DrawerValue.Open),
            selected = null,
            onSelect = {},
        ) {
            Surface { Box(Modifier.fillMaxSize()) }
        }
    }
}
