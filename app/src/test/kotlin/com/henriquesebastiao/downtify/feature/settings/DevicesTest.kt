package com.henriquesebastiao.downtify.feature.settings

import android.content.Context
import android.media.AudioDeviceInfo
import android.provider.MediaStore
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Surface
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.henriquesebastiao.downtify.MainActivity
import com.henriquesebastiao.downtify.core.designsystem.theme.DowntifyTheme
import com.henriquesebastiao.downtify.core.player.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w390dp-h844dp-mdpi", sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DevicesTest {
    @get:Rule val compose = createComposeRule()

    private fun capture(name: String) {
        val folder = System.getenv("SOUND_PREVIEWS") ?: return
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        java.io.File(folder, "$name.png").outputStream().use {
            bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    @Test fun openDevicesAndSeeDisconnectedState() {
        compose.setContent { DowntifyTheme(groove = true) { SettingsScreen(SettingsUiState(), SettingsActions()) } }
        compose.onNodeWithText("Devices").performScrollTo().performClick()
        compose.onNodeWithText("Scan PC QR code").assertIsDisplayed()
        compose.onNodeWithText("Link glasses").assertIsDisplayed()
        capture("devices")
        compose.onNodeWithText("Link glasses").performClick()
        compose.onNodeWithText("Link your glasses").assertIsDisplayed()
        compose.onNodeWithText("No Bluetooth audio devices connected.").assertIsDisplayed()
    }

    @Test fun onlyShowPlayingWhenTheAudioRouteMatches() {
        val device = OutputDevice(21, "Ray-Ban Meta", AudioDeviceInfo.TYPE_BLUETOOTH_A2DP)
        val output = mutableStateOf(OutputState(listOf(device), playing = true, routed = 1))
        var routed = false
        var toggled = false
        compose.setContent {
            DowntifyTheme(groove = true) {
                Surface { Column {
                    GlassesCard(output.value, GlassesProfile(device.name), "Next button", true,
                        {}, {}, true, { toggled = true }, { routed = true }, {})
                } }
            }
        }
        compose.onNodeWithText("Playing here").assertDoesNotExist()
        compose.onNodeWithText("Use glasses").performClick()
        assertTrue(routed)
        output.value = output.value.copy(routed = 21)
        compose.onNodeWithText("Playing here").assertIsDisplayed()
        compose.onNodeWithText("Pause").performClick()
        assertTrue(toggled)
        capture("routed")
        output.value = output.value.copy(devices = emptyList(), routed = null)
        compose.onNodeWithText("Disconnected").assertIsDisplayed()
    }

    @Test fun guideShowsCustomActionsAndUpdatesWhenReset() {
        val profile = mutableStateOf(GlassesProfile("Ray-Ban Meta", bindings = mapOf(
            RemoteKey.NEXT to RemoteAction.FORWARD, RemoteKey.PREVIOUS to RemoteAction.BACK,
            RemoteKey.HOLD to RemoteAction.SHUFFLE,
        )))
        compose.setContent {
            DowntifyTheme(groove = true) {
                Surface { Column {
                    GlassesCard(OutputState(), profile.value, "", false, {}, {}, true, {}, {}, {})
                } }
            }
        }
        compose.onNodeWithText("Forward 30 seconds").assertIsDisplayed()
        compose.onNodeWithText("Back 15 seconds").assertIsDisplayed()
        compose.onNodeWithText("Toggle shuffle").assertIsDisplayed()
        compose.onNodeWithText("Next").assertDoesNotExist()
        capture("custom")
        profile.value = GlassesProfile()
        compose.onNodeWithText("Next").assertIsDisplayed()
        compose.onNodeWithText("Previous").assertIsDisplayed()
        compose.onNodeWithText("Toggle shuffle").assertDoesNotExist()
    }

    @Test fun shortcutOpensSimplySoundWithGenericPlayIntent() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val intent = requireNotNull(resumeShortcut(context).intent)
        assertEquals(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH, intent.action)
        assertEquals(MainActivity::class.java.name, intent.component?.className)
        assertNull(intent.data)
    }
}
