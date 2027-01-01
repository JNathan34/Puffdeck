package com.henriquesebastiao.downtify.feature.settings

import android.Manifest
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.meta.wearable.dat.core.Wearables
import com.meta.wearable.dat.core.types.RegistrationState
import com.meta.wearable.dat.core.selectors.AutoDeviceSelector
import com.meta.wearable.dat.core.voiceinvocations.startVoiceInvocationsStream
import com.meta.wearable.dat.mockdevice.MockDeviceKit
import com.meta.wearable.dat.mockdevice.api.GlassesModel
import com.meta.wearable.dat.mockdevice.api.MockDeviceKitConfig
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/** The kit loads Meta's ARM64 Android native libraries when pairing a virtual device. */
@RunWith(AndroidJUnit4::class)
class MetaDeviceTest {
    @Test fun metaLaunchArrivesWithoutDeviceSessionOrMicrophone() {
        assumeTrue(supportsMeta)
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        if (!context.nearbyGranted()) {
            instrumentation.uiAutomation.grantRuntimePermission(context.packageName, Manifest.permission.BLUETOOTH_CONNECT)
        }
        runBlocking(Dispatchers.Main) {
            Wearables.initialize(context)
            val kit = MockDeviceKit.getInstance(context)
            kit.enable(MockDeviceKitConfig(initiallyRegistered = true, initialPermissionsGranted = false, isDevMode = true))
            try {
                withTimeout(30_000) {
                    Wearables.registrationState.first { it == RegistrationState.REGISTERED }
                    val pair = kit.pairGlasses(GlassesModel.RAYBAN_META).getOrThrow()
                    pair.powerOn()
                    pair.unfold()
                    pair.don()
                    Wearables.devices.first { pair.deviceIdentifier in it }
                    val launched = CompletableDeferred<Unit>()
                    var count = 0
                    val window = VoiceWindow(this) {
                        Wearables.startVoiceInvocationsStream(AutoDeviceSelector())
                    }
                    window.listen {
                        count++
                        launched.complete(Unit)
                        true
                    }
                    val invocation = pair.services.voiceInvocation
                    while (!invocation.hasConnectedApps) delay(10)
                    invocation.simulateLaunchAppAction()
                    launched.await()
                    while (invocation.hasConnectedApps) delay(10)
                    assertEquals(1, count)
                    pair.powerOff()
                }
            } finally {
                kit.disable()
            }
        }
    }
}
