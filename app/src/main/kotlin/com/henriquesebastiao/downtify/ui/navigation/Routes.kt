package com.henriquesebastiao.downtify.ui.navigation

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import com.henriquesebastiao.downtify.R
import com.henriquesebastiao.downtify.core.designsystem.component.DowntifyIcons
import kotlinx.serialization.Serializable

@Serializable data object HomeRoute

@Serializable data object SearchRoute

@Serializable data object LibraryRoute

@Serializable data object FriendsRoute

@Serializable data class ProfileRoute(val peer: Int = 0)

@Serializable data object RoomsRoute

@Serializable data object DjRoute
@Serializable data object StatsRoute

@Serializable data object RecentsRoute

@Serializable data object DownloadsRoute

/** The server's music trash (an admin's pairing, while the server has it on). */
@Serializable data object TrashRoute

@Serializable data object SettingsRoute

@Serializable data object AboutRoute

@Serializable data object LicenseRoute

@Serializable data class AlbumRoute(val albumId: String)

@Serializable data class ArtistRoute(val artistId: String, val savedOnly: Boolean = false)

@Serializable data class PlaylistRoute(val name: String)

@Serializable data object LikedRoute

@Serializable data object DiscoverRoute

@Serializable data object PodcastsRoute

@Serializable data class ShowRoute(val showId: Long)

/** Search with something typed in: a suggestion from Discover, or a link to open. */
@Serializable data class SearchQueryRoute(val query: String)

@Serializable data class CatalogArtistRoute(
    val id: String = "",
    val name: String,
    val coverUrl: String = "",
    val libraryId: String = "",
    val songTitle: String = "",
)

/** Tracks like one track, from YouTube Music's radio mix; blank until something is named. */
@Serializable data class SimilarRoute(val artist: String = "", val track: String = "")

/** Stable names, never positions or translated labels, are stored with the account. */
enum class TopLevelDestination(
    val route: Any,
    @StringRes val label: Int,
    @DrawableRes val icon: Int,
    @DrawableRes val selectedIcon: Int,
) {
    Home(DrawerDestination.Home),
    Search(DrawerDestination.Search),
    Library(DrawerDestination.Library),
    DJ(DrawerDestination.DJ),
    Downloads(DrawerDestination.Downloads),
    Friends(DrawerDestination.Friends),
    Rooms(DrawerDestination.Rooms),
    Liked(LikedRoute, R.string.nav_liked, DowntifyIcons.Favorite, DowntifyIcons.FavoriteFilled),
    Recents(DrawerDestination.Recents),
    Stats(StatsRoute, R.string.nav_stats, R.drawable.ic_listening_stats, R.drawable.ic_listening_stats),
    Discover(DiscoverRoute, R.string.discover_title, DowntifyIcons.Explore, DowntifyIcons.Explore),
    Podcasts(PodcastsRoute, R.string.podcasts_title, DowntifyIcons.Podcasts, DowntifyIcons.Podcasts),
    Settings(DrawerDestination.Settings);

    constructor(item: DrawerDestination) : this(item.route, item.label, item.icon, item.selectedIcon)

    companion object {
        val defaults = listOf(Home, Search, Library)
        const val MIN = 1
        const val MAX = 5

        fun buttons(preference: String): List<TopLevelDestination> {
            if (preference.isBlank() || preference.length > 128) return defaults
            val buttons = preference.split(',').mapNotNull { name -> entries.find { it.name == name } }.distinct()
            if (buttons.size == 1 && preference != buttons.first().name) return defaults
            return buttons.takeIf { it.size in MIN..MAX } ?: defaults
        }
    }
}

internal fun List<TopLevelDestination>.barPreference() = joinToString(",") { it.name }

/** Side menu destinations, including fallback links for removed main tabs. */
enum class DrawerDestination(
    val route: Any,
    @StringRes val label: Int,
    @DrawableRes val icon: Int,
    @DrawableRes val selectedIcon: Int,
    /** Shown only to an admin's pairing on a server that has the music trash on. */
    val trashOnly: Boolean = false,
) {
    Friends(FriendsRoute, R.string.friends, R.drawable.ic_friends, R.drawable.ic_friends),
    Rooms(RoomsRoute, R.string.rooms, DowntifyIcons.Graphic, DowntifyIcons.Graphic),
    DJ(DjRoute, R.string.personal_dj, R.drawable.ic_dj, R.drawable.ic_dj),
    Stats(StatsRoute, R.string.listening_stats, R.drawable.ic_listening_stats, R.drawable.ic_listening_stats),
    Recents(RecentsRoute, R.string.recents, DowntifyIcons.History, DowntifyIcons.History),
    Downloads(DownloadsRoute, R.string.nav_downloads, DowntifyIcons.Downloads, DowntifyIcons.DownloadsFilled),
    Settings(SettingsRoute, R.string.action_settings, DowntifyIcons.Settings, DowntifyIcons.Settings),
    Trash(TrashRoute, R.string.nav_trash, DowntifyIcons.Delete, DowntifyIcons.Delete, trashOnly = true),
    Home(HomeRoute, R.string.nav_home, DowntifyIcons.Home, DowntifyIcons.HomeFilled),
    Search(SearchRoute, R.string.nav_search, DowntifyIcons.Search, DowntifyIcons.Search),
    Library(LibraryRoute, R.string.nav_library, DowntifyIcons.Library, DowntifyIcons.LibraryFilled);

    companion object {
        // Keep the original three screens reachable even when replaced on the bar.
        fun forBar(buttons: List<TopLevelDestination>, trashOn: Boolean): List<DrawerDestination> {
            val pinned = buttons.map { it.route }
            return entries.filter { item ->
                when (item) {
                    Home, Search, Library -> item.route !in pinned
                    else -> !item.trashOnly || trashOn
                }
            }
        }
    }
}
