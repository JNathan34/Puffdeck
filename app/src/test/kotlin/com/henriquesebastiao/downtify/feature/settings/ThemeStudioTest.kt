package com.henriquesebastiao.downtify.feature.settings

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.henriquesebastiao.downtify.core.data.settings.*
import com.henriquesebastiao.downtify.core.designsystem.theme.DowntifyDarkColors
import com.henriquesebastiao.downtify.core.designsystem.theme.DowntifyLightColors
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h800dp-mdpi", sdk = [34])
class ThemeStudioTest {
    @get:Rule val compose = createComposeRule()
    private var result: LookBook? = null

    private fun open(settings: UserSettings = UserSettings(theme = ThemeMode.Dark)) {
        compose.setContent {
            SoundTheme(settings) {
                SettingsScreen(SettingsUiState(settings = settings), SettingsActions(onLooks = { result = it }))
            }
        }
        tap("Appearance")
        tap("Theme studio")
    }

    private fun tap(label: String) = compose.onNodeWithText(label).performClick()

    private fun preview(name: String) {
        val dir = System.getenv("SOUND_PREVIEWS") ?: return
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        java.io.File(dir, "$name.png").outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun privatePhotoRequiresExplicitOptInAndSuccessfulUpload() {
        val images = io.mockk.mockk<ThemeImages>()
        val name = "fa3134e9-0d96-4a76-92ed-455a729b70a1.gif"
        val look = Look(backdrop = Backdrop.Photo, photo = name)
        val settings = UserSettings(theme = ThemeMode.Dark, looks = LookBook(look))
        io.mockk.coEvery { images.upload(setOf(name)) } throws java.io.IOException()
        compose.setContent {
            SoundTheme(settings) {
                androidx.compose.runtime.CompositionLocalProvider(LocalThemeImages provides images) {
                    ThemeStudio(settings, { result = it }, {})
                }
            }
        }
        tap("Background")
        compose.onNodeWithContentDescription("Sync this image").performScrollTo().assertIsOff().performClick()
        compose.onNodeWithContentDescription("Sync this image").assertIsOn()
        tap("Apply")
        compose.onNodeWithText("Couldn’t sync your image").assertIsDisplayed()
        assertNull(result)
        tap("OK")
        io.mockk.coEvery { images.upload(setOf(name)) } returns Unit
        tap("Apply")
        compose.waitForIdle()
        assertEquals(setOf(name), result?.syncedPhotos)
        assertFalse(look.shareCode().contains(name))
    }

    @Test
    fun studioSharesTheSelectedLookThroughTheSongMenu() {
        var sent: com.henriquesebastiao.downtify.feature.share.MusicShare? = null
        val settings = UserSettings(theme = ThemeMode.Dark)
        compose.setContent {
            SoundTheme(settings) {
                androidx.compose.runtime.CompositionLocalProvider(
                    com.henriquesebastiao.downtify.feature.share.LocalShare provides { sent = it },
                ) { ThemeStudio(settings, {}, {}) }
            }
        }
        tap("Sunset")
        compose.onNodeWithText("Espresso").assertIsDisplayed()
        compose.onNodeWithText("Sabrina Carpenter").assertIsDisplayed()
        compose.onNodeWithText("Share look").performScrollTo()
        preview("studio")
        tap("Share look")
        assertEquals("Sunset", sent?.title)
        assertEquals(Backdrop.Waves, Look.parseCode(checkNotNull(sent).text(""))?.backdrop)
        tap("Background")
        preview("background")
    }

    @Test
    fun appScaleOnlyResizesOnceInNestedPreviews() {
        val settings = UserSettings(theme = ThemeMode.Dark, appScale = 75)
        compose.setContent {
            val density = androidx.compose.ui.platform.LocalDensity.current
            SoundTheme(settings) {
                SoundTheme(settings) {
                    val preview = androidx.compose.ui.platform.LocalDensity.current
                    assertEquals(density.density * .75f, preview.density, .001f)
                    assertEquals(density.fontScale, preview.fontScale, .001f)
                }
                SettingsScreen(SettingsUiState(settings = settings), SettingsActions())
            }
        }
        tap("Appearance")
        preview("appearance75")
    }

    @Test
    fun largeSettingsKeepUpdateControlsReachable() {
        val settings = UserSettings(theme = ThemeMode.Dark, appScale = 125)
        compose.setContent {
            SoundTheme(settings) { SettingsScreen(SettingsUiState(settings = settings), SettingsActions()) }
        }
        compose.onNodeWithText("Sign out").assertDoesNotExist()
        compose.onNodeWithText("Updates").performScrollTo().performClick()
        compose.onNodeWithText("Check for updates").assertIsDisplayed()
        preview("updates125")
    }

    @Test
    fun notificationLayoutFitsSmallPhones() {
        compose.setContent {
            SoundTheme(UserSettings(theme = ThemeMode.Dark)) { NotificationControlsSheet(NotificationControls(), {}, {}) }
        }
        compose.onNodeWithText("Save").performScrollTo().assertIsDisplayed()
        val dir = System.getenv("SOUND_PREVIEWS") ?: return
        fun capture(name: String) {
            val bitmap = compose.runOnIdle {
                val view = checkNotNull(org.robolectric.shadows.ShadowDialog.getLatestDialog().window).decorView
                android.graphics.Bitmap.createBitmap(view.width, view.height, android.graphics.Bitmap.Config.ARGB_8888)
                    .also { view.draw(android.graphics.Canvas(it)) }
            }
            java.io.File(dir, "$name.png").outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        }
        capture("notification")
        compose.onNodeWithText("3 buttons").performScrollTo().performClick()
        capture("notification3")
    }

    @Test
    fun settingsOnSmallPhone() {
        val settings = UserSettings(theme = ThemeMode.Dark)
        compose.setContent {
            SoundTheme(settings) {
                SettingsScreen(SettingsUiState(settings = settings, username = "nathan", serverName = "Home",
                    address = "music.example.org", version = "3.16.1"), SettingsActions())
            }
        }
        preview("settings")
        tap("Server")
        compose.onNodeWithText("Sign out").assertDoesNotExist()
        preview("server")
    }

    @Test
    fun animatedWallpaperRetainsBothFramesAndAStillPoster() = kotlinx.coroutines.runBlocking {
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val source = java.io.File.createTempFile("animated", ".bin", context.cacheDir)
        // Two 8 by 8 frames, red and blue.
        val bytes = java.util.Base64.getDecoder().decode(
            "R0lGODlhCAAIAIEAAP8AAAAAAAAAAAAAACH/C05FVFNDQVBFMi4wAwEAAAAh+QQACgAAACwAAAAACAAIAAAIDwABCBxIsKDBgwgTKkwYEAAh+QQBCgABACwAAAAACAAIAIEAAP8AAAAAAAAAAAAIDwABCBxIsKDBgwgTKkwYEAA7"
        )
        source.writeBytes(bytes)
        val name = saveWallpaper(context, android.net.Uri.fromFile(source))
        source.delete()
        val file = java.io.File(context.noBackupFilesDir, "wallpapers/$name")
        val poster = java.io.File(file.parentFile, file.nameWithoutExtension + ".jpg")
        val look = Look(backdrop = Backdrop.Photo, photo = name)
        assertTrue(look.safe().animatedImage)
        assertFalse(look.shareCode().contains(name))
        assertArrayEquals(bytes, file.readBytes())
        assertNotNull(android.graphics.BitmapFactory.decodeFile(poster.path))
        listOf(file, poster).forEach { it.setLastModified(1000L) }
        cleanWallpapers(context, setOf(name))
        assertTrue(file.exists() && poster.exists())
        cleanWallpapers(context, emptySet())
        assertFalse(file.exists() || poster.exists())
    }

    @Test
    fun previewAndSaveCustomLook() {
        open()
        tap("Borealis")
        tap("Colours")
        compose.onNode(hasSetTextAction()).performTextReplacement("FF8855")
        tap("Background")
        tap("Waves")
        tap("Style")
        tap("Save look")
        compose.onNode(hasSetTextAction()).performTextInput("Dusk")
        tap("Save")
        assertNull(result)
        tap("Apply")
        val book = checkNotNull(result)
        assertEquals(0xff8855, book.active.accent)
        assertEquals(Backdrop.Waves, book.active.backdrop)
        assertEquals(book.active, book.saved["Dusk"])
    }

    @Test
    @Config(qualifiers = "w320dp-h600dp-mdpi", sdk = [34])
    fun resetPreservesSavedLooksOnSmallPhones() {
        val look = Look(canvas = 0xFFFDF3, accent = 0x782313, textSize = 120, backdrop = Backdrop.Gradient)
        val book = LookBook(look, mapOf("Warm" to look))
        open(UserSettings(looks = book))
        tap("Reset")
        compose.onNodeWithText("Apply").assertIsDisplayed().performClick()
        assertEquals(book.copy(active = Look()), result)
    }

    @Test
    fun themedHomeShowsContent() {
        val albums = com.henriquesebastiao.downtify.ui.common.PreviewData.albums
        val state = com.henriquesebastiao.downtify.feature.home.HomeUiState(
            loading = false, serverName = "preview",
            jumpBackIn = albums.map { com.henriquesebastiao.downtify.core.model.RecentContext(
                com.henriquesebastiao.downtify.core.model.PlaybackContextType.Album, it.id, it.title, null, 0) },
            recentlyAdded = albums, showDiscover = true,
        )
        val active = Look(0x53F4BE, 0x9474FA, 0x061819, 0x133033, Backdrop.Aurora, coverColors = false)
        compose.setContent {
            SoundTheme(UserSettings(looks = LookBook(active))) {
                com.henriquesebastiao.downtify.feature.home.HomeScreen(
                    state = state, onOpenRecent = {}, onOpenAlbum = {}, onSeeAll = {}, onRefresh = {},
                    onOpenSimilar = {}, onOpenDiscover = {}, onOpenMenu = {},
                )
            }
        }
        compose.onNodeWithText("Recently added").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w1024dp-h720dp-mdpi", sdk = [34])
    fun previewDoesNotApplyOnBack() {
        open()
        tap("Sunset")
        compose.onNodeWithContentDescription("Back").performClick()
        tap("Discard")
        compose.onNodeWithText("Theme studio").assertExists()
        assertNull(result)
    }

    @Test
    fun motionAdvancesAndZeroSpeedStaysStill() {
        compose.mainClock.autoAdvance = false
        var speed by androidx.compose.runtime.mutableIntStateOf(100)
        compose.setContent {
            SoundTheme(UserSettings(theme = ThemeMode.Dark)) {
                SoundBackdrop(Look(backdrop = Backdrop.Waves, speed = speed), androidx.compose.ui.Modifier.fillMaxSize())
            }
        }
        fun frame(): android.graphics.Bitmap {
            compose.mainClock.advanceTimeBy(2000)
            return compose.onRoot().captureToImage().asAndroidBitmap()
        }
        val start = frame()
        assertFalse(start.sameAs(frame()))
        speed = 0
        val still = frame()
        assertTrue(still.sameAs(frame()))
    }

    @Test
    fun themeImportIsPreviewedBeforeApplying() {
        open()
        compose.onNodeWithText("Import code").performScrollTo().performClick()
        val field = compose.onNode(hasSetTextAction())
        field.performTextReplacement("broken")
        compose.onNodeWithText("Use look").assertIsNotEnabled()
        val look = Look(accent = 0x5588ee, backdrop = Backdrop.Stars)
        field.performTextReplacement(look.shareCode())
        tap("Use look")
        assertNull(result)
        tap("Apply")
        assertEquals(look, result?.active)
    }

    @Test
    fun pickedWallpaperIsCopiedWithoutDependingOnTheOriginal() {
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val source = java.io.File.createTempFile("wallpaper", ".png", context.cacheDir)
        val image = android.graphics.Bitmap.createBitmap(2560, 1440, android.graphics.Bitmap.Config.ARGB_8888)
        image.eraseColor(android.graphics.Color.MAGENTA)
        source.outputStream().use { image.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        image.recycle()
        var stored by androidx.compose.runtime.mutableStateOf<String?>(null)
        compose.setContent {
            androidx.compose.runtime.LaunchedEffect(Unit) {
                stored = saveWallpaper(context, android.net.Uri.fromFile(source))
            }
        }
        compose.waitUntil(timeoutMillis = 15000) { stored != null }
        source.delete()
        val photo = java.io.File(context.noBackupFilesDir, "wallpapers/" + checkNotNull(stored))
        val bitmap = checkNotNull(android.graphics.BitmapFactory.decodeFile(photo.path))
        assertTrue(bitmap.width in 1..1600 && bitmap.height in 1..1600)
        bitmap.recycle()
        photo.delete()
    }

    @Test
    fun highContrastEvenForMatchingAccentAndSurface() {
        for (rgb in listOf(0, 0xffffff, 0x777777, 0x880000, 0xaabbcc, 0xff22cc)) {
            val item = Look(canvas = rgb, cards = rgb, accent = rgb)
            val dark = UserSettings(looks = LookBook(item)).isDark(false)
            val colors = studioColors(if (dark) DowntifyDarkColors else DowntifyLightColors, item, dark)
            fun ratio(a: Float, b: Float) = (maxOf(a, b) + .05f) / (minOf(a, b) + .05f)
            for (bg in listOf(colors.background, colors.surfaceContainerHighest)) {
                for (fg in listOf(colors.onSurface, colors.primary, colors.onSurfaceVariant)) {
                    assertTrue(ratio(fg.luminance(), bg.luminance()) >= 4.5f)
                }
            }
            assertTrue(ratio(colors.onPrimary.luminance(), colors.primary.luminance()) >= 4.5f)
        }
    }
}
