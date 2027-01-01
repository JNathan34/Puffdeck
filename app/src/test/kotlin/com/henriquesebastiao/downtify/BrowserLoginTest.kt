package com.henriquesebastiao.downtify

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.henriquesebastiao.downtify.core.designsystem.theme.DowntifyTheme
import com.henriquesebastiao.downtify.core.network.dto.BrowserLoginReply
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w320dp-h640dp-mdpi", sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BrowserLoginTest {
    @get:Rule val compose = createComposeRule()

    @Test fun linkOnlyExtractsTheRequest() {
        val id = "A".repeat(43)
        val context = ApplicationProvider.getApplicationContext<Context>()
        for (link in listOf("https://spotify.plexpoint.uk/sign-in/phone.html#$id", "simplysound://sign-in/$id")) {
            assertEquals(id, browserScanId(link))
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(link)).setPackage(context.packageName)
            assertEquals(MainActivity::class.java.name, context.packageManager.queryIntentActivities(intent, 0).single().activityInfo.name)
            assertNull(browserScanId("$link?approve=true"))
        }
        assertNull(browserScanId("https://other.example/sign-in/phone.html#$id"))
        assertNull(browserScanId("simplysound://sign-in/too-short"))
    }

    @Test fun previewRequiresExplicitApproval() {
        var decision: Boolean? = null
        compose.setContent {
            DowntifyTheme(groove = true) {
                BrowserLoginCard(BrowserLoginReply("Chrome on Windows", "GB", "Europe/London", "0234", 90),
                    "Mira", null, false, { decision = it }, {})
            }
        }
        compose.onNodeWithText("0234").assertIsDisplayed()
        compose.onNodeWithText("Account · @Mira").assertIsDisplayed()
        compose.onNodeWithText("Chrome on Windows").assertIsDisplayed()
        compose.onNodeWithText("Deny").assertIsDisplayed()
        assertNull(decision)
        System.getenv("SOUND_PREVIEWS")?.let { dir ->
            val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
            java.io.File(dir, "approval.png").outputStream().use {
                bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
            }
        }
        compose.onNodeWithText("Approve login").performClick()
        assertEquals(true, decision)
        compose.onNodeWithText("Deny").performClick()
        assertEquals(false, decision)
    }
}
