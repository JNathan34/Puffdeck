package com.henriquesebastiao.downtify.feature.social

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.henriquesebastiao.downtify.core.designsystem.component.PageHeader
import com.henriquesebastiao.downtify.core.designsystem.theme.DowntifyTheme
import com.henriquesebastiao.downtify.core.network.*
import com.henriquesebastiao.downtify.ui.common.PreviewData
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@OptIn(ExperimentalMaterial3Api::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h800dp-mdpi", sdk = [34])
@RunWith(AndroidJUnit4::class)
class SocialProfileTest {
    @get:Rule val compose = createComposeRule()
    private val me = SocialProfile(name = "Mira Lane", handle = "miralane", friends = 4,
        bio = "Late nights, loud guitars and a little soul.", anthem = PreviewData.tracks.first().id)

    @Test
    fun photoAndBannerUseBoundedCentreCrops() {
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val source = java.io.File.createTempFile("picture", ".png", context.cacheDir)
        try {
            val original = android.graphics.Bitmap.createBitmap(2400, 900, android.graphics.Bitmap.Config.ARGB_8888)
            val canvas = android.graphics.Canvas(original)
            canvas.drawColor(android.graphics.Color.RED)
            canvas.drawRect(740f, 0f, 1660f, 900f, android.graphics.Paint().apply { color = android.graphics.Color.BLUE })
            source.outputStream().use { original.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
            for (banner in listOf(true, false)) {
                val encoded = profilePhoto(context.contentResolver, android.net.Uri.fromFile(source), banner)
                val bytes = android.util.Base64.decode(encoded, android.util.Base64.DEFAULT)
                val bitmap = android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                assertEquals(if (banner) 1080 else 256, bitmap.width)
                assertEquals(if (banner) 432 else 256, bitmap.height)
                val pixel = bitmap.getPixel(8, 20)
                assertEquals(banner, android.graphics.Color.red(pixel) > android.graphics.Color.blue(pixel))
            }
        } finally {
            source.delete()
        }
    }

    @Test
    fun changeAccentAndName() {
        var result: SocialProfile? = null
        compose.setContent {
            DowntifyTheme(groove = true) {
                ProfileContent(me, true, PreviewData.tracks, false, "", {}, {},
                    { data, done -> result = data; done() }, {}, {}, {})
            }
        }
        compose.onNodeWithText("Edit profile").performClick()
        compose.onNodeWithContentDescription("Lilac").performClick()
        compose.onNodeWithText("Display name").performTextReplacement("Mira")
        compose.onNodeWithText("Save").performClick()
        assertEquals(me.copy(name = "Mira", accent = 2), result)
    }

    @Test
    fun friendsCanSendButCannotEdit() {
        compose.setContent {
            DowntifyTheme(groove = true) {
                ProfileContent(me, false, PreviewData.tracks, false, "", {}, {}, { _, _ -> }, {}, {}, {})
            }
        }
        compose.onNodeWithText("Edit profile").assertDoesNotExist()
        compose.onNodeWithText("Send a song").performClick()
        compose.onNodeWithText("Song or artist").assertIsDisplayed()
    }

    @Test
    fun findFriendThenOpenOrShare() {
        val people = listOf(Person(1, "Kai Jones", "friend", "kjones", accent = 2),
            Person(2, "Lena Park", "friend", "lenap", accent = 3),
            Person(3, "Sam Reid", "friend", "reid", accent = 1),
            Person(4, "Theo", "friend", "theo", accent = 5))
        var opened = 0
        var sent = 0
        compose.setContent {
            var filter by remember { mutableStateOf("") }
            DowntifyTheme(groove = true) {
                Surface(Modifier.fillMaxSize()) {
                    Column {
                        PageHeader("Friends", onBack = {}, backLabel = "Back")
                        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            item { FriendsHeader(me, SocialState(people = people), false, {}) {} }
                            friendList(people, filter, { filter = it }, false, { opened = it }, { sent = it }, { _, _ -> })
                        }
                    }
                }
            }
        }
        compose.onNodeWithText("Find a friend").performTextInput("@lenap")
        compose.onNodeWithText("Kai Jones").assertDoesNotExist()
        compose.onNodeWithText("Lena Park").performClick()
        compose.onNodeWithContentDescription("Send a song to Lena Park").performClick()
        assertEquals(2, opened)
        assertEquals(2, sent)
    }
}
