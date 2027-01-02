package com.henriquesebastiao.downtify.feature.settings

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.henriquesebastiao.downtify.core.network.AccountApi
import com.henriquesebastiao.downtify.core.network.ApiFactory
import com.henriquesebastiao.downtify.core.network.session.Session
import com.henriquesebastiao.downtify.core.network.session.SessionStore
import io.mockk.*
import kotlinx.coroutines.runBlocking
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.Base64

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ThemeImagesTest {
    @Test fun restoredGifIsCachedWithBatterySaverPosterAndInvalidDataIsDiscarded() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val session = Session("https://example.invalid/", "s", "Music", "new", "token", "Alice", 10)
        val sessions = mockk<SessionStore>()
        every { sessions.current } returns session
        val api = mockk<AccountApi>()
        val factory = mockk<ApiFactory>()
        every { factory.account(session.baseUrl) } returns api
        val images = ThemeImages(context, sessions, factory)
        val gif = "fa3134e9-0d96-4a76-92ed-455a729b70a1.gif"
        val bad = "ca3134e9-0d96-4a76-92ed-455a729b70a1.gif"
        val bytes = Base64.getDecoder().decode("R0lGODlhAQABAIAAAAAAAP///ywAAAAAAQABAAACAUwAOw==")
        coEvery { api.wallpaper(session, 10, gif) } answers { bytes.toResponseBody() }
        coEvery { api.wallpaper(session, 10, bad) } answers { "invalid".toResponseBody() }
        val dir = context.photoDirectory()
        images.restore(gif)
        images.restore(gif)
        coVerify(exactly = 1) { api.wallpaper(session, 10, gif) }
        assertArrayEquals(bytes, dir.resolve(gif).readBytes())
        assertTrue(dir.resolve(gif.posterName()).length() > 0)
        assertTrue(runCatching { images.restore(bad) }.isFailure)
        assertFalse(dir.resolve(bad).exists())
        assertTrue(runCatching { images.restore("../outside.jpg") }.isFailure)
    }
}
