package com.henriquesebastiao.downtify.core.network

import kotlinx.serialization.Serializable
import retrofit2.http.Body
import retrofit2.http.POST

interface PuffdeckApi {
    @POST("api/puffdeck")
    suspend fun command(@Body request: SocialCommand): SocialState
}

@Serializable
data class SocialCommand(
    val action: String,
    val code: String = "",
    val peer: Int = 0,
    val track: String = "",
    val position: Long = 0,
    val playing: Boolean = false,
    val queue: List<String> = emptyList(),
    val ack: Int = 0,
    val profile: SocialProfile? = null,
)

@Serializable
data class SocialProfile(
    val name: String = "",
    val handle: String = "",
    val bio: String = "",
    val avatar: String = "",
    val banner: String = "",
    val anthem: String = "",
    val friends: Int = 0,
    val pins: List<String>? = null,
    val shareStats: Boolean = false,
    val totals: ProfileTotals? = null,
) {
    val pinnedSongs get() = pins ?: listOfNotNull(anthem.takeIf { it.isNotBlank() })

    fun withSongs(songs: List<String>): SocialProfile {
        val ordered = songs.distinct().take(if (pins == null) 1 else 3)
        return copy(anthem = ordered.firstOrNull().orEmpty(), pins = pins?.let { ordered })
    }

    val displayName get() = name.ifBlank { handle }
}

@Serializable
data class ProfileTotals(
    val tracks: Long = 0,
    val plays: Long = 0,
    val seconds: Long = 0,
    val artists: Long = 0,
)

@Serializable
data class Person(
    val id: Int,
    val name: String,
    val state: String,
    val handle: String = "",
    val avatar: String = "",
)

@Serializable
data class SharedSong(val track: String, val name: String = "", val id: Int = 0)

@Serializable
data class SocialState(
    val code: String = "",
    val profile: SocialProfile? = null,
    val people: List<Person> = emptyList(),
    val inbox: List<SharedSong> = emptyList(),
    val host: Boolean = false,
    val members: List<String> = emptyList(),
    val track: String = "",
    val position: Long = 0,
    val playing: Boolean = false,
    val queue: List<String> = emptyList(),
    val pending: List<SharedSong> = emptyList(),
)
