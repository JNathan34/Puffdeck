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
        org.robolectric.shadows.ShadowBuild.setSupportedAbis(arrayOf("arm64-v8a"))
        compose.setContent { DowntifyTheme(groove = true) { SettingsScreen(SettingsUiState(), SettingsActions()) } }
        compose.onNodeWithText("Devices").performScrollTo().performClick()
        compose.onNodeWithText("Scan PC QR code").assertIsDisplayed()
        compose.onNodeWithText("Connect Meta AI").assertIsDisplayed()
        compose.onNodeWithText("Audio output").assertIsDisplayed()
        compose.onNodeWithText("Button controls").assertIsDisplayed()
        compose.onNodeWithText("Hold play / pause").assertDoesNotExist()
        capture("devices")
        compose.onNodeWithText("Connect Meta AI").performClick()
        compose.onNodeWithText("Developer Mode").assertIsDisplayed()
        capture("meta-setup")
        compose.onNodeWithText("Use Bluetooth controls").performClick()
        compose.onNodeWithText("Glasses audio").assertIsDisplayed()
        compose.onNodeWithText("No Bluetooth audio devices connected.").assertIsDisplayed()
    }

    @Test fun registrationIsSeparateFromBluetoothAndRemote() {
        val device = OutputDevice(21, "RB Meta 05D7", AudioDeviceInfo.TYPE_BLUETOOTH_A2DP)
        val output = mutableStateOf(OutputState(listOf(device), playing = true, routed = 1))
        val link = mutableStateOf(MetaStatus())
        var clicked = 0
        compose.setContent {
            DowntifyTheme(groove = true) {
                Surface {
                    GlassesCard(output.value, GlassesProfile(device.name), link.value, true, {}, { clicked++ })
                }
            }
        }
        compose.onNodeWithText("Bluetooth connected").assertIsDisplayed()
        compose.onNodeWithText("Connect Meta AI").assertIsDisplayed()
        output.value = output.value.copy(routed = 21)
        compose.onNodeWithText("Playing here · Bluetooth").assertIsDisplayed()
        link.value = MetaStatus(linked = true, connected = true, battery = 82)
        compose.onNodeWithText("Meta AI linked · 82%").assertIsDisplayed()
        compose.onNodeWithText("Music controls").performClick()
        link.value = link.value.copy(remote = RemoteState.Ready)
        compose.onNodeWithText("Hold the capture button").assertIsDisplayed()
        compose.onNodeWithText("Stop remote").performClick()
        assertEquals(2, clicked)
        capture("routed")
        link.value = MetaStatus(linked = true)
        compose.onNodeWithText("Meta AI linked · Offline").assertIsDisplayed()
    }

    @Test fun voiceLaunchOptInIsSeparateFromOneShotListeningAndRequiresBeta() {
        val beta = mutableStateOf(false)
        val enabled = mutableStateOf(false)
        var requests = 0
        compose.setContent {
            DowntifyTheme(groove = true) {
                Surface { Column { RequestControls(beta.value, enabled.value, true, { enabled.value = it }, { requests++ }) } }
            }
        }
        compose.onNodeWithText("Listen after voice launch").assertDoesNotExist()
        compose.onNodeWithText("Request music").performClick()
        assertEquals(1, requests)
        beta.value = true
        compose.onNodeWithText("Listen after voice launch").assertIsDisplayed()
        compose.onNode(isToggleable()).assertIsOff().performClick()
        compose.onNode(isToggleable()).assertIsOn()
        assertEquals(1, requests)
        capture("voice-options")
    }

    @Test fun customActionsUpdateWhenReset() {
        val profile = mutableStateOf(GlassesProfile("Ray-Ban Meta", bindings = mapOf(
            RemoteKey.NEXT to RemoteAction.SMART, RemoteKey.PREVIOUS to RemoteAction.BACK,
            RemoteKey.HOLD to RemoteAction.SHUFFLE,
        )))
        var chosen: RemoteKey? = null
        compose.setContent {
            DowntifyTheme(groove = true) {
                Surface { Column { ButtonBindings(profile.value) { chosen = it } } }
            }
        }
        compose.onNodeWithText("Resume or switch playlist").performClick()
        assertEquals(RemoteKey.NEXT, chosen)
        compose.onNodeWithText("Back 15 seconds").assertIsDisplayed()
        compose.onNodeWithText("Toggle shuffle").assertIsDisplayed()
        profile.value = GlassesProfile()
        compose.onNodeWithText("Next song").assertIsDisplayed()
        compose.onNodeWithText("Previous song").assertIsDisplayed()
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
