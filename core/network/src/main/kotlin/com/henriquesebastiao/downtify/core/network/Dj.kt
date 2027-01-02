package com.henriquesebastiao.downtify.core.network

import com.henriquesebastiao.downtify.core.network.session.Session
import kotlinx.serialization.Serializable
import retrofit2.http.Tag
import retrofit2.http.Body
import retrofit2.http.POST

interface DjApi {
    @POST("api/puffdeck/dj")
    suspend fun dj(@Tag session: Session, @Body request: DjRequest): DjReply

    @POST("api/puffdeck/dj/chats")
    suspend fun archive(@Tag session: Session, @Body request: DjArchiveRequest): DjArchiveReply
}

@Serializable
data class DjTurn(val role: String, val text: String, val songs: List<String> = emptyList())

@Serializable
data class DjRequest(
    val action: String,
    val source: String = "library",
    val messages: List<String> = emptyList(),
    val tracks: List<String> = emptyList(),
    val taste: List<String> = emptyList(),
    val personal: Boolean = true,
    val turns: List<DjTurn> = emptyList(),
    val draft: List<String> = emptyList(),
    val title: String = "",
    val sourceChosen: Boolean = false,
)

@Serializable
data class DjReply(
    val kind: String = "",
    val message: String = "",
    val connected: Boolean = false,
    val busy: Boolean = false,
    val code: String = "",
    val email: String = "",
    val question: String = "",
    val options: List<String> = emptyList(),
    val title: String = "",
    val note: String = "",
    val songs: List<DjSong> = emptyList(),
    val target: Int = 0,
    val error: String = "",
)

@Serializable
data class DjSong(val index: Int, val title: String = "", val artist: String = "")

@Serializable
data class DjOptions(
    val personal: Boolean = true,
    val likes: Boolean = true,
    val suggestions: Boolean = true,
    val name: String? = null,
)

@Serializable
data class DjPick(val title: String, val artist: String, val id: String? = null)

@Serializable
data class DjLine(
    val text: String,
    val mine: Boolean = false,
    val cards: List<DjPick> = emptyList(),
    val mix: String = "",
    val playlist: String = "",
)

// Only persist the conversation. Device login and transient UI state never belong here.
@Serializable
data class DjConversation(
    val lines: List<DjLine>,
    val choices: List<String> = emptyList(),
    val source: String = "",
    val draftIndex: Int = -1,
    val draftSource: String = "",
    val title: String = "",
    val target: Int = 0,
)

@Serializable
data class DjEntry(val id: String, val title: String, val revision: Long, val changed: Long)

@Serializable
data class DjArchiveRequest(
    val action: String,
    val accountId: Long,
    val options: DjOptions? = null,
    val id: String = "",
    val revision: Long = 0,
    val offset: Int = 0,
    val chat: DjConversation? = null,
)

@Serializable
data class DjArchiveReply(
    val connected: Boolean = false,
    val email: String = "",
    val options: DjOptions? = null,
    val chats: List<DjEntry> = emptyList(),
    val more: Boolean = false,
    val entry: DjEntry? = null,
    val chat: DjConversation? = null,
)
