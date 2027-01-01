package com.henriquesebastiao.downtify.feature.settings

import android.Manifest
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.meta.wearable.dat.core.Wearables
import com.meta.wearable.dat.core.types.RegistrationState
import com.meta.wearable.dat.inputs.types.CapturePressType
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
    @Test fun captureHoldAndOneShotRequestInSeparateSessions() {
        assumeTrue(supportsMeta)
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        if (!context.nearbyGranted()) {
            instrumentation.uiAutomation.grantRuntimePermission(context.packageName, Manifest.permission.BLUETOOTH_CONNECT)
        }
        runBlocking(Dispatchers.Main) {
            Wearables.initialize(context)
            val kit = MockDeviceKit.getInstance(context)
            kit.enable(MockDeviceKitConfig(initiallyRegistered = true, initialPermissionsGranted = true, isDevMode = true))
            try {
                withTimeout(30_000) {
                    Wearables.registrationState.first { it == RegistrationState.REGISTERED }
                    val pair = kit.pairGlasses(GlassesModel.RAYBAN_META).getOrThrow()
                    pair.powerOn()
                    pair.unfold()
                    pair.don()
                    Wearables.devices.first { pair.deviceIdentifier in it }
                    val ready = CompletableDeferred<Unit>()
                    val pressed = CompletableDeferred<Unit>()
                    var holds = 0
                    val session = launch {
                        runButtonSession(context, pair.deviceIdentifier, { ready.complete(Unit) }, {}) {
                            holds++
                            pressed.complete(Unit)
                        }
                    }
                    ready.await()
                    val input = pair.services.input
                    input.capture(CapturePressType.SHORT_PRESS)
                    input.capture(CapturePressType.DOUBLE_PRESS)
                    input.capture(CapturePressType.HOLD)
                    pressed.await()
                    session.cancelAndJoin()
                    input.capture(CapturePressType.HOLD)
                    assertEquals(1, holds)
                    val speech = pair.services.speech
                    val listening = CompletableDeferred<Unit>()
                    val spoken = async { requestFromGlasses { listening.complete(Unit) } }
                    listening.await()
                    speech.simulateTranscription("Play a", false, .75f)
                    speech.simulateTranscription("Play album Sunrise", true, .98f)
                    assertEquals("Play album Sunrise", spoken.await())
                    while (speech.isListening) delay(10)
                    pair.powerOff()
                }
            } finally {
                kit.disable()
            }
        }
    }
}
