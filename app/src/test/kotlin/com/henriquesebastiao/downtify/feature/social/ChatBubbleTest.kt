package com.henriquesebastiao.downtify.feature.social

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.henriquesebastiao.downtify.core.designsystem.theme.DowntifyTheme
import com.henriquesebastiao.downtify.core.network.ChatMessage
import com.henriquesebastiao.downtify.core.network.PuffdeckApi
import io.mockk.mockk
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h720dp-mdpi", sdk = [34])
@RunWith(AndroidJUnit4::class)
class ChatBubbleTest {
    @get:Rule val compose = createComposeRule()
    private val api = mockk<PuffdeckApi>()

    @Test fun darkConversation() = conversation(true)
    @Test fun lightConversation() = conversation(false)

    private fun conversation(dark: Boolean) {
        val now = System.currentTimeMillis()
        val samples = listOf(
            ChatMessage(1, false, "text", "My fingers have fallen off", now),
            ChatMessage(2, false, "text", "It's so cold", now),
            ChatMessage(3, true, "text", "Welcome to the club", now, "seen"),
            ChatMessage(4, true, "text", "Hey", now, "delivered"),
            ChatMessage(5, false, "text", "Can you send me the playlist from last night?", now),
            ChatMessage(6, true, "text", "Sure, one second.\nHere you go", now, "sent"),
            ChatMessage(7, true, "song", "missing", now, "seen"),
            ChatMessage(8, true, "text", "https://example.org/" + "abcdef".repeat(10), now, "seen"),
        )
        compose.setContent {
            DowntifyTheme(darkTheme = dark) {
                Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    samples.forEachIndexed { i, message ->
                        Bubble(message, api, null, {}, {}, {}, first = message.mine != samples.getOrNull(i - 1)?.mine)
                    }
                }
            }
        }
        compose.waitForIdle()
        System.getenv("SOUND_PREVIEWS")?.let { dir ->
            val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
            java.io.File(dir, "chat-$dark.png").outputStream().use {
                bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
            }
        }
        val short = compose.onNodeWithText("Hey", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val receipt = compose.onNodeWithContentDescription("Delivered", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertTrue("Receipt belongs beside the text", receipt.left > short.right && receipt.center.y in short.top..short.bottom)
        val multi = compose.onNodeWithText(samples[5].body, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val sent = compose.onNodeWithContentDescription("Sent", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertTrue("Receipt fits on last line", sent.center.y in multi.center.y..multi.bottom)
        compose.onAllNodesWithContentDescription("Seen").assertCountEquals(3)
    }

    @Test fun largeFontMovesReceiptBelowAFullLine() {
        val body = "Can you send"
        compose.setContent {
            DowntifyTheme(darkTheme = true) {
                CompositionLocalProvider(LocalDensity provides Density(1f, 1.5f)) {
                    Box(Modifier.width(224.dp)) {
                        Bubble(ChatMessage(1, true, "text", body, 0, "seen"), api, null, {}, {}, {})
                    }
                }
            }
        }
        val text = compose.onNodeWithText(body, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val ticks = compose.onNodeWithContentDescription("Seen", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertTrue("No overlap at large font settings", ticks.top >= text.bottom)
        assertTrue(ticks.right <= 224f)
    }
}
