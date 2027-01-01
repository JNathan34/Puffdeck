package com.henriquesebastiao.downtify.feature.settings

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.henriquesebastiao.downtify.core.network.AccountDetails
import com.henriquesebastiao.downtify.core.designsystem.theme.DowntifyTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@Config(qualifiers = "w380dp-h830dp-mdpi", sdk = [34])
@RunWith(AndroidJUnit4::class)
class AccountFormTest {
    @get:Rule val compose = createComposeRule()
    private val user = AccountDetails("listener", "Sam", "", "")

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun birthdayAddsSeparatorsAndUsernameStripsPastedPrefix() {
        var submitted = emptyMap<String, String>()
        compose.setContent {
            DowntifyTheme(groove = true, darkTheme = true) {
                Surface {
                    Box(Modifier.padding(16.dp)) {
                        AccountForm(user.copy(email = "sam@example.org"), false, "", "", null) { submitted = it }
                    }
                }
            }
        }
        val date = compose.onNodeWithText("Date of birth (optional)")
        val username = compose.onNodeWithText("Username")
        username.assertTextContains("listener")
        username.performTextReplacement("@sam_w")
        username.assertTextContains("sam_w")
        compose.onNodeWithText("@sam_w").assertDoesNotExist()
        val save = compose.onNodeWithText("Save details")
        date.performTextInput("23")
        date.assertTextContains("23/")
        date.performKeyInput { pressKey(Key.Backspace) }
        date.performTextInput("3")
        save.assertIsNotEnabled()
        date.performTextInput("11")
        date.assertTextContains("23/11/")
        date.performKeyInput { pressKey(Key.Backspace) }
        date.performTextInput("1")
        save.assertIsNotEnabled()
        "1992".forEach { date.performTextInput(it.toString()) }
        date.assertTextContains("23/11/1992")
        date.performTextInput("8")
        date.assertTextContains("23/11/1992")
        compose.waitForIdle()
        System.getenv("SOUND_PREVIEWS")?.let { dir ->
            val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
            java.io.File(dir, "account-details.png").outputStream().use {
                bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
            }
        }
        save.assertIsEnabled().performClick()
        assertEquals(mapOf("birthday" to "1992-11-23", "username" to "sam_w"), submitted)
    }

    @Test fun existingDateCanBeEditedOrClearedWithoutChangingUsername() {
        var submitted = emptyMap<String, String>()
        compose.setContent {
            DowntifyTheme {
                AccountForm(user.copy(birthday = "1996-05-04"), false, "", "", null) { submitted = it }
            }
        }
        val date = compose.onNodeWithText("Date of birth (optional)")
        val save = compose.onNodeWithText("Save details")
        date.assertTextContains("04/05/1996")
        save.assertIsNotEnabled()
        date.performTextReplacement("01012999")
        save.assertIsNotEnabled()
        date.performTextReplacement("29 02 2000")
        save.assertIsEnabled()
        date.performTextClearance()
        save.performClick()
        assertEquals(mapOf("birthday" to ""), submitted)
    }

    @Test fun legacyPromptConfirmsPasswordAndOnlySendsEmail() {
        var submitted = emptyMap<String, String>()
        compose.setContent {
            DowntifyTheme { AccountForm(user, false, "", "", {}) { submitted = it } }
        }
        val add = compose.onNodeWithText("Add email")
        compose.onNodeWithText("Email address").performTextInput("sam@example.com")
        add.assertIsNotEnabled()
        compose.onNodeWithText("Current password").performTextInput("example")
        add.performClick()
        assertEquals(mapOf("email" to "sam@example.com", "password" to "example"), submitted)
    }

    @Test fun editsSendOnlyChangedFieldsAndRejectInvalidDates() {
        var submitted = emptyMap<String, String>()
        compose.setContent {
            DowntifyTheme { AccountForm(user.copy(email="sam@example.org"), false, "", "", null) { submitted = it } }
        }
        val date = compose.onNodeWithText("Date of birth (optional)")
        val save = compose.onNodeWithText("Save details")
        date.performTextInput("31/02/2004")
        save.assertIsNotEnabled()
        date.performTextReplacement("29/02/2004")
        compose.onNodeWithText("Display name").performTextReplacement("New name")
        compose.onNodeWithText("Current password").assertDoesNotExist()
        save.performClick()
        assertEquals(mapOf("birthday" to "2004-02-29", "name" to "New name"), submitted)
    }
}
