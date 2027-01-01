package com.henriquesebastiao.downtify.feature.player

import android.media.AudioDeviceInfo as Device
import android.media.MediaRoute2Info
import android.media.MediaRouter2
import io.mockk.verify
import kotlinx.coroutines.test.runTest
import org.robolectric.RuntimeEnvironment
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.CompositionLocalProvider
import androidx.core.app.ActivityOptionsCompat
import io.mockk.every
import io.mockk.mockk
import org.junit.Assert.assertNull
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.henriquesebastiao.downtify.core.designsystem.theme.DowntifyTheme
import com.henriquesebastiao.downtify.core.player.*
import com.henriquesebastiao.downtify.ui.common.PreviewData
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@Config(qualifiers = "w360dp-h800dp")
@RunWith(AndroidJUnit4::class)
class OutputPickerTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun playbackAloneDoesNotChangeTheOutputIcon() {
        val phone = OutputDevice(7, "Phone", Device.TYPE_BUILTIN_SPEAKER)
        val buds = OutputDevice(11, "Pixel Buds", Device.TYPE_BLUETOOTH_A2DP)
        val paused = OutputState(devices = listOf(phone, buds), lastRouted = phone.id)
        assertEquals(OutputKind.Phone, OutputState().displayKind())
        assertEquals(OutputKind.Phone, paused.displayKind())
        assertEquals(OutputKind.Phone, paused.copy(playing = true, routed = phone.id).displayKind())
        assertEquals(OutputKind.Buds, paused.copy(preferred = buds.id).displayKind())
        assertEquals(OutputKind.Buds, paused.copy(lastRouted = buds.id).displayKind())
        assertEquals(OutputKind.Phone, paused.copy(devices = listOf(phone), lastRouted = buds.id).displayKind())
        assertEquals(OutputKind.Phone, paused.copy(playing = true, preferred = buds.id, routed = phone.id).displayKind())
    }

    @Test
    fun classifiesNamedDevicesAndFallsBackToHardwareType() {
        mapOf(
            "Nest Hub Max" to OutputKind.Hub, "Ray-Ban Meta" to OutputKind.Glasses,
            "Pixel Buds" to OutputKind.Buds, "iPad Pro" to OutputKind.Tablet, "iPhone" to OutputKind.Phone,
            "Jacob's PC" to OutputKind.Desktop, "Laptop" to OutputKind.Laptop,
            "Projector" to OutputKind.Projector, "Gaming Headset" to OutputKind.Headset,
            "Nest Audio" to OutputKind.Speaker, "AirPods Max" to OutputKind.Headphones,
            "Unknown" to OutputKind.Bluetooth,
        ).forEach { (name, kind) ->
            assertEquals(name, kind, OutputDevice(2, name, Device.TYPE_BLUETOOTH_A2DP).kind())
        }
        assertEquals(OutputKind.Phone, OutputDevice(1, "Pixel", Device.TYPE_BUILTIN_SPEAKER).kind())
        assertEquals(OutputKind.TV, OutputDevice(3, "", Device.TYPE_HDMI).kind())
    }

    @Test
    @Config(sdk = [35])
    fun reportsActualDeviceEvenWhenTheRequestedRouteWasIgnored() {
        var prompts = 0
        val denied = object : ActivityResultRegistryOwner {
            override val activityResultRegistry = object : ActivityResultRegistry() {
                override fun <I, O> onLaunch(
                    requestCode: Int, contract: ActivityResultContract<I, O>, input: I, options: ActivityOptionsCompat?,
                ) {
                    prompts++
                    dispatchResult(requestCode, android.app.Activity.RESULT_CANCELED, null)
                }
            }
        }
        val selections = mutableListOf<Int?>()
        val state = OutputState(
            devices = listOf(
                OutputDevice(1, "Pixel", Device.TYPE_BUILTIN_SPEAKER),
                OutputDevice(2, "Arctis Nova Pro Wireless", Device.TYPE_BLUETOOTH_A2DP),
            ),
            routed = 2, failed = true, failedDevice = 1, playing = true,
        )
        compose.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides denied) {
                DowntifyTheme { OutputList(state) { selections.add(it) } }
            }
        }
        compose.onNodeWithText("Still playing on Arctis Nova Pro Wireless.").assertIsDisplayed()
        compose.onNodeWithText("Requested").assertDoesNotExist()
        compose.onNode(hasText("This phone") and hasContentDescription("Selected")).assertDoesNotExist()
        compose.onNode(hasText("Arctis Nova Pro Wireless") and hasContentDescription("Selected")).assertIsDisplayed()
        assertEquals(0, prompts)
        compose.onNodeWithText("Switch to this phone").performClick()
        compose.onNodeWithText("Open Android media output").assertIsDisplayed()
        compose.onNodeWithText("Switch to this phone").assertDoesNotExist()
        assertEquals(1, prompts)
        compose.onNode(hasText("This phone") and hasText("Built-in speaker")).performClick()
        compose.onNode(hasText("Arctis Nova Pro Wireless") and hasText("Playing here")).performClick()
        compose.onNodeWithText("Automatic").performClick()
        assertEquals(listOf(1, 2, null), selections)
    }

    @Test
    @Config(sdk = [35])
    fun matchesOnlyUniqueTransferableSystemDevices() {
        fun route(kind: Int, label: String, system: Boolean = true) = mockk<MediaRoute2Info> {
            every { isSystemRoute } returns system
            every { type } returns kind
            every { name } returns label
        }
        val speaker = route(Device.TYPE_BUILTIN_SPEAKER, "Speaker")
        val remote = route(Device.TYPE_BUILTIN_SPEAKER, "Remote", false)
        val headset = route(Device.TYPE_BLUETOOTH_A2DP, "Arctis Nova Pro Wireless")
        val phone = OutputDevice(7, "Samsung", Device.TYPE_BUILTIN_SPEAKER)
        val arctis = OutputDevice(8, "Arctis Nova Pro Wireless", Device.TYPE_BLUETOOTH_A2DP)
        assertEquals(speaker, findTransferRoute(phone, listOf(remote, speaker, headset)))
        assertEquals(headset, findTransferRoute(arctis, listOf(speaker, headset)))
        assertNull(findTransferRoute(phone, listOf(remote, headset)))
        assertNull(findTransferRoute(arctis, listOf(headset, headset)))
        assertNull(findTransferRoute(arctis.copy(name = "Different"), listOf(headset)))
    }

    @Test
    @Config(sdk = [35])
    fun transferWaitsForSpeakerAndConfirmsFromPlayback() = runTest {
        val context = RuntimeEnvironment.getApplication()
        val phone = OutputDevice(7, "Samsung", Device.TYPE_BUILTIN_SPEAKER)
        val headset = OutputDevice(8, "Arctis Nova Pro Wireless", Device.TYPE_BLUETOOTH_A2DP)
        val failed = OutputState(devices = listOf(phone, headset), routed = headset.id, playing = true,
            failed = true, failedDevice = phone.id)
        val route = mockk<MediaRoute2Info> {
            every { isSystemRoute } returns true
            every { type } returns MediaRoute2Info.TYPE_BUILTIN_SPEAKER
        }
        val router = mockk<MediaRouter2>(relaxed = true)
        every { router.systemController.transferableRoutes } returnsMany listOf(emptyList(), listOf(route))
        var reads = 0
        transferMedia(context, phone, router) {
            if (++reads < 4) failed else failed.copy(routed = phone.id, failedDevice = null, failed = false)
        }
        assertEquals(4, reads)
        verify(exactly = 1) { router.transferTo(route) }
        verify(exactly = 1) { router.unregisterRouteCallback(any()) }

        // A newer selection or a paused player must not transfer after a late permission grant.
        transferMedia(context, phone, router) { failed.copy(failedDevice = null) }
        transferMedia(context, phone, router) { failed.copy(playing = false) }
        verify(exactly = 1) { router.transferTo(any()) }
        verify(exactly = 3) { router.unregisterRouteCallback(any()) }
    }

    @Test
    fun outputButtonOpensOurSheet() {
        compose.setContent {
            DowntifyTheme {
                NowPlayingScreen(PlayerState(track = PreviewData.tracks[1]), false, NowPlayingActions())
            }
        }
        compose.onNodeWithContentDescription("Sleep timer").assertDoesNotExist()
        compose.onNodeWithContentDescription("Audio output").performClick()
        compose.onNodeWithText("Automatic").assertIsDisplayed()
    }
}
