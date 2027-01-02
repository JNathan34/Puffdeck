package com.henriquesebastiao.downtify.ui.navigation

import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import com.henriquesebastiao.downtify.core.designsystem.component.DowntifyIcons
import com.henriquesebastiao.downtify.feature.social.Avatar
import com.henriquesebastiao.downtify.feature.social.ProfileBanner
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDrawerState
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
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
import com.henriquesebastiao.downtify.ui.common.asHandle
import kotlin.math.abs
import kotlinx.coroutines.launch

// Both avatar taps and edge gestures land here. Avoid restarting an opening drawer or
// bouncing past its anchor (which also makes Material rescale the sheet and its contents).
@Suppress("DEPRECATION") // DrawerState.open() cannot take a non-overshooting motion spec.
internal suspend fun DrawerState.openMenu() {
    if (!isClosed || isAnimationRunning) return
    animateTo(DrawerValue.Open, tween(durationMillis = 245, easing = LinearOutSlowInEasing))
}

private class DrawerInput(val state: DrawerState, val enabled: State<Boolean>)
private val LocalDrawerInput = compositionLocalOf<DrawerInput?> { null }

// Main screens listen after child controls. A horizontal list at its starting
// boundary must instead intercept before overscroll consumes the right swipe.
@Composable
internal fun Modifier.drawerSwipe(edgeOnly: Boolean = false, row: ScrollableState? = null): Modifier {
    val input = LocalDrawerInput.current ?: return this
    val state = input.state
    val scope = rememberCoroutineScope()
    val restrictToEdge = rememberUpdatedState(edgeOnly)
    val gestures = WindowInsets.systemGestures
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    val rtl = direction == LayoutDirection.Rtl
    return pointerInput(input, gestures, rtl, density, row) {
        val pass = if (row == null) PointerEventPass.Main else PointerEventPass.Initial
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = pass)
            if (!input.enabled.value || !state.isClosed || state.isAnimationRunning) return@awaitEachGesture
            // Decide once on touch-down. Returning a row to the start must not also open the menu.
            if (row != null && (row.canScrollBackward || row.isScrollInProgress)) return@awaitEachGesture
            val start = if (rtl) size.width - down.position.x else down.position.x
            val inset = if (rtl) gestures.getRight(density, direction) else gestures.getLeft(density, direction)
            // Keep a thumb-width band beyond Android Back, including at smaller app scales.
            val edge = minOf(size.width * .25f, inset + 56.dp.toPx())
            val nearEdge = start in 0f..edge
            if (!nearEdge && restrictToEdge.value) return@awaitEachGesture
            val distance = if (nearEdge) 28.dp.toPx() else 44.dp.toPx()
            val flickDistance = if (nearEdge) 18.dp.toPx() else 30.dp.toPx()
            val slop = viewConfiguration.touchSlop
            var claimed = false
            var opened = false
            while (true) {
                val change = awaitPointerEvent(pass).changes.singleOrNull() ?: break
                if (!input.enabled.value || change.id != down.id || change.isConsumed) break
                val delta = change.position - down.position
                val travel = if (rtl) -delta.x else delta.x
                if (!claimed) {
                    if (!change.pressed) break
                    if (delta.getDistance() < slop) continue
                    if (travel <= abs(delta.y) * 1.15f) break
                    claimed = true
                }
                change.consume()
                val elapsed = change.uptimeMillis - down.uptimeMillis
                val flick = elapsed in 1..120 && travel >= flickDistance && travel >= elapsed * .35.dp.toPx()
                if (!opened && (travel >= distance || flick)) {
                    opened = true
                    scope.launch { state.openMenu() }
                }
                if (!change.pressed) break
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
    destinations: List<DrawerDestination> = DrawerDestination.forBar(TopLevelDestination.defaults, trashOn = true),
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
            drawerContent = { AppDrawerSheet(drawerState, selected, onSelect, destinations, onProfile, synced) },
            modifier = modifier,
            drawerState = drawerState,
            gesturesEnabled = drawerState.isOpen,
        ) {
            // Keep handlers attached when Now Playing expands so its in-flight drag survives.
            val enabled = rememberUpdatedState(edgeSwipeEnabled)
            val input = remember(drawerState) { DrawerInput(drawerState, enabled) }
            CompositionLocalProvider(LocalDrawerInput provides input) {
                Box(Modifier.fillMaxSize().drawerSwipe(edgeOnly = true)) { content() }
            }
        }
    }
}

