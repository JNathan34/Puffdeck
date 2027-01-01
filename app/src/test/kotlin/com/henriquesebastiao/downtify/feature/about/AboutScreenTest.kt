package com.henriquesebastiao.downtify.feature.about

import com.henriquesebastiao.downtify.feature.settings.*
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.performScrollToIndex
import com.henriquesebastiao.downtify.BuildConfig
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.henriquesebastiao.downtify.core.designsystem.theme.DowntifyTheme
import com.henriquesebastiao.downtify.core.model.LicensePart
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@Config(qualifiers = "w411dp-h914dp", sdk = [34])
@RunWith(AndroidJUnit4::class)
class AboutScreenTest {
    @get:Rule
    val compose = createComposeRule()

    // The license screen is a lazy list: what is off screen is not there until scrolled to.
    private fun scrollToText(text: String) = compose.onNode(hasScrollAction()).performScrollToNode(hasText(text))
        .let { compose.onNodeWithText(text) }

    private fun show(actions: AboutActions = AboutActions()) {
        compose.setContent { DowntifyTheme { AboutScreen(versionLabel = "1.4.0 (14)", actions = actions) } }
    }

    @Test
    fun keepsVersionInHeaderWithoutUpdateControls() {
        show()
        compose.onNodeWithText("1.4.0 (14)").assertExists()
        compose.onNodeWithText("Version").assertDoesNotExist()
        compose.onNodeWithText("Version log").assertDoesNotExist()
        compose.onNodeWithText("Check for updates").assertDoesNotExist()
        compose.onNodeWithText("Based on Downtify", substring = true).assertDoesNotExist()
    }

    @Test
    fun logStartsWithThisBuildAndContainsNoEmptyOrDuplicateVersions() {
        assertEquals(BuildConfig.VERSION_NAME, versionLog.first().version)
        assertEquals(versionLog.size, versionLog.distinctBy { it.version }.size)
        for (entry in versionLog) {
            check(entry.headline.isNotBlank())
            check(listOfNotNull(entry.added, entry.improved, entry.fixed).any { it.isNotBlank() })
        }
    }

    @Test
    fun reportingABugOpensTheIssues() {
        var opened = false
        show(AboutActions(onReportBug = { opened = true }))
        compose.onNodeWithText("Report a bug").performClick()
        assertEquals(true, opened)
    }

    @Test
    fun opensInstalledReleaseExpandsOlderFixesAndReturnsToUpdates() {
        compose.setContent { DowntifyTheme { SettingsScreen(SettingsUiState(), SettingsActions()) } }
        compose.onNodeWithText("Updates").performScrollTo().performClick()
        compose.onNodeWithText("Check for updates").assertIsDisplayed()
        compose.onNodeWithText("Version log").performScrollTo().performClick()
        compose.onNodeWithText(BuildConfig.VERSION_NAME).assertIsDisplayed()
        compose.onNodeWithText("Installed").assertIsDisplayed()
        val installed = versionLog.first()
        val note = listOfNotNull(installed.added, installed.improved, installed.fixed).first()
        compose.onNodeWithText(note).assertIsDisplayed()
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(versionLog.indexOfFirst { it.version == "0.10.0" })
        val fixes = compose.onNodeWithText("On the updated Simply Sound Server", substring = true)
        fixes.assertDoesNotExist()
        compose.onNodeWithText("0.10.0").performClick()
        fixes.assertIsDisplayed()
        compose.onNodeWithText("0.10.0").performClick()
        fixes.assertDoesNotExist()
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(versionLog.lastIndex)
        compose.onNodeWithText("0.5.0").assertIsDisplayed().performClick()
        compose.onNodeWithText("Puffdeck introduced", substring = true).performScrollTo().assertIsDisplayed()
        compose.onNodeWithContentDescription("Close").performClick()
        compose.onNodeWithText("Installed").assertDoesNotExist()
        compose.onNodeWithText("Version log").assertIsDisplayed()
    }

    @Test
    fun sourceCodeAndLicenseHaveTheirOwnRows() {
        var source = false
        var license = false
        show(AboutActions(onOpenSource = { source = true }, onOpenLicense = { license = true }))
        compose.onNodeWithText("Source code").performClick()
        compose.onNodeWithText("GNU General Public License v3.0").performClick()
        assertEquals(true to true, source to license)
    }

    @Test
    fun termsOpenInASheetWithTheDisclaimer() {
        show()
        compose.onNodeWithText("Terms and disclaimer").performScrollTo().performClick()
        listOf("What this app is", "Your responsibility", "No affiliation", "No warranty, no liability", "Your data")
            .forEach { compose.onNodeWithText(it).assertExists() }
    }

    @Test
    fun supportOpensASheetWithBothLinks() {
        var coffee = false
        var sponsors = false
        show(AboutActions(onOpenBuyMeACoffee = { coffee = true }, onOpenGithubSponsors = { sponsors = true }))
        compose.onNodeWithText("Support the original developer").performScrollTo().performClick()
        compose.onNodeWithText("Buy Me a Coffee").performClick()
        compose.onNodeWithText("GitHub Sponsors").performClick()
        assertEquals(true to true, coffee to sponsors)
    }

    @Test
    fun theLicenseScreenSummarisesThenShowsTheFullText() {
        compose.setContent {
            DowntifyTheme {
                LicenseScreen(
                    fullText = listOf(
                        LicensePart.Heading("0. Definitions."),
                        LicensePart.Paragraph(
                            "\"This License\" refers to version 3 of the GNU General Public License.",
                        ),
                    ),
                    failed = false,
                    onBack = {},
                )
            }
        }
        compose.onNodeWithText("GNU General Public License v3.0").assertExists()
        listOf(
            "Permissions",
            "Commercial use",
            "Conditions",
            "Disclose source",
            "Limitations",
            "Liability",
            "Full license text",
            "0. Definitions.",
        ).forEach { scrollToText(it).assertExists() }
    }

    @Test
    fun theLicenseScreenSaysWhenTheTextIsMissing() {
        compose.setContent { DowntifyTheme { LicenseScreen(fullText = null, failed = true, onBack = {}) } }
        scrollToText("The license text couldn't be loaded.").assertExists()
    }
}
