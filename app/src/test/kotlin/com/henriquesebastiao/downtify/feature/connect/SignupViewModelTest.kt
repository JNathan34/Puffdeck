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
            coEvery { signupUsernameAvailable(url, "Lee") } returns true
            coEvery { signupUsernameAvailable(url, "Taken") } returns false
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
            model.onEmailChange(email)
            model.onUsernameChange("Taken")
            model.changePage(AccountPage.SignupPassword)
            advanceTimeBy(351)
            runCurrent()
            assertEquals(UsernameCheck.Taken, model.uiState.value.usernameCheck)
            model.changePage(AccountPage.SignupPassword)
            assertEquals(AccountPage.Signup, model.uiState.value.page)
            model.onUsernameChange("Lee1")
            model.onUsernameChange("Lee")
            advanceTimeBy(351)
            runCurrent()
            coVerify(exactly = 0) { server.signupUsernameAvailable(any(), "Lee1") }
            assertEquals(UsernameCheck.Available, model.uiState.value.usernameCheck)
            model.request()
            model.changePage(AccountPage.SignupPassword)
            runCurrent()
            assertEquals(AccountPage.SignupPassword, model.uiState.value.page)
            model.onPasswordChange("example password")
            model.request()
            model.onConfirmPassword("example Password")
            model.request()
            runCurrent()
            coVerify(exactly = 0) { server.sendSignupCode(any(), any(), any()) }
            model.changePage(AccountPage.Signup)
            assertEquals(email, model.email)
            assertEquals("Lee", model.username)
            assertEquals("", model.password)
            assertEquals("", model.confirmPassword)
            model.changePage(AccountPage.SignupPassword)
            model.onPasswordChange("example password")
            model.onConfirmPassword("example password")
            model.request()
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
            assertEquals("", model.confirmPassword)
            assertEquals("", model.username)
        } finally {
            model.viewModelScope.cancel()
            Dispatchers.resetMain()
        }
    }
}