@Composable
private fun AppDrawerSheet(
    drawerState: DrawerState,
    selected: DrawerDestination?,
    onSelect: (DrawerDestination) -> Unit,
    destinations: List<DrawerDestination>,
    onProfile: (() -> Unit)?,
    synced: SocialProfile?,
) {
    val colors = MaterialTheme.colorScheme
    val compact = LocalConfiguration.current.screenHeightDp < 680
    val settings = DrawerDestination.Settings
    val (social, music) = destinations.filterNot { it == settings }.partition {
        it == DrawerDestination.Friends || it == DrawerDestination.Rooms
    }
    ModalDrawerSheet(
        drawerState = drawerState,
        drawerShape = DowntifyShape.Drawer,
        drawerContainerColor = colors.surface,
        modifier = Modifier.widthIn(max = 416.dp).fillMaxWidth(.86f),
    ) {
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState())
                .padding(horizontal = Spacing.screen, vertical = if (compact) Spacing.md else Spacing.lg),
            verticalArrangement = Arrangement.spacedBy(if (compact) Spacing.md else Spacing.xl),
        ) {
            DrawerProfile(synced, onProfile, compact, !drawerState.isClosed || drawerState.isAnimationRunning)
            DrawerSection(stringResource(R.string.drawer_social), social, selected, onSelect)
            DrawerSection(stringResource(R.string.drawer_music), music, selected, onSelect)
        }
        if (settings in destinations) {
            Column(Modifier.padding(horizontal = Spacing.screen).padding(top = Spacing.sm, bottom = Spacing.lg)) {
                Surface(shape = CircleShape, color = colors.surfaceContainerHigh) {
                    DrawerRow(settings, selected == settings) { onSelect(settings) }
                }
            }
        }
    }
}

@Composable
private fun DrawerProfile(synced: SocialProfile?, onProfile: (() -> Unit)?, compact: Boolean, visible: Boolean) {
    val local = LocalProfile.current
    val name = local.username.ifBlank { stringResource(R.string.profile_name) }
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = onProfile ?: local.choosePhoto,
        shape = RoundedCornerShape(24.dp),
        color = colors.surfaceContainer,
    ) {
        Column {
            // A closed ModalDrawerSheet stays composed. Detach its GIF so it stops drawing frames.
            val banner = Modifier.fillMaxWidth().height(if (compact) 56.dp else 92.dp).clipToBounds()
            if (visible) ProfileBanner(synced, banner) else Spacer(banner)
            Row(
                Modifier.fillMaxWidth().padding(horizontal = Spacing.lg, vertical = if (compact) Spacing.sm else Spacing.md),
                horizontalArrangement = Arrangement.spacedBy(Spacing.md),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (synced != null) {
                    Avatar(name, synced.avatar, 48.dp)
                } else {
                    Box(Modifier.size(48.dp).background(colors.secondaryContainer, CircleShape),
                        contentAlignment = Alignment.Center) {
                        ProfileImage()
                    }
                }
                Column(Modifier.weight(1f)) {
                    Text(if (synced?.name.isNullOrBlank() && local.username.isNotBlank()) name.asHandle() else name,
                        style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (onProfile != null) {
                        Text(stringResource(R.string.drawer_profile), style = MaterialTheme.typography.bodySmall,
                            color = colors.primary)
                    }
                }
                Icon(painterResource(DowntifyIcons.ChevronRight), null, tint = colors.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun DrawerSection(
    title: String,
    items: List<DrawerDestination>,
    selected: DrawerDestination?,
    onSelect: (DrawerDestination) -> Unit,
) {
    if (items.isEmpty()) return
    val colors = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        Text(title, Modifier.padding(start = Spacing.md).semantics { heading() },
            style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant)
        Surface(shape = RoundedCornerShape(24.dp), color = colors.surfaceContainer) {
            Column {
                items.forEachIndexed { index, item ->
                    if (index > 0) {
                        HorizontalDivider(Modifier.padding(start = 64.dp, end = Spacing.lg),
                            color = colors.outlineVariant.copy(alpha = .45f))
                    }
                    DrawerRow(item, item == selected) { onSelect(item) }
                }
            }
        }
    }
}

@Composable
private fun DrawerRow(item: DrawerDestination, active: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val settings = item == DrawerDestination.Settings
    val compact = !settings && LocalConfiguration.current.screenHeightDp < 680
    Row(
        Modifier.fillMaxWidth().heightIn(min = if (compact) 48.dp else 56.dp)
            // The route changes before the drawer finishes closing. Keep both states neutral.
            .background(if (active) colors.onSurface.copy(alpha = .06f) else Color.Transparent)
            .selectable(
                selected = active,
                interactionSource = null,
                indication = ripple(color = colors.onSurfaceVariant),
                onClick = onClick,
            )
            .padding(horizontal = Spacing.lg, vertical = if (compact) 6.dp else Spacing.sm),
        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(36.dp).background(colors.surfaceContainerHigh, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painterResource(if (active) item.selectedIcon else item.icon), null,
                modifier = Modifier.size(if (settings) 24.dp else 20.dp),
                tint = colors.onSurfaceVariant,
            )
        }
        Text(stringResource(item.label), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium,
            color = colors.onSurface)
        if (settings) Icon(painterResource(DowntifyIcons.ChevronRight), null, tint = colors.onSurfaceVariant)
    }
}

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
