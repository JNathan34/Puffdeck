package com.henriquesebastiao.downtify.core.data.listens

import com.henriquesebastiao.downtify.core.model.Track
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ListeningHistoryTest {
    private val song = Track(
        id = "one", file = "one.flac", title = "Part · One", artist = "Artist",
        artists = listOf("Artist"), album = "Album", albumArtist = "Artist",
        albumId = "album", artistId = "artist", trackNumber = 1, year = "2026",
        duration = 123.0, codec = "flac", bitrate = 900_000, sampleRate = 44_100, channels = 2,
        size = 100, added = 0, hasCover = false, playlists = emptyList(),
    )

    @Test fun playsRespectCalendarDaysAndAccountBoundaries() = runBlocking {
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        fun midnight(daysAgo: Long) = today.minusDays(daysAgo).atStartOfDay(zone).toInstant().toEpochMilli()
        ListeningHistory(RuntimeEnvironment.getApplication()).use { history ->
            history.record("me", "old", midnight(6) - 1, song)
            history.record("me", "first", midnight(6), song)
            history.record("me", "last", midnight(0), song)
            history.record("me", "last", midnight(0), song)
            history.record("me", "second", midnight(2), song.copy(id = "two", title = "Song two"))
            history.record("other", "private", midnight(0), song)
            assertEquals(listOf("one", "two"), history.recentSongs("me"))
            assertEquals(emptyList<String>(), history.recentSongs("new"))
            val week = history.report("me", 7)
            assertEquals(3, week.plays)
            assertEquals(369L, week.seconds)
            assertEquals(2, week.tracks)
            assertEquals(1, week.artists)
            assertEquals(listOf(1, 0, 0, 0, 1, 0, 1), week.activity.counts.map { it.plays })
            assertEquals(Ranking("Part · One", 2, "one", "Artist"), week.topTracks.first())
            assertEquals(Ranking("Artist", 3, "one", "Artist"), week.topArtists.single())
            assertEquals(4, history.report("me", 0).plays)
            assertEquals(0, history.report("new", 30).plays)
        }
    }

    @Test fun longerHistoriesGroupByCalendarMonthOrYearWithoutGaps() {
        val today = LocalDate.of(2026, 2, 2)
        val monthly = activitySeries(mapOf(today.minusMonths(2) to 4, today to 1, today.minusDays(1) to 2), 0, today)
        assertEquals(Interval.Month, monthly.interval)
        assertEquals(listOf(4, 0, 3), monthly.counts.map { it.plays })
        val yearly = activitySeries(mapOf(today.minusYears(2) to 3, today to 2), 0, today)
        assertEquals(Interval.Year, yearly.interval)
        assertEquals(listOf(3, 0, 2), yearly.counts.map { it.plays })
        assertEquals(30, activitySeries(emptyMap(), 30, today).counts.size)
    }
}
