package com.henriquesebastiao.downtify.feature.settings

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.henriquesebastiao.downtify.core.network.AccountDetails
import com.henriquesebastiao.downtify.core.designsystem.theme.DowntifyTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@Config(qualifiers = "w380dp-h830dp-mdpi", sdk = [34])
@RunWith(AndroidJUnit4::class)
class AccountFormTest {
    @get:Rule val compose = createComposeRule()
    private val user = AccountDetails("listener", "Sam", "", "")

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
