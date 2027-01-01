package com.henriquesebastiao.downtify.updates

import android.content.Context
import android.os.Looper
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.henriquesebastiao.downtify.BuildConfig
import java.io.IOException
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class UpdateVisitTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val requests = CopyOnWriteArrayList<Request>()
    private val versionCode = BuildConfig.VERSION_CODE + 1
    private val url = "https://github.com/JNathan34/Simply-Sound/releases/download/v1.2.3/Simply-Sound-$versionCode.apk"
    private val release = """{"draft":false,"prerelease":false,"tag_name":"v1.2.3","assets":[
        {"name":"Simply-Sound-$versionCode.apk","browser_download_url":"$url","size":4,"digest":"sha256:${"a".repeat(64)}"}]}"""

    @Before fun reset() {
        Updates.preferences(context).edit().clear().commit()
    }

    private fun manager(reply: (Request) -> Pair<Int, String>) = UpdateManager {
        OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            requests += request
            val (code, body) = reply(request)
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1)
                .code(code).message("fixture").header("ETag", "release-1").body(body.toResponseBody()).build()
        }.build()
    }

    @Test fun notesSkipNewInstallAndRepeatLaunchButRecognizeAnOldBuildWithoutMarker() {
        assertFalse(needsNotes(0, 65, 123, 123))
        assertFalse(needsNotes(65, 65, 123, 456))
        assertFalse(needsNotes(66, 65, 123, 456))
        assertTrue(needsNotes(64, 65, 123, 123))
        assertTrue(needsNotes(0, 65, 123, 456))
        Updates.preferences(context).edit().putInt("seen_build", BuildConfig.VERSION_CODE - 1).commit()
        assertTrue(pendingNotes(context))
        acknowledge(context)
        assertFalse(pendingNotes(context))
    }

    @Test fun foregroundRequestsOnlyMetadataAndReusesAnUnchangedRelease() = runBlocking {
        val updates = manager { if (it.header("If-None-Match") == "release-1") 304 to "" else 200 to release }
        repeat(2) {
            assertTrue(updates.check(context, Check.Foreground))
            assertEquals(versionCode, updates.offer.value?.release?.code)
            assertEquals(false, updates.offer.value?.ready)
        }
        assertEquals(2, requests.size)
        assertEquals("release-1", requests.last().header("If-None-Match"))
        assertTrue(requests.all { it.url.host == "api.github.com" && it.header("Authorization") == null })
        assertFalse(updates.busy.value)
    }

    @Test fun rejectionOfBadDownloadLeavesNoInstallAction() = runBlocking {
        val updates = manager { if (it.url.toString() == url) 200 to "fake" else 200 to release }
        updates.check(context, Check.Foreground)
        updates.download(context, updates.offer.value!!.release)
        assertEquals(2, requests.size)
        assertEquals(url, requests.last().url.toString())
        assertTrue(updates.offer.value!!.failed)
        assertFalse(updates.offer.value!!.ready)
        assertFalse(updates.file(context, versionCode).exists())
        assertFalse(updates.busy.value)
    }

    @Test fun currentBuildClearsTheOfferAndNeverDownloads() = runBlocking {
        var current = false
        val updates = manager {
            200 to if (current) release.replace("Sound-$versionCode.apk", "Sound-${BuildConfig.VERSION_CODE}.apk") else release
        }
        updates.check(context, Check.Foreground)
        assertNotNull(updates.offer.value)
        current = true
        updates.check(context, Check.Foreground)
        assertNull(updates.offer.value)
        assertEquals(2, requests.size)
        assertTrue(requests.all { it.url.host == "api.github.com" })
    }

    @Test fun offlineAndOptOutAreQuietAndDoNotBreakManualChecks() = runBlocking {
        val updates = manager { throw IOException("Offline") }
        updates.automatic.value = false
        assertTrue(updates.check(context, Check.Foreground))
        assertTrue(requests.isEmpty())
        updates.automatic.value = true
        assertFalse(updates.check(context, Check.Foreground))
        assertEquals("", updates.status.value)
        assertNull(updates.offer.value)
        updates.automatic.value = false
        assertFalse(updates.check(context, Check.Manual))
        assertTrue(updates.status.value.isNotEmpty())
        assertEquals(2, requests.size)
    }

    @Test fun visitsDuringACheckDoNotQueueMoreRequests() = runBlocking {
        val started = CountDownLatch(1)
        val finish = CountDownLatch(1)
        val updates = manager {
            started.countDown()
            finish.await(5, TimeUnit.SECONDS)
            200 to release
        }
        val first = async(Dispatchers.Default) { updates.check(context, Check.Foreground) }
        assertTrue(started.await(5, TimeUnit.SECONDS))
        try {
            withTimeout(2000) { updates.check(context, Check.Foreground) }
        } finally {
            finish.countDown()
        }
        assertTrue(first.await())
        assertEquals(1, requests.size)
    }

    @Test fun laterLastsOneForegroundVisit() {
        val owner = object : LifecycleOwner { override val lifecycle = LifecycleRegistry(this) }
        val updates = manager { 200 to release }
        updates.observe(context, owner.lifecycle)
        fun enter(count: Int) {
            owner.lifecycle.currentState = Lifecycle.State.RESUMED
            repeat(300) {
                shadowOf(Looper.getMainLooper()).idle()
                if (requests.size == count && !updates.busy.value) return
                Thread.sleep(10)
            }
            fail("Foreground check did not complete")
        }
        enter(1)
        updates.dismissed.value = versionCode
        owner.lifecycle.currentState = Lifecycle.State.STARTED
        enter(1)
        assertEquals(versionCode, updates.dismissed.value)
        owner.lifecycle.currentState = Lifecycle.State.CREATED
        enter(2)
        assertEquals(0, updates.dismissed.value)
        assertEquals(versionCode, updates.offer.value?.release?.code)
        owner.lifecycle.currentState = Lifecycle.State.DESTROYED
    }
}
