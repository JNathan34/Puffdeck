package com.henriquesebastiao.downtify.core.network

import com.henriquesebastiao.downtify.core.network.session.Session
import kotlinx.serialization.Serializable
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Tag

interface AccountApi {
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
