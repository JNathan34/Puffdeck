package com.henriquesebastiao.downtify

import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Looper
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaBrowser
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.henriquesebastiao.downtify.core.player.PlaybackService
import io.mockk.verify
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ServiceController
import org.robolectric.annotation.Config

/** Exercises the app's merged declaration and real service rather than invoking callback mocks. */
@UnstableApi
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class CarServiceIntegrationTest {
    private val context get() = RuntimeEnvironment.getApplication()
    private val fixture = CarServiceFixture()
    private lateinit var service: ServiceController<PlaybackService>
    private var browser: MediaBrowser? = null

    @Before fun startServiceWithoutActivity() {
        service = Robolectric.buildService(PlaybackService::class.java)
        fixture.inject(service.get())
        service.create()
        val component = ComponentName(context, PlaybackService::class.java)
        val binder = service.get().onBind(Intent(MediaLibraryService.SERVICE_INTERFACE))
        assertNotNull(binder)
        shadowOf(context).setComponentNameAndServiceForBindService(component, binder)
    }

    @After fun stopService() {
        browser?.release()
        shadowOf(Looper.getMainLooper()).idle()
        service.destroy()
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test fun `installed app declares one discoverable car library with its own identity`() {
        val manager = context.packageManager
        val matches = manager.queryIntentServices(
            Intent("android.media.browse.MediaBrowserService").setPackage(context.packageName),
            PackageManager.GET_META_DATA,
        )
        assertEquals(listOf(PlaybackService::class.java.name), matches.map { it.serviceInfo.name })
        assertTrue(matches.single().serviceInfo.exported)
        assertTrue(matches.single().loadLabel(manager).toString().startsWith(context.getString(R.string.app_name)))
        val application = manager.getApplicationInfo(context.packageName, PackageManager.GET_META_DATA)
        assertTrue(application.icon != 0)
        val descriptor = application.metaData.getInt("com.google.android.gms.car.application")
        assertTrue(descriptor != 0)
        context.resources.getXml(descriptor).use { xml ->
            var media = false
            while (xml.next() != org.xmlpull.v1.XmlPullParser.END_DOCUMENT) {
                if (xml.eventType == org.xmlpull.v1.XmlPullParser.START_TAG && xml.name == "uses") {
                    media = media || xml.getAttributeValue(null, "name") == "media"
                }
            }
            assertTrue(media)
        }
        assertNotNull(service.get().onBind(Intent("android.media.browse.MediaBrowserService")))
    }

    @Test fun `cold browser connection restores queue and browses favorites silently`() {
        val controller = connect()
        val root = await(controller.getLibraryRoot(null)).value!!
        val categories = await(controller.getChildren(root.mediaId, 0, 20, null)).value!!
        assertEquals(4, categories.size)
        val favorites = categories.single {
            it.mediaMetadata.title.toString() ==
                context.getString(com.henriquesebastiao.downtify.core.player.R.string.car_favorites)
        }
        val tracks = await(controller.getChildren(favorites.mediaId, 0, 20, null)).value!!
            .filter { !it.mediaId.startsWith("auto:shuffle:") }
        assertEquals(listOf("One"), tracks.map { it.mediaMetadata.title.toString() })
        assertTrue(tracks.single().mediaMetadata.isPlayable == true)
        assertEquals(
            listOf("a", "b"),
            (0 until controller.mediaItemCount).map {
                controller.getMediaItemAt(it).mediaId
            },
        )
        assertEquals(1, controller.currentMediaItemIndex)
        assertEquals(12_345L, controller.currentPosition)
        assertTrue(controller.shuffleModeEnabled)
        assertEquals(Player.REPEAT_MODE_ALL, controller.repeatMode)
        assertEquals(1.25f, controller.playbackParameters.speed)
        assertFalse(controller.playWhenReady)
        assertEquals(Player.STATE_IDLE, controller.playbackState)
        verify(exactly = 0) { fixture.source.createDataSource() }
    }

    @Test fun genericVoiceRequestKeepsTheRestoredQueueAndPosition() {
        val controller = connect()
        pumpUntil { controller.mediaItemCount == 2 }
        val request = MediaItem.RequestMetadata.Builder().setSearchQuery("").build()
        controller.setMediaItem(MediaItem.Builder().setRequestMetadata(request).build())
        pumpUntil { controller.mediaItemCount == 2 && controller.currentMediaItemIndex == 1 }
        assertEquals("a", controller.getMediaItemAt(0).mediaId)
        assertEquals("b", controller.getMediaItemAt(1).mediaId)
        assertEquals(12_345L, controller.currentPosition)
        verify(exactly = 0) { fixture.source.createDataSource() }
    }

    @Test fun staleShortcutOwnerCannotResumeAnotherAccountsQueue() {
        val controller = connect()
        pumpUntil { controller.mediaItemCount == 2 }
        val result = await(controller.sendCustomCommand(
            SessionCommand("uk.plexpoint.puffdeck.RESUME_QUEUE", Bundle.EMPTY),
            Bundle().apply { putString("owner", "different-account") },
        ))
        assertEquals(androidx.media3.session.SessionError.ERROR_INVALID_STATE, result.resultCode)
        assertFalse(controller.playWhenReady)
        verify(exactly = 0) { fixture.source.createDataSource() }
    }

    @Test fun `association revocation clears the live queue`() {
        val controller = connect()
        fixture.association.value = null
        pumpUntil { controller.mediaItemCount == 0 }
        assertFalse(controller.playWhenReady)
        val root = await(controller.getLibraryRoot(null)).value!!
        assertTrue(await(controller.getChildren(root.mediaId, 0, 100, null)).resultCode < 0)
    }

    @Test fun `connection and root never wait for pending queue restoration`() {
        service.destroy()
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        fixture.restorationGate = gate
        service = Robolectric.buildService(PlaybackService::class.java)
        fixture.inject(service.get())
        service.create()
        val component = ComponentName(context, PlaybackService::class.java)
        shadowOf(context).setComponentNameAndServiceForBindService(
            component,
            service.get().onBind(Intent(MediaLibraryService.SERVICE_INTERFACE)),
        )
        val controller = connect()
        assertEquals("auto:root", await(controller.getLibraryRoot(null)).value!!.mediaId)
        assertFalse(gate.isCompleted)
        assertEquals(0, controller.mediaItemCount)
        gate.complete(Unit)
        pumpUntil { controller.mediaItemCount == 2 }
        assertFalse(controller.playWhenReady)
    }

    private fun MediaBrowser.queue(track: String): String {
        val args = Bundle().apply { putString(PlaybackService.EXTRA_TRACK_ID, track) }
        val result = await(sendCustomCommand(SessionCommand(PlaybackService.ACTION_ADD_TO_QUEUE, Bundle.EMPTY), args))
        assertEquals(SessionResult.RESULT_SUCCESS, result.resultCode)
        return checkNotNull(result.extras.getString(PlaybackService.EXTRA_QUEUE_ADD_ID))
    }

    private fun MediaBrowser.undo(id: String) {
        val args = Bundle().apply { putString(PlaybackService.EXTRA_QUEUE_ADD_ID, id) }
        val result = await(sendCustomCommand(SessionCommand(PlaybackService.ACTION_UNDO_QUEUE_ADD, Bundle.EMPTY), args))
        assertEquals(SessionResult.RESULT_SUCCESS, result.resultCode)
    }

    @Test fun undoTargetsOneDuplicateInShuffledQueue() {
        val controller = connect()
        pumpUntil { controller.mediaItemCount == 2 }
        assertTrue(controller.shuffleModeEnabled)
        val first = controller.queue("a")
        val second = controller.queue("a")
        assertTrue(first != second)
        pumpUntil { controller.mediaItemCount == 4 }
        controller.undo(second)
        pumpUntil { controller.mediaItemCount == 3 }
        controller.undo(second)
        assertEquals(3, controller.mediaItemCount)
        controller.undo(first)
        pumpUntil { controller.mediaItemCount == 2 }
        assertEquals("b", controller.currentMediaItem?.mediaId)
        assertEquals(12_345L, controller.currentPosition)
        assertEquals("a", controller.getMediaItemAt(0).mediaId)
    }

    @Test fun undoFollowsMovedItemAndLeavesCurrentSongAlone() {
        val controller = connect()
        pumpUntil { controller.mediaItemCount == 2 }
        controller.shuffleModeEnabled = false
        val first = controller.queue("a")
        val second = controller.queue("b")
        pumpUntil { controller.mediaItemCount == 4 }
        controller.moveMediaItem(3, 2)
        pumpUntil { controller.getMediaItemAt(2).mediaId == "b" }
        controller.undo(first)
        pumpUntil { controller.mediaItemCount == 3 }
        assertEquals("b", controller.getMediaItemAt(2).mediaId)
        controller.seekToDefaultPosition(2)
        pumpUntil { controller.currentMediaItemIndex == 2 }
        controller.undo(second)
        assertEquals(3, controller.mediaItemCount)
        assertEquals(2, controller.currentMediaItemIndex)
    }

    @Test fun undoCanRestoreAnEmptyQueue() {
        val controller = connect()
        pumpUntil { controller.mediaItemCount == 2 }
        controller.clearMediaItems()
        pumpUntil { controller.mediaItemCount == 0 }
        val id = controller.queue("a")
        pumpUntil { controller.mediaItemCount == 1 }
        assertFalse(controller.playWhenReady)
        controller.undo(id)
        pumpUntil { controller.mediaItemCount == 0 }
    }

    private fun connect(): MediaBrowser = await(
        MediaBrowser.Builder(context, SessionToken(context, ComponentName(context, PlaybackService::class.java)))
            .buildAsync(),
    ).also { browser = it }

    private fun <T> await(future: ListenableFuture<T>): T {
        pumpUntil { future.isDone }
        return future.get(1, TimeUnit.SECONDS)
    }

    private fun pumpUntil(done: () -> Boolean) {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
        while (!done() && System.nanoTime() < deadline) {
            shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(10))
            Thread.sleep(10)
        }
        assertTrue("Media3 connection or command did not finish", done())
        shadowOf(Looper.getMainLooper()).idle()
    }
}
