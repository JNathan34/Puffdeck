package com.henriquesebastiao.downtify.feature.search

import android.content.ContentResolver
import android.database.MatrixCursor
import android.net.Uri
import android.provider.MediaStore
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.henriquesebastiao.downtify.core.designsystem.theme.DowntifyTheme
import com.henriquesebastiao.downtify.core.model.DeviceTrack
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@Config(qualifiers = "w360dp-h800dp-mdpi", sdk = [34])
@RunWith(AndroidJUnit4::class)
class LocalAudioTest {
    @get:Rule val compose = createComposeRule()
    private fun file(name: String, id: Int, title: String = "", artist: String = "", time: Long = 0) =
        PhoneSong(Uri.parse("content://media/external/audio/media/" + id), name, title, artist, durationMs = time)
    private val tracks = listOf(DeviceTrack(2, "Paper Sky", "Ren", 123000),
        DeviceTrack(6, "Démo: Two", "Echo"), DeviceTrack(12, "Missing", "Echo"))
    private val files = listOf(file("02 Echo - Demo Two.mp3", 8), file("memo.mp3", 9),
        file("other.mp3", 12, "Paper Sky", "Ren", 155000), file("first.m4a", 4, "Paper Sky", "Ren", 123900))

    @Test fun phoneScanReadsOnlyMetadataAndKeepsTheOriginalContentUri() = runBlocking {
        val resolver = mockk<ContentResolver>()
        val media = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        val cursor = MatrixCursor(arrayOf("_id", "_display_name", "title", "artist", "album", "duration")).apply {
            addRow(arrayOf<Any>(4L, "first.m4a", "Paper Sky", "Ren", "Early", 123900L))
            addRow(arrayOf<Any>(5L, "first.pdf", "Paper Sky", "Ren", "Early", 123900L))
            addRow(arrayOf<Any>(8L, "02 Echo - Demo Two.mp3", "", "<unknown>", "", 0L))
        }
        every { resolver.query(media, any(), match { it.contains("is_music") }, null, null) } returns cursor
        val matched = findPhoneSongs(resolver, tracks)
        assertEquals(listOf(files[3].uri, files[0].uri), matched.map { it.song.uri })
        assertTrue(cursor.isClosed)
    }

    @Test fun matchesTagsFilenamesAndDurationInPlaylistOrder() {
        val matched = matchAudio(tracks, files)
        assertEquals(listOf(2, 6), matched.map { it.track.position })
        assertEquals(listOf("first.m4a", "02 Echo - Demo Two.mp3"), matched.map { it.song.filename })
    }

    @Test fun rejectsAmbiguousFilesWrongArtistsAndVersions() {
        assertTrue(matchAudio(tracks, listOf(file("Paper Sky.wav", 1), file("Paper Sky.ogg", 2))).isEmpty())
        assertTrue(matchAudio(tracks, listOf(file("Paper Sky.wav", 1, artist = "Someone else"),
            file("Paper Sky live.wav", 2))).isEmpty())
        assertTrue(matchAudio(tracks, listOf(files[2])).isEmpty())
        assertTrue(matchAudio(tracks + tracks[0].copy(position = 20), listOf(files.last())).isEmpty())
    }

    @Test fun listenerCanExcludeASongBeforeBatchUpload() {
        var sent = emptyList<AudioMatch>()
        compose.setContent {
            DowntifyTheme { MatchDialog(matchAudio(tracks, files), 3, {}, { sent = it }) }
        }
        compose.onNodeWithText("Import 2").assertIsDisplayed()
        assertTrue(sent.isEmpty())
        compose.onNodeWithText("Paper Sky").performClick()
        compose.onNodeWithText("Import 1").performClick()
        assertEquals(listOf(6), sent.map { it.track.position })
    }
}
