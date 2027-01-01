package com.henriquesebastiao.downtify.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.view.View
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
        val views = widgetViews(context, big, width, state, big, state?.let { cover() })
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
            val root = render(big, 332)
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
        val widgets = PlaybackWidgets(context, this, sessions, playback, mockk(), library)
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
        manager.updateAppWidget(id, widgetViews(context, true, 330, track, true, cover()))
        assertEquals("Glass Harbor", host.getViewFor(id).findViewById<TextView>(R.id.widget_title).text.toString())
        manager.updateAppWidget(id, widgetViews(context, true, 180, null, false, null))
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
}
