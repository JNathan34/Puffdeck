package com.henriquesebastiao.downtify.feature.player

import android.media.AudioDeviceInfo as Device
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
    fun reportsActualDeviceEvenWhenTheRequestedRouteWasIgnored() {
        val selections = mutableListOf<Int?>()
        val state = OutputState(
            devices = listOf(
                OutputDevice(1, "Pixel", Device.TYPE_BUILTIN_SPEAKER),
                OutputDevice(2, "Pixel Buds", Device.TYPE_BLUETOOTH_A2DP),
            ),
            routed = 1, preferred = 2, playing = true,
        )
        compose.setContent { DowntifyTheme { OutputList(state) { selections.add(it) } } }
        compose.onNodeWithText("Android kept", substring = true).assertExists()
        compose.onNode(hasText("This phone") and hasText("Playing here")).performClick()
        compose.onNode(hasText("Pixel Buds") and hasText("Requested")).performClick()
        compose.onNodeWithText("Automatic").performClick()
        assertEquals(listOf(1, 2, null), selections)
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
