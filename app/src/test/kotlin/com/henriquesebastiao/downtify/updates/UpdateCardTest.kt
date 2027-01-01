package com.henriquesebastiao.downtify.updates

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.henriquesebastiao.downtify.BuildConfig
import com.henriquesebastiao.downtify.core.designsystem.theme.DowntifyTheme
import com.henriquesebastiao.downtify.feature.about.versionLog
import java.io.File
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h780dp-mdpi", sdk = [34])
@RunWith(AndroidJUnit4::class)
class UpdateCardTest {
    @get:Rule val compose = createComposeRule()
    private val release = Release(BuildConfig.VERSION_CODE + 1, "0.10.47", "fixture", 4633666L, "")

    @Test fun installedHighlightsThenNextReleaseNeverStackOrReturnAfterDismissal() {
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val prefs = Updates.preferences(context)
        prefs.edit().putInt("seen_build", BuildConfig.VERSION_CODE - 1).commit()
        val generation = mutableStateOf(1)
        Updates.offer.value = UpdateOffer(release)
        Updates.dismissed.value = 0
        try {
            compose.setContent {
                DowntifyTheme(groove = true, darkTheme = true) {
                    androidx.compose.runtime.key(generation.value) { UpdatePrompt() }
                }
            }
            fun awaitText(text: String) {
                compose.waitUntil(5000) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
            }
            awaitText("What’s new")
            compose.onNodeWithText("Update available").assertDoesNotExist()
            compose.onNodeWithText("Got it").performClick()
            awaitText("Update available")
            compose.onNodeWithText("What’s new").assertDoesNotExist()
            assertFalse(pendingNotes(context))
            compose.onNodeWithText("Later").performClick()
            compose.waitForIdle()
            assertEquals(release.code, Updates.dismissed.value)
            generation.value++
            compose.waitForIdle()
            compose.onNodeWithText("What’s new").assertDoesNotExist()
            compose.onNodeWithText("Update available").assertDoesNotExist()
            Updates.dismissed.value = 0
            awaitText("Update available")
            compose.onNodeWithText("What’s new").assertDoesNotExist()
        } finally {
            Updates.offer.value = null
            Updates.dismissed.value = 0
            prefs.edit().clear().commit()
        }
    }

    @Test fun phone() = cards(true, "phone")

    @Config(qualifiers = "w320dp-h534dp-mdpi", sdk = [34])
    @Test fun compact() = cards(false, "compact")

    @Config(qualifiers = "w800dp-h970dp-mdpi", sdk = [34])
    @Test fun tablet() = cards(false, "tablet")

    private fun cards(dark: Boolean, size: String) {
        var event = ""
        val offer = mutableStateOf<UpdateOffer?>(null)
        compose.setContent {
            DowntifyTheme(groove = dark, darkTheme = dark) {
                Box(Modifier.fillMaxSize().background(if (dark) Color(0xff08090b) else Color(0xff9b9fa4)),
                    contentAlignment = Alignment.Center) {
                    val next = offer.value
                    if (next == null) WhatsNew(versionLog.first()) { event = if (it) "log" else "seen" }
                    else UpdateAvailable(next, { event = "download" }, { event = "later" })
                }
            }
        }
        fun capture(name: String) {
            compose.waitForIdle()
            System.getenv("SOUND_PREVIEWS")?.let { dir ->
                File(dir, size + "-" + name + ".png").outputStream().use {
                    compose.onRoot().captureToImage().asAndroidBitmap()
                        .compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
                }
            }
        }
        compose.onNodeWithText("What’s new").assertIsDisplayed()
        compose.onNodeWithText("Simply Sound " + BuildConfig.VERSION_NAME).assertIsDisplayed()
        compose.onNodeWithText("Got it").assertIsDisplayed()
        capture("notes")
        compose.onNodeWithText("View version log").performScrollTo().performClick()
        assertEquals("log", event)
        compose.onNodeWithText("Got it").performClick()
        assertEquals("seen", event)
        offer.value = UpdateOffer(release)
        compose.onNodeWithText("Update available").assertIsDisplayed()
        capture("available")
        compose.onNodeWithText("Later").performClick()
        assertEquals("later", event)
        compose.onNodeWithText("Download ·", substring = true).performClick()
        assertEquals("download", event)
        offer.value = UpdateOffer(release, progress = .55f)
        compose.onNodeWithText("Downloading update").assertIsDisplayed()
        compose.onNodeWithText("Install " + release.version).assertDoesNotExist()
        capture("progress")
        offer.value = UpdateOffer(release, failed = true)
        compose.onNodeWithText("Try again", substring = true).assertIsDisplayed()
        offer.value = UpdateOffer(release, ready = true)
        compose.onNodeWithText("Install " + release.version).assertIsDisplayed()
        capture("ready")
    }
}
