package com.henriquesebastiao.downtify.feature.connect

import android.app.Application
import androidx.lifecycle.viewModelScope
import com.henriquesebastiao.downtify.core.data.session.ServerRepository
import com.henriquesebastiao.downtify.core.model.Capabilities
import com.henriquesebastiao.downtify.core.model.ServerInfo
import com.henriquesebastiao.downtify.core.network.ServerProbe
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.*
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class SignupViewModelTest {
    @Test fun verifyEmailBeforeSubmittingAndClearSecretsAfterwards() = runTest {
        val url = "https://music.example.com"
        val email = "lee@example.com"
        val info = ServerInfo("example", "example", "Simply Sound", "3.16.1", 1, true,
            Capabilities(passwordSignIn = true, accountRequests = true))
        val server = mockk<ServerRepository> {
            every { signOutReason } returns MutableStateFlow(null)
            every { clientCertificate } returns MutableStateFlow(null)
            coEvery { probe(url) } returns ServerProbe.Result.Found(url, info)
            coEvery { sendSignupCode(url, "Lee", email) } returns true
            coEvery { requestAccess(url, "Lee", email, "example password", "001234") } returns true
        }
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val model = ConnectViewModel(server, mockk())
        try {
            backgroundScope.launch { model.uiState.collect {} }
            model.onAddressChange(url)
            model.connect()
            runCurrent()
            model.changePage(AccountPage.Signup)
            model.onUsernameChange("Lee")
            model.onEmailChange(email)
            model.onPasswordChange("example password")
            model.request()
            runCurrent()
            assertEquals(AccountPage.VerifySignup, model.uiState.value.page)
            model.request(resend = true)
            model.onResetCode("00123")
            model.request()
            runCurrent()
            coVerify(exactly = 1) { server.sendSignupCode(any(), any(), any()) }
            coVerify(exactly = 0) { server.requestAccess(any(), any(), any(), any(), any()) }
            advanceTimeBy(60_000)
            runCurrent()
            model.request(resend = true)
            runCurrent()
            assertEquals("", model.resetCode)
            coVerify(exactly = 2) { server.sendSignupCode(any(), any(), any()) }
            model.onResetCode("001 234")
            model.request()
            runCurrent()
            assertEquals(AccountPage.Pending, model.uiState.value.page)
            assertEquals("", model.resetCode)
            assertEquals("", model.password)
        } finally {
            model.viewModelScope.cancel()
            Dispatchers.resetMain()
        }
    }
}
