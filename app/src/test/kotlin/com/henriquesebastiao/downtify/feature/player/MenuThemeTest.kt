package com.henriquesebastiao.downtify.feature.player

import android.graphics.Bitmap
import android.media.AudioDeviceInfo as Device
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.henriquesebastiao.downtify.core.data.settings.Look
import com.henriquesebastiao.downtify.core.data.settings.LookBook
import com.henriquesebastiao.downtify.core.data.settings.ThemeMode
import com.henriquesebastiao.downtify.core.data.settings.UserSettings
import com.henriquesebastiao.downtify.core.designsystem.component.coverColorScheme
import com.henriquesebastiao.downtify.core.player.OutputDevice
import com.henriquesebastiao.downtify.core.player.OutputState
import com.henriquesebastiao.downtify.feature.settings.SoundTheme
import com.henriquesebastiao.downtify.ui.common.PuffSheet
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w384dp-h832dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MenuThemeTest {
    @get:Rule val compose = createComposeRule()

    private val outputs = OutputState(
        devices = listOf(
            OutputDevice(1, "Phone", Device.TYPE_BUILTIN_SPEAKER),
            OutputDevice(2, "Arctis Nova Pro Wireless", Device.TYPE_BLUETOOTH_A2DP),
        ),
        routed = 2, playing = true,
    )

    @Test fun outputFollowsAppEvenWhenThePlayingCoverChanges() {
        val settings = mutableStateOf(UserSettings(theme = ThemeMode.Dark))
        val cover = mutableStateOf(coverColorScheme(0xff0088ff.toInt(), true))
        lateinit var app: ColorScheme
        lateinit var player: ColorScheme
        lateinit var sheet: ColorScheme
        compose.setContent {
            SoundTheme(settings.value) {
                val appColors = MaterialTheme.colorScheme
                // Apply a deterministic album palette without depending on an image download.
                MaterialTheme(colorScheme = cover.value) {
                    val playerColors = MaterialTheme.colorScheme
                    SideEffect {
                        app = appColors
                        player = playerColors
                    }
                    PuffSheet({}) {
                        val sheetColors = MaterialTheme.colorScheme
                        SideEffect { sheet = sheetColors }
                        OutputList(outputs) {}
                    }
                }
            }
        }

        fun checkOutput(name: String) {
            compose.onNodeWithText("Playing here").assertIsDisplayed()
            val bitmap = capture("Audio output", name)
            assertNotEquals(app.primary, player.primary)
            assertEquals(cover.value.primary, player.primary)
            assertEquals(app.primary, sheet.primary)
            assertEquals(app.onSurface, sheet.onSurface)
            assertTrue(bitmap.containsColor(app.surfaceContainerLow.toArgb()))
            assertTrue(bitmap.containsColor(app.primaryContainer.toArgb()))
            assertTrue(bitmap.containsColor(app.primary.toArgb()))
        }
        checkOutput("output")
        compose.runOnIdle { cover.value = coverColorScheme(0xffff3300.toInt(), true) }
        checkOutput("output-next")
        compose.runOnIdle {
            settings.value = UserSettings(theme = ThemeMode.Light, looks = LookBook(
                Look(accent = 0x792196, canvas = 0xfff6ff, cards = 0xeeddf4),
            ))
        }
        checkOutput("output-custom")
    }

    @Test fun timerWheelAndActionsUseAppColors() {
        lateinit var app: ColorScheme
        val cover = coverColorScheme(0xff0088ff.toInt(), true)
        compose.setContent {
            SoundTheme(UserSettings(theme = ThemeMode.Dark, amoled = true)) {
                val colors = MaterialTheme.colorScheme
                SideEffect { app = colors }
                MaterialTheme(colorScheme = cover) { TimerDialog(3752, {}, {}) }
            }
        }
        val bitmap = capture("Sleep timer", "timer")
        assertTrue(bitmap.containsColor(app.primaryContainer.toArgb()))
        assertTrue(bitmap.containsColor(app.primary.toArgb()))
        assertTrue(!bitmap.containsColor(cover.primaryContainer.toArgb()))
    }

    private fun capture(label: String, name: String): Bitmap {
        compose.onNodeWithText(label).assertIsDisplayed()
        // The modal has a separate window from the activity being captured by Compose.
        val bitmap = compose.runOnIdle {
            val view = checkNotNull(ShadowDialog.getLatestDialog().window).decorView
            Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
                .also { view.draw(android.graphics.Canvas(it)) }
        }
        System.getenv("SOUND_PREVIEWS")?.let { dir ->
            File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        return bitmap
    }

    private fun Bitmap.containsColor(argb: Int): Boolean {
        val row = IntArray(width)
        for (y in 0 until height) {
            getPixels(row, 0, width, 0, y, width, 1)
            if (argb in row) return true
        }
        return false
    }
}
