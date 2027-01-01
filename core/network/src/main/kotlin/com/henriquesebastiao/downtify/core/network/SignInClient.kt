package com.henriquesebastiao.downtify.core.network

import com.henriquesebastiao.downtify.core.network.dto.SignInRequest
import com.henriquesebastiao.downtify.core.network.session.Session
import javax.inject.Inject
import kotlinx.coroutines.CancellationException

/** Exchanges an email and password for the device token kept by this phone. */
class SignInClient @Inject constructor(private val apis: ApiFactory) {
    sealed interface Result {
        data class SignedIn(val session: Session) : Result

        data object WrongPassword : Result

        data object SignInOff : Result

        /** 429: too many wrong passwords from this address. */
        data class TooManyAttempts(val retryAfterSeconds: Long) : Result
        data object Unreachable : Result
        data class Failed(val status: Int) : Result
    }

    @Suppress("TooGenericExceptionCaught") // Map network failures to a sign-in result.
    suspend fun signIn(baseUrl: String, email: String, password: String, deviceName: String): Result = try {
        // The server accepts email in the existing "username" field.
        val response = apis.create(baseUrl).signIn(
            SignInRequest(username = email.trim(), password = password, deviceName = deviceName),
        )
        Result.SignedIn(
            Session(
                baseUrl = baseUrl,
                serverId = response.server.serverId,
                serverName = response.server.name,
                deviceId = response.device.id,
                token = response.token,
                username = response.user?.username.orEmpty(),
                accountId = response.accountId,
            ),
        )
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        when (e.httpStatus) {
            null -> Result.Unreachable
            HTTP_UNAUTHORIZED -> Result.WrongPassword
            HTTP_CONFLICT -> Result.SignInOff
            HTTP_TOO_MANY -> Result.TooManyAttempts(e.retryAfterSeconds ?: DEFAULT_RETRY_AFTER)
            else -> Result.Failed(e.httpStatus ?: 0)
        }
    }

    private companion object {
        const val HTTP_UNAUTHORIZED = 401
        const val HTTP_CONFLICT = 409
        const val HTTP_TOO_MANY = 429
        const val DEFAULT_RETRY_AFTER = 60L
    }
}
