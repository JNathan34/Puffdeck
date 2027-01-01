package com.henriquesebastiao.downtify.feature.connect

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.henriquesebastiao.downtify.core.network.httpStatus
import kotlinx.coroutines.CancellationException
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.henriquesebastiao.downtify.core.data.session.ServerRepository
import com.henriquesebastiao.downtify.core.model.ServerAddress
import com.henriquesebastiao.downtify.core.model.ServerInfo
import com.henriquesebastiao.downtify.core.network.SignInClient
import com.henriquesebastiao.downtify.core.network.ServerProbe
import com.henriquesebastiao.downtify.core.network.discovery.DiscoveredServer
import com.henriquesebastiao.downtify.core.network.discovery.ServerDiscovery
import com.henriquesebastiao.downtify.core.network.session.SignOutReason
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface ConnectStep {
    data object Address : ConnectStep
    data class SignIn(val baseUrl: String, val info: ServerInfo) : ConnectStep
}

sealed interface ConnectError {
    data object InvalidAddress : ConnectError
    data object Unreachable : ConnectError
    data object NotDowntify : ConnectError
    data class TooNew(val version: String) : ConnectError
    data object WrongPassword : ConnectError
    data object SignInOff : ConnectError
    data class SignInFailed(val status: Int) : ConnectError
    data class TooManyAttempts(val secondsLeft: Int) : ConnectError
}

enum class AccountPage { Login, Signup, VerifySignup, Pending, Forgot, Verify, Changed }

data class ConnectUiState(
    val page: AccountPage = AccountPage.Login,
    val legacyLogin: Boolean = false,
    val resetCode: String = "",
    val confirmPassword: String = "",
    val resendSeconds: Int = 0,
    val email: String = "",
    val message: String? = null,
    val step: ConnectStep = ConnectStep.Address,
    val address: String = "",
    val username: String = "",
    val password: String = "",
    val discovered: List<DiscoveredServer> = emptyList(),
    val searching: Boolean = true,
    val busy: Boolean = false,
    val error: ConnectError? = null,
    /** Plain http to an address beyond the home network: the token would travel unencrypted. */
    val cleartextWarning: Boolean = false,
    val revoked: Boolean = false,
    /** KeyChain alias of the client certificate for mutual TLS (mTLS), when selected. */
    val clientCertificate: String? = null,
) {
    val canReset: Boolean get() = !busy && validEmail && !cleartextWarning &&
        resetCode.matches(Regex("[0-9]{6}")) && password.length in 8..256 && password == confirmPassword
    val canConnect: Boolean get() = address.isNotBlank() && !busy
    val validEmail: Boolean get() = android.util.Patterns.EMAIL_ADDRESS.matcher(email.trim()).matches()
    val canSignIn: Boolean get() = (if (legacyLogin && page == AccountPage.Login)
        email.trim().matches(Regex("[A-Za-z0-9._-]{3,32}")) else validEmail) && password.isNotEmpty() && !busy &&
        error !is ConnectError.TooManyAttempts
    val canRequest: Boolean get() = validEmail && canSignIn && !cleartextWarning &&
        username.matches(Regex("[A-Za-z0-9._-]{3,32}")) && password.length in 8..256
    val canVerifySignup: Boolean get() = page == AccountPage.VerifySignup && canRequest &&
        resetCode.matches(Regex("[0-9]{6}"))
}

