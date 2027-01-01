package com.henriquesebastiao.downtify.feature.settings

import android.media.AudioDeviceInfo
import com.henriquesebastiao.downtify.core.player.GlassesProfile
import com.henriquesebastiao.downtify.core.player.OutputDevice
import com.henriquesebastiao.downtify.core.player.OutputState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.*
import org.junit.Assert.*
import org.junit.Test

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [34])
@OptIn(ExperimentalCoroutinesApi::class)
class RemoteLifetimeTest {
    private val device = OutputDevice(5, "RB Meta", AudioDeviceInfo.TYPE_BLUETOOTH_A2DP)
    private val paused = OutputState(listOf(device), preferred = device.id)
    private val playing = paused.copy(playing = true, routed = device.id)
    private val route = MutableStateFlow(paused)
    private val owner = MutableStateFlow(true)
    private val controls = MutableStateFlow(GlassesProfile(device.name))

    private fun TestScope.start() = launch {
        guardRemote(owner, route, controls, device.name, device.id)
    }.also { runCurrent() }

    @Test fun onlyARealResumeResetsTheTwoMinuteDeadline() = runTest {
        val session = start()
        advanceTimeBy(119_999)
        assertTrue(session.isActive)
        route.value = playing
        advanceTimeBy(600_000)
        assertTrue(session.isActive)
        route.value = paused
        advanceTimeBy(90_000)
        route.value = paused.copy(lastRouted = device.id)
        advanceTimeBy(30_001)
        assertTrue(session.isCancelled)
    }

    @Test fun signOutForgetAndRouteChangesStopTheSessionImmediately() = runTest {
        for (changed in listOf(playing.copy(routed = 6), paused.copy(preferred = 6), OutputState())) {
            route.value = playing
            val session = start()
            route.value = changed
            runCurrent()
            assertTrue(session.isCancelled)
        }
        route.value = paused
        val forgotten = start()
        controls.value = GlassesProfile()
        runCurrent()
        assertTrue(forgotten.isCancelled)
        controls.value = GlassesProfile(device.name)
        val signedOut = start()
        owner.value = false
        runCurrent()
        assertTrue(signedOut.isCancelled)
    }
}
