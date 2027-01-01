package com.henriquesebastiao.downtify.ui

import androidx.compose.material3.SnackbarHostState
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.henriquesebastiao.downtify.core.designsystem.theme.DowntifyTheme
import com.henriquesebastiao.downtify.core.player.PlayerEvent
import kotlinx.coroutines.flow.MutableSharedFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h800dp-mdpi", sdk = [34])
@RunWith(AndroidJUnit4::class)
class QueueSnackbarHostTest {
    @get:Rule val compose = createComposeRule()
    private val events = MutableSharedFlow<PlayerEvent>(extraBufferCapacity = 1)
    private val undone = mutableListOf<String>()

    private fun show() {
        val host = SnackbarHostState()
        compose.setContent {
            DowntifyTheme(groove = true) {
                QueueSnackbarHost(host, events, { undone.add(it) })
            }
        }
        compose.waitForIdle()
    }

    private fun add(id: String) {
        compose.runOnIdle { assertTrue(events.tryEmit(PlayerEvent.AddedToQueue(id))) }
        compose.mainClock.advanceTimeBy(500)
        compose.onNodeWithText("Added to queue").assertIsDisplayed()
    }

    @Test fun undoOnRightTargetsLatestSwipe() {
        show()
        add("first")
        add("second")
        val undo = compose.onNodeWithText("Undo").assertIsDisplayed()
        val messageBounds = compose.onNodeWithText("Added to queue").fetchSemanticsNode().boundsInRoot
        assertTrue(undo.fetchSemanticsNode().boundsInRoot.left > messageBounds.right)
        System.getenv("SOUND_PREVIEWS")?.let { dir ->
            val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
            java.io.File(dir, "queue-undo.png").outputStream().use {
                bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
            }
        }
        undo.performClick()
        compose.runOnIdle { assertEquals(listOf("second"), undone) }
    }

    @Test fun ignoringTheMessageKeepsTheSong() {
        show()
        add("first")
        compose.mainClock.advanceTimeBy(12_000)
        compose.onNodeWithText("Undo").assertDoesNotExist()
        assertTrue(undone.isEmpty())
    }
}
