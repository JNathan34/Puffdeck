package com.henriquesebastiao.downtify.feature.settings

import android.Manifest
import android.app.Application
import android.content.Context
import android.os.Looper
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ApplicationProvider
import com.meta.wearable.dat.core.Wearables
import com.meta.wearable.dat.core.types.RegistrationState
import com.meta.wearable.dat.inputs.types.*
import com.meta.wearable.dat.mockdevice.MockDeviceKit
import com.meta.wearable.dat.mockdevice.api.MockDeviceKitConfig
import io.mockk.mockk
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

    @Test fun onlyDistinctCaptureHoldsReachPlaybackDuringAnActiveSession() {
        val filter = CaptureHolds()
        val press = InputEvent.Capture(CapturePressType.HOLD, InputSource.CAPTURE_BUTTON, 22L)
        assertFalse(filter.accept(press, false))
        assertFalse(filter.accept(press.copy(pressType = CapturePressType.SHORT_PRESS), true))
        assertFalse(filter.accept(press.copy(pressType = CapturePressType.DOUBLE_PRESS), true))
        assertFalse(filter.accept(press.copy(source = InputSource.CAPTOUCH), true))
        assertTrue(filter.accept(press, true))
        assertFalse(filter.accept(press, true))
        assertTrue(filter.accept(press.copy(timestampMs = 1030L), true))
    }

    @Test fun permissionBeforeInitializationAndRegistrationWithoutBluetoothAudio() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val remote = MetaRemote(app, mockk(), mockk())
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
