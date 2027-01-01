package com.henriquesebastiao.downtify.feature.settings

import android.Manifest
import android.app.Application
import android.content.Context
import android.os.Looper
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ApplicationProvider
import com.meta.wearable.dat.core.Wearables
import com.meta.wearable.dat.core.types.RegistrationState
import com.meta.wearable.dat.mockdevice.MockDeviceKit
import com.meta.wearable.dat.mockdevice.api.MockDeviceKitConfig
import com.henriquesebastiao.downtify.core.player.PlayerController
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import java.time.Duration
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class MetaSdkTest {
    // DAT delivers events from worker threads, while the app observes them on Main.
    private fun pump(until: () -> Boolean) {
        repeat(250) {
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(20))
            if (until()) return
            Thread.sleep(10)
        }
        fail("Timed out waiting for DAT. Registration = ${Wearables.registrationState.value}")
    }

    @Test fun verifiedLaunchUsesTheExistingPlayerOnlyWithPermissionOutsideRooms() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val player = mockk<PlayerController>()
        every { player.inRoom } returns true
        coEvery { player.resumeOrSwitchPlaylist() } returns true
        val link = MetaRemote(app, player)
        shadowOf(app).denyPermissions(Manifest.permission.BLUETOOTH_CONNECT)
        assertFalse(link.onVoiceLaunch())
        shadowOf(app).grantPermissions(Manifest.permission.BLUETOOTH_CONNECT)
        assertFalse(link.onVoiceLaunch())
        coVerify(exactly = 0) { player.resumeOrSwitchPlaylist() }
        every { player.inRoom } returns false
        assertTrue(link.onVoiceLaunch())
        coVerify(exactly = 1) { player.resumeOrSwitchPlaylist() }
    }

    @Test fun permissionBeforeInitializationAndRegistrationWithoutBluetoothAudio() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val remote = MetaRemote(app, mockk())
        val store = ViewModelStore().apply { put("remote", remote) }
        shadowOf(app).denyPermissions(Manifest.permission.BLUETOOTH_CONNECT)
        assertFalse(remote.initialize())
        shadowOf(app).grantPermissions(Manifest.permission.BLUETOOTH_CONNECT)
        assertTrue(remote.initialize())
        val kit = MockDeviceKit.getInstance(app)
        try {
            app.getSharedPreferences("wearables", Context.MODE_PRIVATE).edit().putBoolean("requested", true).apply()
            remote.enter()
            kit.enable(MockDeviceKitConfig(initiallyRegistered = true, initialPermissionsGranted = true, isDevMode = true))
            pump { remote.status.linked }
            assertEquals(RegistrationState.REGISTERED, Wearables.registrationState.value)
            assertTrue(Wearables.isDevMode)
            assertFalse(remote.status.connected)

        } finally {
            remote.leave()
            store.clear()
            if (kit.isEnabled) kit.disable()
        }
    }
}
