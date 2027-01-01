package com.henriquesebastiao.downtify.core.network

import com.henriquesebastiao.downtify.core.network.dto.SignInRequest
import com.henriquesebastiao.downtify.core.network.session.Session
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import retrofit2.HttpException

/** Exchanges an email and password for the device token kept by this phone. */
class SignInClient @Inject constructor(private val apis: ApiFactory) {
    sealed interface Result {
        data class SignedIn(val session: Session) : Result

        data object WrongPassword : Result

        data object PendingApproval : Result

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
            HTTP_FORBIDDEN -> {
                val detail = runCatching {
                    val body = (e as HttpException).response()?.errorBody()?.string().orEmpty()
                    Json.parseToJsonElement(body).jsonObject["detail"]?.jsonPrimitive?.content
                }.getOrNull()
                if (detail == "pending_approval") Result.PendingApproval else Result.Failed(HTTP_FORBIDDEN)
            }
            HTTP_CONFLICT -> Result.SignInOff
            HTTP_TOO_MANY -> Result.TooManyAttempts(e.retryAfterSeconds ?: DEFAULT_RETRY_AFTER)
            else -> Result.Failed(e.httpStatus ?: 0)
        }
    }

    private companion object {
        const val HTTP_UNAUTHORIZED = 401
        const val HTTP_FORBIDDEN = 403
        const val HTTP_CONFLICT = 409
        const val HTTP_TOO_MANY = 429
        const val DEFAULT_RETRY_AFTER = 60L
    }
}
