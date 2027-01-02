package com.henriquesebastiao.downtify.feature.dj

import android.Manifest
import android.os.Bundle
import android.speech.RecognizerIntent
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowSpeechRecognizer
import android.speech.SpeechRecognizer
import com.henriquesebastiao.downtify.core.player.PlayerState
import com.henriquesebastiao.downtify.core.player.PlayingStream
import com.henriquesebastiao.downtify.feature.player.rememberPlayerExpansion
import org.junit.Assert.assertTrue
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.henriquesebastiao.downtify.core.designsystem.theme.DowntifyTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w384dp-h832dp-mdpi", sdk = [34])
@RunWith(AndroidJUnit4::class)
class DjVoiceTest {
    @get:Rule val compose = createComposeRule()


    private fun speech(words: String) = Bundle().apply {
        putStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION, arrayListOf(words))
    }

    private fun capture(name: String) {
        System.getenv("SOUND_PREVIEWS")?.let { dir ->
            val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
            java.io.File(dir, "dj-$name.png").outputStream().use {
                bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
            }
        }
    }

    @Test fun composerKeepsItsTargetsStillWhileTypingSendingAndDictating() {
        var sent = ""
        lateinit var voice: DjVoice
        val chat = mutableStateOf(DjState(linked = true))
        compose.setContent {
            DowntifyTheme(darkTheme = true) {
                DjContent(chat.value, {}, {}, {}, { sent = it }, {}, {},
                    createVoice = { DjVoice(it).also { v -> voice = v } })
            }
        }
        fun centre(label: String) = compose.onNodeWithContentDescription(label).fetchSemanticsNode().boundsInRoot.center
        val field = compose.onNode(hasSetTextAction())
        val micCentre = centre("Voice typing")
        val sendCentre = centre("Send")
        val send = compose.onNodeWithContentDescription("Send")
        val width = field.fetchSemanticsNode().boundsInRoot.width
        fun checkPosition() {
            assertEquals(micCentre, centre("Voice typing"))
            assertEquals(sendCentre, centre("Send"))
            assertEquals(width, field.fetchSemanticsNode().boundsInRoot.width)
        }
        field.performClick()
        send.assertIsNotEnabled()
        capture("idle")
        compose.mainClock.autoAdvance = false
        fun frame() = send.captureToImage().asAndroidBitmap()
        val idle = frame()
        field.performTextInput("A")
        compose.mainClock.advanceTimeBy(80)
        checkPosition()
        val halfway = frame()
        capture("halfway")
        compose.mainClock.advanceTimeBy(200)
        val ready = frame()
        assertTrue(!idle.sameAs(halfway) && !halfway.sameAs(ready))
        checkPosition()
        capture("ready-send")
        repeat(3) {
            field.performTextClearance()
            compose.mainClock.advanceTimeBy(48)
            checkPosition()
            field.performTextInput("Mix")
            compose.mainClock.advanceTimeBy(48)
            checkPosition()
        }
        field.performTextReplacement("First line\nSecond line\nThird line")
        compose.mainClock.advanceTimeBy(80)
        checkPosition()
        compose.mainClock.advanceTimeBy(250)
        checkPosition()
        field.performTextReplacement("Mix")
        compose.mainClock.advanceTimeBy(250)
        checkPosition()
        compose.mainClock.autoAdvance = true
        field.assertIsFocused()
        compose.runOnIdle { voice.begin().onReadyForSpeech(null) }
        assertEquals(micCentre, centre("Stop voice typing"))
        assertEquals(sendCentre, centre("Cancel voice typing"))
        compose.onNodeWithContentDescription("Cancel voice typing").performClick()
        checkPosition()
        field.assertTextEquals("Mix")
        send.performClick()
        assertEquals("Mix", sent)
        send.assertIsNotEnabled()
        checkPosition()
        compose.runOnIdle {
            chat.value = chat.value.copy(attachments = listOf(
                com.henriquesebastiao.downtify.ui.common.PreviewData.tracks.first().card()))
        }
        send.assertIsEnabled()
        checkPosition()
        compose.runOnIdle { chat.value = chat.value.copy(attachments = emptyList()) }
        send.assertIsNotEnabled()
        checkPosition()
    }

    @Test fun dictateIntoAnEditableDraftWithPlayerAboveComposer() {
        var sent = ""
        var toggles = 0
        lateinit var voice: DjVoice
        val playing = mutableStateOf(false)
        val keyboard = mutableStateOf(0)
        val chat = DjState(linked = true, djName = "Nova", lines = List(10) {
            when (it) {
                7 -> Line("Want to try another mix?")
                8 -> Line("Yes, something different this time.", true)
                9 -> Line("What are you in the mood for?")
                else -> Line("Earlier message $it", it % 2 == 0)
            }
        } + listOf(
            Line("Help me find something for the drive home", true),
            Line("How long is the drive?"),
            Line("About forty minutes. I want to wind down.", true),
            Line("How about a mellow acoustic mix? I can start with a few familiar songs and mix in some new voices."),
            Line("Sounds good. Keep it mostly acoustic.", true),
            Line("Do you want to include favourites?"),
        ))
        compose.setContent {
            DowntifyTheme(darkTheme = true) {
                Box(Modifier.fillMaxSize().padding(bottom = keyboard.value.dp)) {
                    DjContent(chat, {}, {}, {}, { sent = it }, {}, {}, createVoice = {
                        DjVoice(it).also { v -> voice = v }
                    }, playerBar = {
                        if (playing.value) DjPlaybackBar(
                            PlayerState(stream = PlayingStream("id", "Daybreak", "Sunday Harbour", "", "{}"), isPlaying = true),
                            rememberPlayerExpansion(), {}, { toggles++ }, {})
                    })
                }
            }
        }
        val last = compose.onNodeWithText("Do you want to include favourites?")
        last.assertIsDisplayed()
        playing.value = true
        val player = compose.onNodeWithText("Daybreak")
        val field = compose.onNode(hasSetTextAction())
        fun checkStack() {
            last.assertIsDisplayed()
            val card = player.getBoundsInRoot()
            assertTrue(last.getBoundsInRoot().bottom <= card.top)
            assertTrue("player $card field " + field.getBoundsInRoot(), card.bottom <= field.getBoundsInRoot().top)
        }
        checkStack()
        compose.onNodeWithContentDescription("Pause").performClick()
        assertEquals(1, toggles)
        keyboard.value = 350
        field.performTextInput("Include")
        checkStack()
        keyboard.value = 0
        val listener = compose.runOnIdle {
            voice.begin().apply {
                onReadyForSpeech(null)
                onRmsChanged(9f)
                onPartialResults(speech("some of my favourites"))
            }
        }
        compose.onNodeWithText("some of my favourites").assertIsDisplayed()
        capture("listening")
        compose.onNodeWithContentDescription("Stop voice typing").performClick()
        compose.mainClock.autoAdvance = false
        compose.runOnIdle {
            assertEquals(VoicePhase.Finishing, voice.phase)
            listener.onResults(speech("some of my favourites too"))
            listener.onResults(speech("duplicate"))
        }
        compose.mainClock.advanceTimeBy(32)
        compose.onNodeWithText("Listening…").assertDoesNotExist()
        compose.mainClock.autoAdvance = true
        field.assertTextEquals("Include some of my favourites too")
        capture("voice-draft")
        assertEquals("", sent)
        compose.onNodeWithContentDescription("Send").performClick()
        assertEquals("Include some of my favourites too", sent)
    }

    @Test fun microphoneStartsOnTapAndReleasesTheServiceWhenPlayerOpens() {
        val app = shadowOf(RuntimeEnvironment.getApplication())
        app.grantPermissions(Manifest.permission.RECORD_AUDIO)
        ShadowSpeechRecognizer.setIsOnDeviceRecognitionAvailable(true)
        val visible = mutableStateOf(true)
        val state = DjState(linked = true)
        compose.setContent {
            DowntifyTheme(darkTheme = true) {
                DjContent(state, {}, {}, {}, {}, {}, {}, voiceAllowed = visible.value)
            }
        }
        assertEquals(null, ShadowSpeechRecognizer.getLatestSpeechRecognizer())
        compose.onNodeWithContentDescription("Voice typing").performClick()
        compose.onNodeWithContentDescription("Stop voice typing").assertIsDisplayed()
        val service = shadowOf(ShadowSpeechRecognizer.getLatestSpeechRecognizer())
        assertTrue(service.lastRecognizerIntent.getBooleanExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false))
        compose.runOnIdle {
            service.triggerOnReadyForSpeech(Bundle())
            service.triggerOnPartialResults(speech("Just a test"))
        }
        compose.onNodeWithText("Just a test").assertIsDisplayed()
        visible.value = false
        compose.onNodeWithContentDescription("Stop voice typing").assertDoesNotExist()
        assertTrue(service.isDestroyed)
        compose.onNodeWithContentDescription("Send").assertIsNotEnabled()
        app.denyPermissions(Manifest.permission.RECORD_AUDIO)
    }

    @Test fun leavingChatOrCancellingRejectsLateResults() {
        val chat = mutableStateOf(DjState(linked = true))
        lateinit var voice: DjVoice
        compose.setContent {
            DowntifyTheme(darkTheme = true) {
                DjContent(chat.value, {}, {}, {}, {}, {}, {},
                    createVoice = { DjVoice(it).also { v -> voice = v } })
            }
        }
        val stale = compose.runOnIdle { voice.begin() }
        compose.onNodeWithContentDescription("Cancel voice typing").performClick()
        val old = compose.runOnIdle {
            val listener = voice.begin()
            stale.onResults(speech("stale"))
            assertTrue(voice.active)
            listener
        }
        chat.value = DjState(linked = true)
        compose.runOnIdle {
            old.onResults(speech("old chat"))
            voice.begin().onError(SpeechRecognizer.ERROR_NO_MATCH)
        }
        compose.onNodeWithText("Didn’t catch that.", substring = true).assertIsDisplayed()
        compose.onNodeWithContentDescription("Send").assertIsNotEnabled()
        compose.onNodeWithContentDescription("Voice typing").assertIsEnabled()
    }

    @Test fun inlineNameEditorValidatesAndNormalises() {
        var action = ""
        val state = DjState(linked = true, djName = "AI DJ")
        compose.setContent {
            DowntifyTheme(groove = true, darkTheme = true) {
                DjSettings(state, { action = it }, {})
            }
        }
        compose.onNodeWithText("DJ name").performClick()
        compose.onNode(hasSetTextAction()).performTextReplacement("  ")
        compose.onNodeWithText("Save").assertIsNotEnabled()
        compose.onNodeWithText("Use default").performClick()
        compose.onNode(hasSetTextAction()).assertTextContains("AI DJ")
        compose.onNodeWithText("Cancel").performClick()
        assertEquals("", action)
        compose.onNodeWithText("DJ name").performClick()
        compose.onNode(hasSetTextAction()).performTextReplacement("  DJ  Nova  ")
        compose.onNodeWithText("Save").performClick()
        assertEquals("name:DJ Nova", action)
    }
}
