package com.henriquesebastiao.downtify.widget

import android.appwidget.AppWidgetManager
import com.henriquesebastiao.downtify.core.model.Track
import com.henriquesebastiao.downtify.core.data.library.LibrarySnapshot
import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.os.Bundle
import android.util.SizeF
import android.view.View
import android.view.ViewGroup
import java.io.File
import android.widget.FrameLayout
import android.widget.TextView
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.henriquesebastiao.downtify.R
import com.henriquesebastiao.downtify.core.data.library.LibraryRepository
import com.henriquesebastiao.downtify.core.data.playback.playbackOwner
import com.henriquesebastiao.downtify.core.network.session.Session
import com.henriquesebastiao.downtify.core.network.session.SessionStore
import com.henriquesebastiao.downtify.core.player.WidgetPlayback
import com.henriquesebastiao.downtify.core.player.WidgetTrack
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w400dp-h800dp-xhdpi")
@RunWith(AndroidJUnit4::class)
class PlaybackWidgetTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val track = WidgetTrack(
        "user",
        MediaItem.Builder().setMediaId("1").setMediaMetadata(
            MediaMetadata.Builder().setTitle("Glass Harbor").setArtist("Kenji Aoki").build(),
        ).build(),
        playing = true, shuffle = false, repeat = 0, hasNext = true,
    )

    private fun cover(): WidgetCover {
        val art = Bitmap.createBitmap(240, 240, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(art)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.shader = LinearGradient(0f, 0f, 0f, 210f, 0xFF534DB0.toInt(), 0xFFFFA282.toInt(), Shader.TileMode.CLAMP)
        canvas.drawPaint(paint)
        paint.shader = null
        paint.color = 0xFFFFDB9D.toInt()
        canvas.drawCircle(142f, 99f, 47f, paint)
        for (i in 0..9) {
            paint.color = Color.rgb(83 - i * 6, 67 - i * 4, 156 - i * 10)
            canvas.drawCircle(if (i % 2 == 0) 24f else 208f, 272f + i * 12, 166f, paint)
        }
        return widgetCover(art)
    }

    private fun render(big: Boolean, width: Int, state: WidgetTrack? = track): View {
        val views = widgetViews(context, WidgetSize(width, if (big) 148 else 64), state, big, state?.let { cover() })
        val root = views.apply(context, FrameLayout(context))
        fun exact(dp: Int) = View.MeasureSpec.makeMeasureSpec(dp * 2, View.MeasureSpec.EXACTLY)
        root.measure(exact(width), exact(if (big) 148 else 64))
        root.layout(0, 0, root.measuredWidth, root.measuredHeight)
        val image = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(image))
        assertEquals(0, Color.alpha(image.getPixel(0, 0)))
        assertTrue(root.findViewById<View>(R.id.widget_play).hasOnClickListeners())
        return root
    }

    @Test fun compactAndExpandedExposePlaybackAndFitAtMinimumWidth() {
        for (big in listOf(true, false)) {
            val root = render(big, 420)
            assertEquals("Glass Harbor", root.findViewById<TextView>(R.id.widget_title).text.toString())
            assertEquals("Pause", root.findViewById<View>(R.id.widget_play).contentDescription)
            assertTrue(root.findViewById<View>(R.id.widget_next).hasOnClickListeners())
            if (big) {
                assertEquals("Remove from liked songs", root.findViewById<View>(R.id.widget_like).contentDescription)
                assertEquals("Turn on shuffle", root.findViewById<View>(R.id.widget_mode).contentDescription)
            }
            val narrow = render(big, 180, track.copy(playing = false))
            assertEquals("Play", narrow.findViewById<View>(R.id.widget_play).contentDescription)
            assertTrue(narrow.findViewById<View>(R.id.widget_title).width > 0)
            assertEquals(View.GONE, narrow.findViewById<View>(if (big) R.id.widget_like else R.id.widget_prev).visibility)
        }
    }

    @Test fun switchingAccountsAndSigningOutClearThePreviousTrack() = runBlocking {
        val manager = AppWidgetManager.getInstance(context)
        val host = shadowOf(manager)
        val id = 201
        host.bindAppWidgetId(id, ComponentName(context, CompactWidget::class.java))
        val owner = Session("https://fixture.test", "server", "Test", "device", "fixture")
        val sessions = mockk<SessionStore>(relaxed = true)
        val playback = mockk<WidgetPlayback>()
        val library = mockk<LibraryRepository>()
        every { sessions.current } returns owner
        every { playback.live } returns MutableStateFlow(track.copy(owner = owner.playbackOwner))
        every { library.likedIds } returns MutableStateFlow(emptyList())
        val widgets = PlaybackWidgets(context, this, sessions, playback, mockk(), library, mockk())
        fun title() = host.getViewFor(id).findViewById<TextView>(R.id.widget_title).text.toString()
        widgets.update(null, null).join()
        assertEquals("Glass Harbor", title())
        every { sessions.current } returns owner.copy(deviceId = "other")
        widgets.update(null, null).join()
        assertEquals("Simply Sound", title())
        every { sessions.current } returns null
        widgets.update(null, null).join()
        assertEquals("Simply Sound", title())
    }

    @Test fun resizingAndSigningOutReplacePreviouslyRenderedContent() {
        val manager = AppWidgetManager.getInstance(context)
        val host = shadowOf(manager)
        val id = 202
        host.bindAppWidgetId(id, ComponentName(context, ExpandedWidget::class.java))
        manager.updateAppWidget(id, widgetViews(context, WidgetSize(330, 143), track, true, cover()))
        assertEquals("Glass Harbor", host.getViewFor(id).findViewById<TextView>(R.id.widget_title).text.toString())
        manager.updateAppWidget(id, widgetViews(context, WidgetSize(180, 143), null, false, null))
        val root = host.getViewFor(id)
        assertEquals("Simply Sound", root.findViewById<TextView>(R.id.widget_title).text.toString())
        assertEquals(View.GONE, root.findViewById<View>(R.id.widget_like).visibility)
        assertEquals("Open Simply Sound", root.findViewById<View>(R.id.widget_play).contentDescription)
    }

    @Test fun longMetadataDoesNotDisplaceControls() {
        val long = MediaMetadata.Builder().setTitle("A very long album title ".repeat(12)).setArtist("Artist ".repeat(30)).build()
        val item = MediaItem.Builder().setMediaId("long").setMediaMetadata(long).build()
        for (big in listOf(true, false)) {
            val root = render(big, 276, track.copy(item = item))
            val title = root.findViewById<TextView>(R.id.widget_title)
            assertEquals(1, title.lineCount)
            assertTrue(title.layout.getEllipsisCount(0) > 0)
            assertTrue(root.findViewById<View>(R.id.widget_next).right <= root.width)
        }
    }

    @Test fun emptyStateClearsPreviousMetadataAndOpensApp() {
        for (big in listOf(true, false)) {
            val root = render(big, 332, null)
            assertEquals("Simply Sound", root.findViewById<TextView>(R.id.widget_title).text.toString())
            assertEquals("Open Simply Sound", root.findViewById<View>(R.id.widget_play).contentDescription)
        }
    }

    private val song = Track(
        id = "one", file = "one.flac", title = "Part Â· One", artist = "Artist",
        artists = listOf("Artist"), album = "Album", albumArtist = "Artist",
        albumId = "album", artistId = "artist", trackNumber = 1, year = "2026",
        duration = 123.0, codec = "flac", bitrate = 900_000, sampleRate = 44_100, channels = 2,
        size = 100, added = 0, hasCover = false, playlists = emptyList(),
    )

    @Test fun prioritisesDistinctRecentAlbumsAndSkipsCurrentOrMissingArt() {
        val old = song.copy(id = "old", albumId = "older", hasCover = true)
        val snapshot = LibrarySnapshot(listOf(
            song, old, old.copy(id = "alsoOld"), old.copy(id = "current", albumId = "playing"),
            old.copy(id = "new", albumId = "new", added = 100),
        ))
        val tiles = albumCandidates(snapshot, listOf("missing", "one", "current", "old", "alsoOld"), "current")
        assertEquals(listOf("older", "new"), tiles.map { it.first.id }.toList())
    }

    private fun sampleAlbums(): List<WidgetAlbum> = List(6) { index ->
        val art = Bitmap.createBitmap(144, 144, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(art)
        val ink = Paint(Paint.ANTI_ALIAS_FLAG)
        val paper = listOf("#D35455", "#123D43", "#4551C8", "#E9BD5B", "#421C48", "#5F96BD")
        val colour = listOf("#280E39", "#99E2BA", "#FFACAB", "#AC313C", "#FB7138", "#153959")
        canvas.drawColor(Color.parseColor(paper[index]))
        ink.color = Color.parseColor(colour[index])
        when (index) {
            0 -> repeat(7) { canvas.drawCircle(10f + it * 22, 77f, 31f, ink); canvas.rotate(12f, 72f, 72f) }
            1 -> repeat(12) { canvas.drawOval(48f, 8f, 96f, 66f, ink); canvas.rotate(30f, 72f, 72f) }
            2 -> repeat(5) { canvas.drawRect(0f, 8f + it * 30, 150f, 25f + it * 30, ink); canvas.rotate(10f) }
            3 -> repeat(8) { canvas.drawRect(45f, 45f, 97f, 97f, ink); canvas.rotate(45f, 104f, 70f) }
            4 -> repeat(7) { canvas.drawOval(5f + it * 10, 2f + it * 21, 140f - it * 10, 18f + it * 21, ink) }
            else -> canvas.drawCircle(100f, 120f, 94f, ink)
        }
        canvas.setMatrix(null)
        ink.color = Color.WHITE
        ink.textSize = 14f
        ink.isFakeBoldText = true
        val title = listOf("SOL", "FIELD", "FLUX", "DAY", "ECHO", "WAVES")[index]
        canvas.drawText(title, 12f, 24f, ink)
        WidgetAlbum(index.toString(), title, "Artist", widgetCover(art, 144).image)
    }

    // Simulate upgrading with an existing pin, before the new Application has started.
    @Config(application = android.app.Application::class)
    @Test fun keepsPinnedLegacyPlayersDuringUpgrade() {
        val host = shadowOf(AppWidgetManager.getInstance(context))
        val legacy = ComponentName(context, ExpandedWidget::class.java)
        val packages = context.packageManager
        host.bindAppWidgetId(212, legacy)
        assertTrue(212 in AppWidgetManager.getInstance(context).getAppWidgetIds(legacy))
        PlaybackWidgets.retireUnusedProvider(context)
        assertEquals(android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DEFAULT, packages.getComponentEnabledSetting(legacy))
    }

    @Test fun hidesSparePickerEntryOnFreshInstall() {
        val packages = context.packageManager
        PlaybackWidgets.retireUnusedProvider(context)
        val legacy = ComponentName(context, ExpandedWidget::class.java)
        assertEquals(android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED, packages.getComponentEnabledSetting(legacy))
        val current = ComponentName(context, CompactWidget::class.java)
        assertEquals(android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DEFAULT, packages.getComponentEnabledSetting(current))
    }

    @Test fun adaptsToLauncherSizesAndRotation() {
        val options = Bundle().apply {
            putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 152)
            putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, 318)
            putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 64)
            putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 172)
        }
        assertEquals(listOf(WidgetSize(152, 172), WidgetSize(318, 64)), widgetSizes(options, false))
        options.putParcelableArrayList(
            AppWidgetManager.OPTION_APPWIDGET_SIZES, arrayListOf(SizeF(332f, 174f), SizeF(444f, 110f)),
        )
        val sizes = widgetSizes(options, false)
        assertEquals(listOf(WidgetSize(332, 174), WidgetSize(444, 110)), sizes)
        sizes.adaptiveViews { widgetViews(context, it, track, false, cover(), sampleAlbums()) }
    }

    @Test fun albumRailIsPlayableOnlyOnLargeWidgetsAndClearsOnReuse() {
        val size = WidgetSize(332, 174)
        val host = FrameLayout(context)
        val root = widgetViews(context, size, track, false, cover(), sampleAlbums()).apply(context, host)
        val tile = root.findViewById<View>(R.id.widget_album_1)
        assertEquals("Play SOL by Artist", tile.contentDescription)
        assertTrue(tile.performClick())
        val intent = shadowOf(context as android.app.Application).broadcastIntents.last()
        assertEquals("ALBUM", intent.action)
        assertEquals("user", intent.getStringExtra("owner"))
        assertEquals("0", intent.getStringExtra("track"))
        widgetViews(context, size, null, false, null).reapply(context, root)
        assertEquals(View.GONE, root.findViewById<View>(R.id.widget_albums).visibility)
        assertEquals(null, tile.contentDescription)
        assertEquals(null, (tile as android.widget.ImageView).drawable)
    }

    @Test fun previewAndMeasureAdaptiveLayouts() {
        val albums = sampleAlbums()
        val sleeve = cover()
        for ((width, height) in listOf(
            40 to 40, 40 to 160, 48 to 48, 126 to 64, 180 to 64, 240 to 75, 276 to 65, 332 to 74, 152 to 148, 162 to 240,
            332 to 128, 332 to 144, 380 to 174, 244 to 158, 332 to 174, 340 to 234, 332 to 336, 460 to 208, 600 to 312,
        )) {
            val size = WidgetSize(width, height)
            val views = widgetViews(context, size, track, true, sleeve, albums)
            val root = views.apply(context, FrameLayout(context))
            fun exact(dp: Int) = View.MeasureSpec.makeMeasureSpec(dp * 2, View.MeasureSpec.EXACTLY)
            root.measure(exact(width), exact(height))
            root.layout(0, 0, root.measuredWidth, root.measuredHeight)
            val image = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
            root.draw(Canvas(image))
            System.getenv("SOUND_PREVIEWS")?.let { dir ->
                File(dir, "widget-" + width + "x" + height + ".png").outputStream().use {
                    image.compress(Bitmap.CompressFormat.PNG, 100, it)
                }
            }
            fun checkBounds(view: View) {
                if (view.visibility != View.VISIBLE) return
                if (view is ViewGroup) {
                    repeat(view.childCount) { checkBounds(view.getChildAt(it)) }
                } else if (view.hasOnClickListeners()) {
                    val pos = IntArray(2)
                    view.getLocationInWindow(pos)
                    assertTrue("$size clipped " + context.resources.getResourceEntryName(view.id),
                        pos[0] >= 0 && pos[1] >= 0 && pos[0] + view.width <= root.width &&
                            pos[1] + view.height <= root.height && view.width > 0 && view.height > 0)
                }
            }
            checkBounds(root)
            val rail = root.findViewById<ViewGroup>(R.id.widget_albums)
            assertEquals(size.albumCount, if (rail == null) 0 else
                (0 until rail.childCount).count { rail.getChildAt(it).visibility == View.VISIBLE })
        }
    }
}
