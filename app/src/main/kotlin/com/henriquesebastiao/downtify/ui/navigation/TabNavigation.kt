package com.henriquesebastiao.downtify.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavController
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.currentBackStackEntryAsState

private const val HOME_VISIT = "homeVisit"

// During the exit animation the old Back button can still receive taps aimed
// at the avatar underneath. Only let it dismiss its own visit, never the root.
@Composable
internal fun NavController.backFrom(entry: NavBackStackEntry): () -> Unit = remember(this, entry) {
    {
        if (currentBackStackEntry === entry && previousBackStackEntry != null) {
            popBackStack()
        }
    }
}

// Keep Home and its loaded feed as the Back destination. Each other tab starts
// with a fresh entry, never the old search, library filter or a nested page.
internal fun NavController.navigateTopLevel(tab: TopLevelDestination) {
    val home = getBackStackEntry<HomeRoute>()
    if (tab == TopLevelDestination.Home) {
        popBackStack<HomeRoute>(inclusive = false)
        return
    }
    if (currentDestination?.hasRoute(tab.route::class) == true) return
    val state = home.savedStateHandle
    state[HOME_VISIT] = (state.get<Int>(HOME_VISIT) ?: 0) + 1
    navigate(tab.route) { popUpTo<HomeRoute> { inclusive = false } }
}

internal fun NavGraphBuilder.homePage(nav: NavController, content: @Composable () -> Unit) {
    coverPage<HomeRoute> { entry ->
        // Change the key only on return. Home may still be visible during the
        // outgoing animation or a rapid switch back before it has been disposed.
        val current by nav.currentBackStackEntryAsState()
        var visit by remember(entry) { mutableIntStateOf(entry.savedStateHandle[HOME_VISIT] ?: 0) }
        if (current === entry) visit = entry.savedStateHandle[HOME_VISIT] ?: 0
        key(visit) { content() }
    }
}
