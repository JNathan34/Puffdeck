package com.henriquesebastiao.downtify.feature.settings

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ResolveInfo
import android.content.pm.ShortcutManager
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.ColorDrawable
import androidx.core.graphics.drawable.toBitmap
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.mockk.every
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LauncherIconTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test
    fun packagedIconsMatchStudioAndCustomLayersStayIndependent() {
        assertEquals(presets.keys.toList(), iconThemes.values.toList())
        for ((art, name) in iconThemes) {
            val look = presets.getValue(name)
            val image = requireNotNull(context.getDrawable(art.icon)).toBitmap(288, 288)
            assertEquals(name, (look.accent ?: 0x1ed760) or Color.BLACK, image.getPixel(144, 34))
            assertEquals(name, (look.canvas ?: 0) or Color.BLACK, image.getPixel(144, 144))
        }
        val mark = customMark(0xff0000, 0x00ff00, 0x0000ff)
        assertEquals(Color.RED, mark.getPixel(144, 34))
        assertEquals(Color.GREEN, mark.getPixel(68, 144))
        assertEquals(Color.BLUE, mark.getPixel(144, 144))
    }

    @Test
    fun personalPinKeepsCustomNameAndOpensMainActivityAcrossIconChanges() {
        val manager = requireNotNull(context.getSystemService(ShortcutManager::class.java))
        val name = "Moonlight"
        val image = android.graphics.Bitmap.createBitmap(600, 300, android.graphics.Bitmap.Config.ARGB_8888)
        image.eraseColor(Color.BLUE)
        android.graphics.Canvas(image).drawRect(150f, 0f, 450f, 300f, android.graphics.Paint().apply { color = Color.RED })
        val photo = PersonalShortcut.crop(
            com.henriquesebastiao.downtify.feature.social.PhotoSource(image, 384, 384),
            com.henriquesebastiao.downtify.feature.social.Crop())
        assertEquals(288, photo.width)
        val padded = PersonalShortcut.padded(photo, 144)
        assertEquals(216, padded.width)
        assertEquals(Color.RED, padded.getPixel(108, 108))
        assertEquals(Color.RED, padded.getPixel(40, 110))
        val value = PersonalShortcut.Saved(name, LauncherArt.Night, photo)
        assertEquals(PersonalShortcut.Result.Requested, PersonalShortcut.save(context, value))
        assertEquals(name, PersonalShortcut.read(context)?.name)
        assertEquals(Color.RED, PersonalShortcut.read(context)?.photo?.getPixel(100, 100))
        val style = LauncherStyle(LauncherArt.Frost, LauncherName.Sound)
        style.activate(context)
        PersonalShortcut.reassign(context)
        val pin = manager.pinnedShortcuts.single { it.id == PersonalShortcut.ID }
        assertEquals(style.component(context), pin.activity)
        assertEquals(name, pin.shortLabel)
        assertEquals(Color.RED, PersonalShortcut.read(context)?.photo?.getPixel(100, 100))
        assertEquals(com.henriquesebastiao.downtify.MainActivity::class.java.name, pin.intent?.component?.className)
        assertEquals(PersonalShortcut.Result.Updated, PersonalShortcut.save(context, value.copy(name = "After dark", photo = null)))
        assertEquals("After dark", PersonalShortcut.read(context)?.name)
        assertEquals(null, PersonalShortcut.read(context)?.photo)
        assertEquals(1, manager.pinnedShortcuts.size)
    }

    @Test
    fun simplySoundMatchesThePackagedSpotifyGreen() {
        fun render(id: Int) = requireNotNull(context.getDrawable(id)).toBitmap(432, 432)
        val spotify = render(LauncherStyle.Spotify.icon)
        val green = spotify.getPixel(216, 90)
        assertEquals(Color.rgb(30, 215, 96), green)
        val launcher = render(LauncherStyle.SimplySound.icon)
        assertEquals(green, launcher.getPixel(216, 45))
        assertEquals(Color.BLACK, launcher.getPixel(216, 216))
        val splash = render(com.henriquesebastiao.downtify.R.drawable.splash_logo)
        assertEquals(green, splash.getPixel(216, 96))
        val logo = render(com.henriquesebastiao.downtify.core.designsystem.component.DowntifyIcons.Logo)
        assertEquals(green, logo.getPixel(216, 45))
    }

    @Test
    fun packagedDiscIsCentredWithBlackMargins() {
        val icon = requireNotNull(context.getDrawable(LauncherStyle.Spotify.icon)) as AdaptiveIconDrawable
        val image = icon.toBitmap(432, 432)
        val green = (0 until image.width).filter { Color.green(image.getPixel(it, 216)) > 140 }
        assertTrue("Disc width: ${green.last() - green.first() + 1}", green.last() - green.first() + 1 in 337..350)
        assertEquals(431f, (green.first() + green.last()).toFloat(), 3f)
        assertEquals(Color.BLACK, image.getPixel(20, 216))
        assertEquals(Color.BLACK, image.getPixel(411, 216))
        val full = LauncherShortcut.render(icon, 432)
        assertEquals(648, full.width)
        for (x in 20..411) {
            assertEquals(image.getPixel(x, 216), full.getPixel(x + 108, 324))
        }
    }

    @Test
    fun refreshOnlyUpdatesAnExistingPinAndFallsBackWhenSpotifyIsGone() {
        val manager = requireNotNull(context.getSystemService(ShortcutManager::class.java))
        val style = LauncherStyle.Spotify
        style.activate(context)
        assertFalse(LauncherShortcut.refresh(context))
        assertTrue(manager.pinnedShortcuts.isEmpty())
        val seasonal = LauncherShortcut.build(context, style, ColorDrawable(Color.RED), 144)
        assertTrue(manager.requestPinShortcut(seasonal, null))
        assertTrue(LauncherShortcut.refresh(context, fromWorker = true))
        val pin = manager.pinnedShortcuts.single { it.id == LauncherShortcut.ID }
        assertFalse(LauncherShortcut.changed(pin, LauncherShortcut.build(context, style, null, 144)))
        assertEquals(style.component(context), pin.intent?.component)
    }

    @Test
    fun followsActiveLauncherActivityAndKeepsSimplySoundAsTarget() {
        val pm = mockk<PackageManager>()
        val launch = ComponentName("com.spotify.music", "com.spotify.music.Holiday")
        val holiday = AdaptiveIconDrawable(ColorDrawable(Color.BLACK), ColorDrawable(Color.RED))
        val result = ResolveInfo().apply {
            activityInfo = ActivityInfo().apply {
                packageName = launch.packageName
                name = launch.className
            }
        }
        every {
            pm.queryIntentActivities(match<Intent> {
                it.action == Intent.ACTION_MAIN && it.hasCategory(Intent.CATEGORY_LAUNCHER) &&
                    it.`package` == launch.packageName
            }, 0)
        } returns listOf(result)
        every { pm.getActivityIcon(launch) } returns holiday
        assertSame(holiday, LauncherShortcut.source(pm))
        val style = LauncherStyle.Spotify
        style.activate(context)
        val current = LauncherShortcut.build(context, style, LauncherShortcut.source(pm), 144)
        assertEquals(style.component(context), current.intent?.component)
        assertEquals(style.component(context), current.activity)
        assertEquals(LauncherShortcut.ID, current.id)
        assertFalse(LauncherShortcut.changed(current, LauncherShortcut.build(context, style, holiday, 144)))
        val ordinary = AdaptiveIconDrawable(ColorDrawable(Color.BLACK), ColorDrawable(Color.GREEN))
        assertTrue(LauncherShortcut.changed(current, LauncherShortcut.build(context, style, ordinary, 144)))
        assertTrue(LauncherShortcut.changed(current, LauncherShortcut.build(context, style, null, 144)))
        LauncherStyle.SimplySound.activate(context)
        val reverted = LauncherShortcut.build(context, LauncherStyle.current(context), null, 144)
        assertTrue(LauncherShortcut.changed(current, reverted))
        assertEquals(LauncherStyle.SimplySound.component(context), reverted.intent?.component)
    }
}
