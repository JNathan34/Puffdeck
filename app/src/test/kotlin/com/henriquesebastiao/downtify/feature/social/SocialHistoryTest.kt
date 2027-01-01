package com.henriquesebastiao.downtify.feature.social

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.henriquesebastiao.downtify.core.data.listens.ListeningHistory
import com.henriquesebastiao.downtify.ui.common.PreviewData
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SocialHistoryTest {
    @Test
    fun countsOncePerPlayAndKeepsPairingsSeparate() = runBlocking {
        val history = ListeningHistory(ApplicationProvider.getApplicationContext())
        val now = System.currentTimeMillis()
        val song = PreviewData.tracks.first()
        history.use {
            repeat(2) { history.record("one", "play", now, song) }
            history.record("one", "old", now - 10L * 86400000, song)
            history.record("two", "other", now, song)
            assertEquals(1, history.report("one", 7).plays)
            assertEquals(2, history.report("one", 30).topArtists.single().plays)
            assertEquals(442L, history.report("one", 0).seconds)
            assertEquals(1, history.report("two", 0).tracks)
        }
    }
}
