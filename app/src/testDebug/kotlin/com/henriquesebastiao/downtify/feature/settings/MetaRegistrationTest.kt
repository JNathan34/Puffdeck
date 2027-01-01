package com.henriquesebastiao.downtify.feature.settings

import android.Manifest
import android.app.Application
import android.content.Intent
import androidx.activity.compose.LocalActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ApplicationProvider
import com.meta.wearable.dat.core.registration.RegistrationRequest
import com.meta.wearable.dat.core.registration.RegistrationRequestError
import com.meta.wearable.dat.core.types.DatResult
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class MetaRegistrationTest {
    @get:Rule val compose = createComposeRule()

    private fun request(id: String) = mockk<RegistrationRequest> {
        every { flowId } returns id
        every { cancelRegistration() } returns DatResult.success(Unit)
        every { continueRegistration(any()) } returns DatResult.failure(RegistrationRequestError.REGISTRATION_FAILED)
    }

    @Test fun cancelWithoutBluetoothAndIgnoreStaleResultsOrDuplicateFlows() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        shadowOf(app).denyPermissions(Manifest.permission.BLUETOOTH_CONNECT)
        val link = MetaRemote(app, mockk(), mockk())
        val store = ViewModelStore().apply { put("link", link) }
        val first = request("first")
        val duplicate = request("first")
        val another = request("another")
        val last = request("last")
        link.registrations.offer(first, busy = false)
        compose.setContent { MetaRegistrationHost(link, checkNotNull(LocalActivity.current)) }
        compose.onNodeWithText("Connect to Meta AI?").assertIsDisplayed()
        link.registrations.offer(duplicate, busy = false)
        link.registrations.offer(another, busy = false)
        compose.onNodeWithText("Cancel").performClick()
        compose.onNodeWithText("Connect to Meta AI?").assertDoesNotExist()
        link.registrations.offer(duplicate, busy = false)
        assertNull(link.registrations.pending)
        link.registrations.offer(last, busy = false)
        assertFalse(link.registrations.take(first))
        assertSame(last, link.registrations.pending)
        store.clear()
        verify(exactly = 1) { first.cancelRegistration() }
        verify(exactly = 1) { another.cancelRegistration() }
        verify(exactly = 1) { last.cancelRegistration() }
        verify(exactly = 0) { duplicate.cancelRegistration() }
        verify(exactly = 0) { first.continueRegistration(any()) }
    }

    @Test fun ordinaryLaunchPassesThroughAndContinueConsumesEvenAFailedRequestOnce() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        shadowOf(app).grantPermissions(Manifest.permission.BLUETOOTH_CONNECT)
        val link = MetaRemote(app, mockk(), mockk())
        val store = ViewModelStore().apply { put("link", link) }
        assertFalse(link.handleRegistration(Intent(Intent.ACTION_MAIN)))
        assertNull(link.registrations.pending)
        val incoming = request("warm")
        compose.setContent { MetaRegistrationHost(link, checkNotNull(LocalActivity.current)) }
        link.registrations.offer(incoming, busy = false)
        compose.onNodeWithText("Continue").performClick()
        compose.onNodeWithText("Connect to Meta AI?").assertDoesNotExist()
        assertFalse(link.status.pending)
        assertTrue(link.status.message.isNotBlank())
        link.registrations.offer(incoming, busy = false)
        assertNull(link.registrations.pending)
        store.clear()
        verify(exactly = 1) { incoming.continueRegistration(any()) }
        verify(exactly = 0) { incoming.cancelRegistration() }
    }
}
