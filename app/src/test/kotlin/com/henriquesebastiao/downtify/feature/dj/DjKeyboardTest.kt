package com.henriquesebastiao.downtify.feature.dj

import android.view.View
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteType
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.henriquesebastiao.downtify.core.designsystem.theme.DowntifyTheme
import com.henriquesebastiao.downtify.ui.common.LocalBottomBarsInset
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w384dp-h832dp-mdpi", sdk = [34])
@RunWith(AndroidJUnit4::class)
class DjKeyboardTest {
    @get:Rule val compose = createComposeRule()

    @Test fun composerTracksKeyboardAbovePhoneNavigation() {
        lateinit var view: View
        val mini = mutableStateOf(0)
        val keyboard = mutableStateOf(0)
        var reportedIme = 0
        compose.setContent {
            view = LocalView.current
            reportedIme = WindowInsets.ime.getBottom(LocalDensity.current)
            DowntifyTheme(darkTheme = true) {
                Box(Modifier.fillMaxSize()) {
                    NavigationSuiteScaffold(
                        layoutType = NavigationSuiteType.ShortNavigationBarCompact,
                        navigationSuiteItems = {
                            item(selected = true, onClick = {}, icon = { Text("Home") })
                        },
                    ) {
                        Box(Modifier.fillMaxSize().testTag("viewport")) {
                            CompositionLocalProvider(LocalBottomBarsInset provides mini.value.dp) {
                                DjContent(DjState(linked = true), {}, {}, {}, {}, {}, {})
                            }
                        }
                    }
                    if (keyboard.value > 0) {
                        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(keyboard.value.dp)
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                            contentAlignment = Alignment.Center) {
                            Text("Keyboard area", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
        fun setKeyboard(height: Int, navigationHeight: Int = 48) {
            compose.runOnIdle {
                keyboard.value = height
                val insets = WindowInsetsCompat.Builder()
                    .setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, height))
                    .setVisible(WindowInsetsCompat.Type.ime(), height > 0)
                    .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, 0, navigationHeight))
                    .build()
                ViewCompat.dispatchApplyWindowInsets(view.parent as View, insets)
            }
            compose.waitForIdle()
            assertEquals(height, reportedIme)
        }
        val field = compose.onNode(hasSetTextAction())
        field.performClick()
        setKeyboard(360)
        System.getenv("SOUND_PREVIEWS")?.let { dir ->
            val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
            java.io.File(dir, "dj-keyboard.png").outputStream().use {
                bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
            }
        }
        fun checkGap() {
            val screen = compose.onRoot().getBoundsInRoot()
            val viewport = compose.onNodeWithTag("viewport").getBoundsInRoot()
            val edge = minOf(screen.bottom - keyboard.value.dp, viewport.bottom - mini.value.dp)
            assertEquals(8.dp, edge - field.getBoundsInRoot().bottom)
        }
        checkGap()
        mini.value = 68
        field.performTextInput("Build a playlist")
        checkGap()
        setKeyboard(264)
        checkGap()
        setKeyboard(0)
        checkGap()
        mini.value = 0
        checkGap()
        setKeyboard(310, navigationHeight = 24)
        checkGap()
        setKeyboard(0, navigationHeight = 24)
        checkGap()
        compose.onNodeWithText("Build a playlist").assertIsDisplayed()
    }
}
