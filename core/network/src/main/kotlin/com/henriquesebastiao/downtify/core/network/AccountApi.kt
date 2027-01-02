package com.henriquesebastiao.downtify.core.network

import com.henriquesebastiao.downtify.core.network.session.Session
import kotlinx.serialization.Serializable
import okhttp3.RequestBody
import okhttp3.ResponseBody
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Streaming
import retrofit2.http.POST
import retrofit2.http.Tag

interface AccountApi {
    @POST("api/puffdeck/wallpaper/{owner}/{name}")
    suspend fun uploadWallpaper(
        @Tag session: Session, @Path("owner") owner: Long, @Path("name") name: String, @Body body: RequestBody,
    )

    @Streaming
    @GET("api/puffdeck/wallpaper/{owner}/{name}")
    suspend fun wallpaper(
        @Tag session: Session, @Path("owner") owner: Long, @Path("name") name: String,
    ): ResponseBody

    @POST("api/puffdeck/account")
    suspend fun exchange(@Tag session: Session, @Body request: AccountRequest): AccountPage
}

@Serializable
data class AccountRequest(
    val action: String,
    val accountId: Long,
    val after: Long = 0,
    val play: String = "",
    val track: String = "",
    val started: String = "",
    val key: String = "",
    val time: Long = 0,
    val value: String = "",
    val fields: List<String>? = null,
)

@Serializable
data class AccountPage(
    val accountId: Long,
    val total: Long = 0,
    val more: Boolean = false,
    val plays: List<AccountPlay> = emptyList(),
    val recent: List<String> = emptyList(),
    val playback: String = "",
    val playbackTime: Long = 0,
    val preferences: String = "",
    val preferencesTime: Long = 0,
)

@Serializable
data class AccountPlay(
    val id: Long,
    val play: String = "",
    val track: String = "",
    val time: Long,
    val title: String,
    val artist: String,
    val album: String,
    val seconds: Long,
)
