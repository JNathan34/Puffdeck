package com.henriquesebastiao.downtify.core.network

import kotlinx.serialization.Serializable
import retrofit2.http.Body
import okhttp3.RequestBody
import okhttp3.ResponseBody
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Streaming

@Serializable
data class AccountDetails(
    val username: String,
    val name: String,
    val email: String,
    val birthday: String,
)

interface PuffdeckApi {
    @GET("api/me/details")
    suspend fun account(): AccountDetails

    @POST("api/me/details")
    suspend fun saveAccount(@Body fields: Map<String, String>): AccountDetails

    @POST("api/puffdeck")
    suspend fun command(@Body request: SocialCommand): SocialState

    @POST("api/puffdeck/upload/{peer}")
    suspend fun upload(@Path("peer") peer: Int, @Body data: RequestBody): SocialState

    @GET("api/puffdeck/media/{id}")
    @Streaming
    suspend fun media(@Path("id") id: Long): ResponseBody
}

@Serializable
data class SocialCommand(
    val action: String,
    val roomId: String = "",
    val peer: Int = 0,
    val track: String = "",
    val position: Long = 0,
    val playing: Boolean = false,
    val queue: List<String> = emptyList(),
    val ack: Int = 0,
    val profile: SocialProfile? = null,
    val query: String = "",
    val text: String = "",
    val before: Long = 0,
    val roster: Int = 0,
    val foreground: Boolean = false,
    val manualRead: Boolean = false,
    val receipts: List<Long> = emptyList(),
    val supportsPlayNow: Boolean = false,
    val days: Int = 30,
    val offsetMinutes: Int = 0,
)

/** Source pixel coordinates, only present while submitting a newly cropped GIF. */
@Serializable
data class BannerCrop(
    val left: Int, val top: Int, val width: Int, val height: Int,
    val fullWidth: Int, val fullHeight: Int,
)

@Serializable
data class SocialProfile(
    val name: String = "",
    val handle: String = "",
    val bio: String = "",
    val avatar: String = "",
    val banner: String = "",
    val bannerCrop: BannerCrop? = null,
    val anthem: String = "",
    val friends: Int = 0,
    val pins: List<String>? = null,
    val shareStats: Boolean = false,
    val totals: ProfileTotals? = null,
    val shareActivity: Boolean? = null,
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
    val preview: String = "",
    val unread: Int = 0,
    val latest: Long = 0,
    val delivery: Long = 0,
)

@Serializable
data class ChatMessage(
    val id: Long,
    val mine: Boolean,
    val kind: String,
    val body: String = "",
    val time: Long,
    val status: String = "sent",
)

@Serializable
data class SharedSong(val track: String, val name: String = "", val id: Int = 0, val playNow: Boolean = false)

@Serializable
data class RoomInvitation(val roomId: String, val sender: Person, val eventId: String = "")

@Serializable
data class FriendPresence(val id: Int, val title: String = "", val artist: String = "")

@Serializable
data class ProfileActivity(
    val id: Int,
    val online: Boolean = false,
    val playing: Boolean = false,
    val title: String = "",
    val artist: String = "",
)

@Serializable
data class Leader(
    val id: Int, val name: String, val avatar: String = "", val mine: Boolean,
    val plays: Long, val seconds: Long, val rank: Int,
)

@Serializable
data class SocialState(
    val presence: List<FriendPresence> = emptyList(),
    val profileActivity: ProfileActivity? = null,
    val roomId: String = "",
    val profile: SocialProfile? = null,
    val people: List<Person> = emptyList(),
    val messages: List<ChatMessage> = emptyList(),
    val more: Boolean = false,
    val inbox: List<SharedSong> = emptyList(),
    val host: Boolean = false,
    val members: List<Person> = emptyList(),
    val invitations: List<RoomInvitation> = emptyList(),
    val invited: List<Int> = emptyList(),
    val roster: Int = 0,
    val track: String = "",
    val position: Long = 0,
    val playing: Boolean = false,
    val queue: List<String> = emptyList(),
    val pending: List<SharedSong> = emptyList(),
    val chatStyle: String? = null,
    val leaderboard: List<Leader>? = null,
)