@HiltViewModel
class ConnectViewModel @Inject constructor(private val server: ServerRepository, discovery: ServerDiscovery) :
    ViewModel() {

    private val form = MutableStateFlow(ConnectUiState())

    // Discovery waits for the local-network prompt (Android 17+), so the system's
    // service picker doesn't open on top of it.
    private val discoveryAllowed = MutableStateFlow(false)

    // The typed text lives in snapshot state, not in [uiState]: a TextField whose value
    // comes back through an asynchronous flow drops keystrokes when typing fast.
    var address by mutableStateOf("")
        private set
    var email by mutableStateOf("")
        private set
    var username by mutableStateOf("")
        private set

    // Only in memory, and only until it's sent: the token is what the phone keeps.
    var password by mutableStateOf("")
        private set
    var resetCode by mutableStateOf("")
        private set
    var confirmPassword by mutableStateOf("")
        private set
    private var resendTimer: Job? = null
    private var countdown: Job? = null

    val uiState: StateFlow<ConnectUiState> = combine(
        form,
        discoveryAllowed.flatMapLatest { allowed ->
            if (allowed) discovery.servers().onStart { emit(emptyList()) } else flowOf(emptyList())
        },
        server.signOutReason,
        server.clientCertificate,
    ) { state, found, reason, cert ->
        state.copy(
            discovered = found.filter { it.apiVersion <= ServerInfo.SUPPORTED_API_VERSION },
            searching = found.isEmpty(),
            revoked = reason == SignOutReason.Revoked,
            clientCertificate = cert,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), ConnectUiState())

    init {
        // Drop the account details on sign-out, keeping the server address.
        viewModelScope.launch {
            server.signOutReason.filterNotNull().collect {
                username = ""
                password = ""
                email = ""
                clearReset()
                form.value = ConnectUiState()
            }
        }
    }

    fun startDiscovery() {
        discoveryAllowed.value = true
    }

    fun onAddressChange(value: String) = form.update {
        address = value
        val normalized = ServerAddress.normalize(value)
        it.copy(
            error = null,
            cleartextWarning = normalized != null && ServerAddress.isCleartextBeyondLan(normalized),
        )
    }

    fun onPickDiscovered(server: DiscoveredServer) = onAddressChange(server.baseUrl)

    fun onClientCertificateChange(alias: String?) {
        form.update { it.copy(error = null) }
        viewModelScope.launch { server.setClientCertificate(alias) }
    }

    fun connect() {
        if (form.value.busy) return
        val input = address
        form.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            val error = when (val result = server.probe(input)) {
                is ServerProbe.Result.Found -> {
                    password = ""
                    if (!result.info.capabilities.passwordSignIn) {
                        ConnectError.SignInOff
                    } else {
                        val next = ConnectStep.SignIn(result.baseUrl, result.info)
                        form.update { it.copy(busy = false, step = next) }
                        return@launch
                    }
                }

                ServerProbe.Result.InvalidAddress -> ConnectError.InvalidAddress

                ServerProbe.Result.Unreachable -> ConnectError.Unreachable

                ServerProbe.Result.NotDowntify -> ConnectError.NotDowntify

                is ServerProbe.Result.TooNew -> ConnectError.TooNew(result.info.version)
            }
            form.update { it.copy(busy = false, error = error) }
        }
    }

    fun onUsernameChange(value: String) {
        username = value
        form.update { it.copy(error = null) }
    }

    fun onPasswordChange(value: String) {
        password = value
        clearCredentialError()
    }

    fun toggleLegacyLogin() {
        if (form.value.busy || form.value.page != AccountPage.Login) return
        email = ""
        password = ""
        form.update { it.copy(legacyLogin = !it.legacyLogin, error = null) }
    }

    fun changePage(page: AccountPage) {
        if (form.value.busy) return
        if (form.value.page == AccountPage.VerifySignup && page == AccountPage.Signup) {
            clearReset()
            form.update { it.copy(page = page, message = null, error = null, resendSeconds = 0) }
            return
        }
        if (form.value.legacyLogin || page == AccountPage.Signup || form.value.page == AccountPage.Signup) email = ""
        password = ""
        username = ""
        clearReset()
        form.update { it.copy(page = page, legacyLogin = false, error = null, message = null, resendSeconds = 0) }
    }

    private fun clearReset() {
        resetCode = ""
        confirmPassword = ""
        resendTimer?.cancel()
    }

    fun onResetCode(value: String) {
        resetCode = value.filter { it in '0'..'9' }.take(6)
        clearCredentialError()
    }

    fun onConfirmPassword(value: String) {
        confirmPassword = value
        clearCredentialError()
    }

    private fun codeSent(page: AccountPage) {
        resetCode = ""
        form.update { it.copy(page = page, resendSeconds = 60) }
        resendTimer?.cancel()
        resendTimer = viewModelScope.launch {
            for (seconds in 59 downTo 0) {
                delay(1000)
                form.update { it.copy(resendSeconds = seconds) }
            }
        }
    }

    fun resetPassword(resend: Boolean) {
        val fields = form.value.copy(email = email, password = password, resetCode = resetCode, confirmPassword = confirmPassword)
        val step = fields.step as? ConnectStep.SignIn ?: return
        if (!step.info.capabilities.passwordReset || fields.cleartextWarning || fields.busy || !fields.validEmail) return
        val sending = fields.page == AccountPage.Forgot || resend
        if (fields.page != AccountPage.Forgot && fields.page != AccountPage.Verify) return
        if (sending && fields.resendSeconds > 0 || !sending && !fields.canReset) return
        form.update { it.copy(busy = true, error = null, message = null) }
        viewModelScope.launch {
            try {
                if (sending) {
                    check(server.requestReset(step.baseUrl, fields.email))
                    codeSent(AccountPage.Verify)
                } else {
                    check(server.confirmReset(step.baseUrl, fields.email, fields.resetCode, fields.password))
                    password = ""
                    clearReset()
                    form.update { it.copy(page = AccountPage.Changed, resendSeconds = 0) }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val hint = when (e.httpStatus) {
                    400 -> "Invalid or expired code. Check your email or request a new one."
                    422 -> "Check your details and try again."
                    429 -> "Too many attempts. Try again in 15 minutes."
                    403, 404, 503 -> "Email recovery is unavailable. Contact the server owner."
                    else -> "Couldn’t reach the server. Check your connection and try again."
                }
                form.update { it.copy(message = hint) }
            } finally {
                form.update { it.copy(busy = false) }
            }
        }
    }

    fun onEmailChange(value: String) {
        email = value
        clearCredentialError()
    }

    private fun clearCredentialError() = form.update {
        if (it.error is ConnectError.TooManyAttempts) it else it.copy(error = null, message = null)
    }

    fun request(resend: Boolean = false) {
        val step = form.value.step as? ConnectStep.SignIn ?: return
        val fields = form.value.copy(email = email, username = username, password = password, resetCode = resetCode)
        if (!step.info.capabilities.accountRequests || !fields.canRequest) return
        if (fields.page != AccountPage.Signup && fields.page != AccountPage.VerifySignup) return
        val sending = fields.page == AccountPage.Signup || resend
        if (sending && fields.resendSeconds > 0 || !sending && !fields.canVerifySignup) return
        form.update { it.copy(busy = true, message = null, error = null) }
        viewModelScope.launch {
            try {
                if (sending) {
                    check(server.sendSignupCode(step.baseUrl, fields.username, fields.email))
                    codeSent(AccountPage.VerifySignup)
                    return@launch
                }
                check(server.requestAccess(step.baseUrl, fields.username, fields.email, fields.password, fields.resetCode))
                clearReset()
                password = ""
                username = ""
                email = ""
                form.update { it.copy(page = AccountPage.Pending, resendSeconds = 0) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val message = when (e.httpStatus) {
                    422 -> "Check your details. That username or email may already be in use or awaiting approval."
                    400 -> "Invalid or expired code. Check your latest email or request a new code."
                    429 -> "Too many attempts. Wait before trying again."
                    403 -> "This server has closed sign-ups."
                    404, 405 -> "This server needs an update to support email verification."
                    503 -> "Couldn’t send the verification email. Check the address or contact the server owner."
                    else -> "Couldn't send your request. Check your connection and try again."
                }
                form.update { it.copy(message = message) }
            } finally {
                form.update { it.copy(busy = false) }
            }
        }
    }

    fun backToAddress() {
        if (form.value.busy) return
        changePage(AccountPage.Login)
        email = ""
        form.update { it.copy(step = ConnectStep.Address, error = null) }
    }

    fun signIn() {
        val step = form.value.step as? ConnectStep.SignIn ?: return
        if (!form.value.copy(email = email, password = password).canSignIn) return
        form.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            val error = when (val result = server.signIn(step.baseUrl, step.info, email.trim(), password)) {
                // The app switches to Home as soon as the session is saved.
                is SignInClient.Result.SignedIn -> {
                    password = ""
                    null
                }

                SignInClient.Result.WrongPassword -> ConnectError.WrongPassword

                SignInClient.Result.PendingApproval -> {
                    password = ""
                    form.update { it.copy(page = AccountPage.Pending, message = null) }
                    null
                }

                SignInClient.Result.SignInOff -> ConnectError.SignInOff

                is SignInClient.Result.TooManyAttempts -> {
                    startCountdown(result.retryAfterSeconds.toInt())
                    ConnectError.TooManyAttempts(result.retryAfterSeconds.toInt())
                }

                SignInClient.Result.Unreachable -> ConnectError.Unreachable

                is SignInClient.Result.Failed ->
                    ConnectError.SignInFailed(result.status)
            }
            form.update { it.copy(busy = false, error = error) }
        }
    }

    /** 429: wait `Retry-After` seconds before the next try, counting down on screen. */
    private fun startCountdown(seconds: Int) {
        countdown?.cancel()
        countdown = viewModelScope.launch {
            for (left in seconds downTo 1) {
                form.update {
                    if (it.error is ConnectError.TooManyAttempts) {
                        it.copy(
                            error = ConnectError.TooManyAttempts(left),
                        )
                    } else {
                        it
                    }
                }
                delay(ONE_SECOND_MS)
            }
            form.update { if (it.error is ConnectError.TooManyAttempts) it.copy(error = null) else it }
        }
    }

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
        const val ONE_SECOND_MS = 1_000L
    }
}
