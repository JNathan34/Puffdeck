package com.henriquesebastiao.downtify.ui.navigation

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
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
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

// A horizontal pager installs this same gesture inside its pages, ahead of its own drag handler.
internal val LocalDrawerEdge = compositionLocalOf<Modifier> { Modifier }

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
                // Claim the edge once the direction is clear, before a pager can take the drag.
                change.consume()
                if (travel >= 40.dp.toPx()) {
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
            drawerContent = { AppDrawerSheet(drawerState, selected, onSelect, destinations, onProfile, synced) },
            modifier = modifier,
            drawerState = drawerState,
            gesturesEnabled = drawerState.isOpen,
        ) {
            val edge = Modifier.openDrawerFromEdge(drawerState, edgeSwipeEnabled)
            CompositionLocalProvider(LocalDrawerEdge provides edge) {
                Box(Modifier.fillMaxSize().then(edge)) { content() }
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
