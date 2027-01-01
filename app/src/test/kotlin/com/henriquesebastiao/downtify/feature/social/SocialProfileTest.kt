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
        bio = "Late nights, loud guitars and a little soul.", anthem = PreviewData.tracks.first().id, pins = listOf("t1"),
        totals = ProfileTotals(tracks = 456, plays = 2021, seconds = 454200, artists = 77))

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
    fun cropPreviewMatchesExportAndPinsRemainCompatible() {
        val bitmap = android.graphics.Bitmap.createBitmap(900, 300, android.graphics.Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bitmap)
        canvas.drawColor(android.graphics.Color.RED)
        canvas.drawRect(600f, 0f, 900f, 300f, android.graphics.Paint().apply { color = android.graphics.Color.BLUE })
        val photo = PhotoSource(bitmap, 256, 256)
        var exported: Crop? = null
        compose.setContent {
            DowntifyTheme(darkTheme = true) { ProfileCrop(photo, false, {}) { exported = it } }
        }
        val preview = compose.onNodeWithContentDescription("Photo preview")
        preview.performTouchInput { swipeLeft() }
        compose.onNodeWithText("Use photo").performClick()
        val crop = checkNotNull(exported)
        val data = photo.jpeg(crop)
        val result = android.graphics.BitmapFactory.decodeByteArray(data, 0, data.size)
        org.junit.Assert.assertTrue(android.graphics.Color.blue(result.getPixel(128, 128)) > 220)
        assertEquals(listOf("t1"), me.copy(pins = null).pinnedSongs)
        assertEquals(listOf("a", "b", "c"), me.withSongs(listOf("a", "b", "a", "c", "d")).pins)
    }

    @Test
    fun editProfileWithPencilsAndNoColourPicker() {
        var result: SocialProfile? = null
        compose.setContent {
            DowntifyTheme(groove = true) {
                ProfileContent(me, true, PreviewData.tracks, false, "", {}, {},
                    { data, done -> result = data; done() }, {}, {}, {})
            }
        }
        compose.onNodeWithText("Edit profile").performClick()
        compose.onNodeWithContentDescription("Lilac").assertDoesNotExist()
        compose.onNodeWithContentDescription("Edit banner").assertIsDisplayed()
        compose.onNodeWithContentDescription("Edit profile picture").assertIsDisplayed()
        compose.onNodeWithText("Display name").performTextReplacement("Mira")
        compose.onNodeWithText("Save").performClick()
        assertEquals(me.copy(name = "Mira"), result)
    }

    @Test
    fun pinThreeReorderAndRemove() {
        var saved: SocialProfile? = null
        compose.setContent {
            DowntifyTheme(groove = true) {
                ProfileContent(me, true, PreviewData.tracks, false, "", {}, {},
                    { data, done -> saved = data; done() }, {}, {}, {})
            }
        }
        compose.onNodeWithText("Edit profile").performClick()
        for (name in listOf("Afterglow", "Undertow")) {
            compose.onNodeWithText("Pin a song").performScrollTo().performClick()
            compose.onNodeWithText("Low Tide").assertDoesNotExist()
            compose.onNodeWithText(name).performScrollTo().performClick()
        }
        compose.onNodeWithText("Pin a song").assertDoesNotExist()
        compose.onNodeWithContentDescription("Move Afterglow up").performScrollTo().performClick()
        compose.onNodeWithContentDescription("Unpin Undertow").performScrollTo().performClick()
        compose.onNodeWithText("Share listening stats").performScrollTo().performClick()
        compose.onNodeWithText("Save").performClick()
        assertEquals(listOf("t6", "t1"), saved?.pins)
        assertEquals("t6", saved?.anthem)
        assertEquals(true, saved?.shareStats)
    }

    @Test
    fun profileShowsTotalsAndPlaysAvailablePinsInOrder() {
        val profile = me.withSongs(listOf("t1", "t6", "t8"))
        var queue = listOf<String>()
        compose.setContent {
            DowntifyTheme(darkTheme = true) {
                ProfileContent(profile, true, PreviewData.tracks, false, "", {}, {}, { _, _ -> }, {}, {}, {},
                    playPins = { songs, index -> queue = songs.drop(index).map { it.id } })
            }
        }
        compose.onNodeWithText("456").assertIsDisplayed()
        compose.onNodeWithText("126h").assertIsDisplayed()
        compose.onNodeWithText("Play all").performClick()
        assertEquals(profile.pins, queue)
        compose.onNodeWithText("Afterglow").performClick()
        assertEquals(listOf("t6", "t8"), queue)
        compose.onNodeWithText("Listening").performClick()
        compose.onNodeWithText("77 artists", substring = true).assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w320dp-h640dp-mdpi", sdk = [34])
    fun missingSongCanBeRemoved() {
        val profile = me.withSongs(listOf("missing", "t1"))
        compose.setContent {
            DowntifyTheme(darkTheme = false) {
                ProfileContent(profile, true, PreviewData.tracks, false, "", {}, {}, { _, _ -> }, {}, {}, {})
            }
        }
        compose.onNodeWithText("Edit profile").performClick()
        compose.onNodeWithContentDescription("Unpin Song unavailable").performScrollTo().performClick()
        compose.onNodeWithText("Song unavailable").assertDoesNotExist()
    }

    @Test
    fun friendsCanSendButCannotEdit() {
        compose.setContent {
            DowntifyTheme(groove = true) {
                ProfileContent(me, false, PreviewData.tracks, false, "", {}, {}, { _, _ -> }, {}, {}, {})
            }
        }
        compose.onNodeWithText("Edit profile").assertDoesNotExist()
        compose.onNodeWithText("456").assertDoesNotExist()
        compose.onNodeWithContentDescription("Edit banner").assertDoesNotExist()
        compose.onNodeWithText("Send a song").performClick()
        compose.onNodeWithText("Song or artist").assertIsDisplayed()
    }

    @Test
    fun findFriendThenOpenOrShare() {
        val people = listOf(Person(1, "Kai Jones", "friend", "kjones"),
            Person(2, "Lena Park", "friend", "lenap"),
            Person(3, "Sam Reid", "friend", "reid"),
            Person(4, "Theo", "friend", "theo"))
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
