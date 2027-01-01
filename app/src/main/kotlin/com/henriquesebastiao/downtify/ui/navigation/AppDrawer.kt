package com.henriquesebastiao.downtify.ui.navigation

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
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
import androidx.compose.runtime.remember
import androidx.compose.foundation.clickable
import com.henriquesebastiao.downtify.core.network.SocialProfile
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.henriquesebastiao.downtify.R
import com.henriquesebastiao.downtify.core.designsystem.component.PhonePreviews
import com.henriquesebastiao.downtify.core.designsystem.theme.DowntifyShape
import com.henriquesebastiao.downtify.core.designsystem.theme.DowntifyTheme
import com.henriquesebastiao.downtify.core.designsystem.theme.Spacing

/**
 * The side menu, after PixelPlayer's: a modal drawer over the whole shell (the bar and the mini
 * player too) with the destinations that don't need a tab ([DrawerDestination]). It opens only
 * from Home's menu button, since a swipe from the edge would fight the system's back gesture;
 * once open, a swipe, the scrim or (predictive) back closes it.
 */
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
            content = content,
        )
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
