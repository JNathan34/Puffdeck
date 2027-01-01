package com.henriquesebastiao.downtify.core.network

import kotlinx.serialization.Serializable
import retrofit2.http.Body
import retrofit2.http.POST

interface DjApi {
    @POST("api/puffdeck/dj")
    suspend fun dj(@Body request: DjRequest): DjReply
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
