package com.henriquesebastiao.downtify.feature.connect

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.autofill.FillableData
import androidx.compose.ui.autofill.createFromText
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.henriquesebastiao.downtify.core.designsystem.theme.DowntifyTheme
import com.henriquesebastiao.downtify.core.model.Capabilities
import com.henriquesebastiao.downtify.core.model.ServerInfo
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h800dp-mdpi")
@RunWith(AndroidJUnit4::class)
class LoginAutofillTest {
    @get:Rule val compose = createComposeRule()

    private fun checkAutofill(dark: Boolean) {
        val info = ServerInfo("demo", "Test Server", "Simply Sound", "3.16.1", 1, true,
            Capabilities(passwordSignIn = true, accountRequests = true))
        compose.setContent {
            var state by remember { mutableStateOf(ConnectUiState(
                step = ConnectStep.SignIn("https://music.example.com", info),
            )) }
            DowntifyTheme(darkTheme = dark, groove = dark) {
                ConnectScreen(
                    state = state, onAddressChange = {}, onPickDiscovered = {}, onConnect = {},
                    onUsernameChange = {}, onEmail = { state = state.copy(email = it) },
                    onPasswordChange = { state = state.copy(password = it) }, onSignIn = {},
                    onBackToAddress = {},
                )
            }
        }
        val fields = compose.onAllNodes(hasSetTextAction())
        fields.assertCountEquals(2)
        fun fieldColour(index: Int): Int {
            val bitmap = fields[index].captureToImage().asAndroidBitmap()
            return bitmap.getPixel(bitmap.width * 3 / 4, bitmap.height / 2)
        }
        val original = listOf(fieldColour(0), fieldColour(1))
        compose.onNodeWithText("Log in").assertIsNotEnabled()
        listOf("lee@example.com", "samplepass").forEachIndexed { index, text ->
            fields[index].performSemanticsAction(SemanticsActions.OnFillData) {
                it(requireNotNull(FillableData.createFromText(text)))
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("Log in").assertIsEnabled()
        compose.onNodeWithText("\u2022".repeat(10)).assertIsDisplayed()
        assertEquals(original, listOf(fieldColour(0), fieldColour(1)))
    }

    @Test fun autofillPreservesDarkFields() = checkAutofill(true)

    @Test @Config(qualifiers = "w320dp-h568dp-mdpi")
    fun autofillPreservesLightFields() = checkAutofill(false)
}
