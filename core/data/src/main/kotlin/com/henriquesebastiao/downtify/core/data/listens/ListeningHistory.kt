package com.henriquesebastiao.downtify.core.data.listens

import android.content.Context
import androidx.core.database.sqlite.transaction
import com.henriquesebastiao.downtify.core.network.AccountPlay
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.henriquesebastiao.downtify.core.model.Track
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.Instant
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext

// Keep the title and credit separate, including when either contains a middle dot.
data class Ranking(val name: String, val plays: Int, val trackId: String, val artist: String = "")

enum class Interval { Day, Month, Year }
data class PlayCount(val date: LocalDate, val plays: Int)
data class ActivitySeries(val interval: Interval, val counts: List<PlayCount>)

internal fun activitySeries(plays: Map<LocalDate, Int>, days: Int, today: LocalDate): ActivitySeries {
    val first = if (days > 0) today.minusDays(days - 1L)
        else minOf(plays.keys.minOrNull() ?: today, today.minusDays(6))
    val months = ChronoUnit.MONTHS.between(first.withDayOfMonth(1), today.withDayOfMonth(1))
    val interval = when {
        ChronoUnit.DAYS.between(first, today) < 31 -> Interval.Day
        months < 12 -> Interval.Month
        else -> Interval.Year
    }
    fun bucket(date: LocalDate) = when (interval) {
        Interval.Day -> date
        Interval.Month -> date.withDayOfMonth(1)
        Interval.Year -> date.withDayOfYear(1)
    }
    val totals = mutableMapOf<LocalDate, Int>()
    for ((date, count) in plays) {
        val key = bucket(date)
        totals[key] = (totals[key] ?: 0) + count
    }
    val counts = buildList {
        var date = bucket(first)
        while (date <= today) {
            add(PlayCount(date, totals[date] ?: 0))
            date = when (interval) {
                Interval.Day -> date.plusDays(1)
                Interval.Month -> date.plusMonths(1)
                Interval.Year -> date.plusYears(1)
            }
        }
    }
    return ActivitySeries(interval, counts)
}

data class Listening(
    val plays: Int,
    val seconds: Long,
    val artists: Int,
    val tracks: Int,
    val topArtists: List<Ranking>,
    val topTracks: List<Ranking>,
    val activity: ActivitySeries,
)

@Singleton
class ListeningHistory @Inject constructor(@ApplicationContext context: Context) :
    SQLiteOpenHelper(context, "puffdeck-listens.db", null, 3) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE listens(play TEXT, owner TEXT, started INTEGER, song TEXT,
               title TEXT, artist TEXT, seconds INTEGER, serverId INTEGER, PRIMARY KEY(owner,play))""",
        )
        db.execSQL("CREATE INDEX periods ON listens(owner,started)")
        db.execSQL("CREATE INDEX cursor_id ON listens(owner,serverId)")
        db.execSQL("""CREATE TABLE account_state(owner TEXT, kind TEXT, ref TEXT, value TEXT,
            changed INTEGER, pending INTEGER, fields TEXT, PRIMARY KEY(owner,kind,ref))""")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion == 2) {
            db.execSQL("ALTER TABLE account_state ADD COLUMN fields TEXT")
            return
        }
        // Old rows use a device identity. Preserve them separately, never adopt them on login.
        db.execSQL("ALTER TABLE listens RENAME TO legacy_listens")
        db.execSQL("DROP INDEX IF EXISTS periods")
        onCreate(db)
    }

    internal val revision = MutableStateFlow(0L)

    /** Descending play count, most recent first for ties. Only expose the paired account. */
    fun counts(owner: String) = revision.map {
        readableDatabase.rawQuery(
            "SELECT song, COUNT(*) AS n FROM listens WHERE owner=? GROUP BY song ORDER BY n DESC, MAX(started) DESC",
            arrayOf(owner),
        ).use { rows ->
            buildMap { while (rows.moveToNext()) put(rows.getString(0), rows.getLong(1)) }
        }
    }.flowOn(Dispatchers.IO)

    suspend fun record(owner: String, play: String, time: Long, track: Track) = withContext(Dispatchers.IO) {
        writableDatabase.execSQL(
            "INSERT OR IGNORE INTO listens VALUES(?,?,?,?,?,?,?,NULL)",
            arrayOf<Any>(play, owner, time, track.id, track.displayTitle, track.displayArtist, track.duration.toLong()),
        )
        revision.update { it + 1 }
    }

    internal fun pending(owner: String): List<PendingListen> = readableDatabase.rawQuery(
        "SELECT play,song,started FROM listens WHERE owner=? AND serverId IS NULL ORDER BY started LIMIT 50",
        arrayOf(owner),
    ).use { rows ->
        buildList {
            while (rows.moveToNext()) add(PendingListen(rows.getString(0), rows.getString(1),
                Instant.ofEpochMilli(rows.getLong(2)).toString()))
        }
    }

    internal fun cursor(owner: String): Pair<Long, Long> = readableDatabase.rawQuery(
        "SELECT MAX(serverId),COUNT(serverId) FROM listens WHERE owner=? AND serverId>0", arrayOf(owner),
    ).use { it.moveToFirst(); it.getLong(0) to it.getLong(1) }

    internal fun applyPlays(owner: String, rows: List<AccountPlay>, reset: Boolean) {
        if (!reset && rows.isEmpty()) return
        writableDatabase.transaction {
            if (reset) delete("listens", "owner=? AND serverId>0", arrayOf(owner))
            for (row in rows) {
                val key = row.play.ifBlank { "server:" + row.id }
                val song = row.track.ifBlank { "unavailable:" + row.artist + "/" + row.title }
                execSQL("INSERT OR REPLACE INTO listens VALUES(?,?,?,?,?,?,?,?)",
                    arrayOf<Any>(key, owner, row.time, song, row.title, row.artist, row.seconds, row.id))
            }
        }
        revision.update { it + 1 }
    }

    /** A bounded window for the launcher. Album membership comes from the current library. */
    suspend fun recentSongs(owner: String): List<String> = withContext(Dispatchers.IO) {
        readableDatabase.rawQuery(
            "SELECT song FROM listens WHERE owner=? ORDER BY started DESC, rowid DESC LIMIT 100",
            arrayOf(owner),
        ).use { rows -> buildSet { while (rows.moveToNext()) add(rows.getString(0)) }.toList() }
    }

    suspend fun lastSong(owner: String): String? = withContext(Dispatchers.IO) {
        readableDatabase.rawQuery(
            "SELECT song FROM listens WHERE owner=? ORDER BY started DESC LIMIT 1", arrayOf(owner),
        ).use { if (it.moveToFirst()) it.getString(0) else null }
    }

    fun reports(owner: String, days: Int) = revision.map { report(owner, days) }

    suspend fun report(owner: String, days: Int): Listening = withContext(Dispatchers.IO) {
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        val start = if (days == 0) 0L else today.minusDays(days - 1L).atStartOfDay(zone).toInstant().toEpochMilli()
        val end = today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val args = arrayOf(owner, start.toString(), end.toString())
        val source = "FROM listens WHERE owner=? AND started>=? AND started<?"
        // SQLite takes the ungrouped values from the row with MAX(started).
        fun top(field: String): List<Ranking> = readableDatabase.rawQuery(
            """SELECT title, artist, song, COUNT(*) AS n, MAX(started) AS latest $source
               GROUP BY $field ORDER BY n DESC, latest DESC, $field LIMIT 10""",
            args,
        ).use { rows ->
            buildList {
                while (rows.moveToNext()) {
                    val artist = rows.getString(1)
                    val name = if (field == "artist") artist else rows.getString(0)
                    add(Ranking(name, rows.getInt(3), rows.getString(2), artist))
                }
            }
        }
        val daily = mutableMapOf<LocalDate, Int>()
        readableDatabase.rawQuery("SELECT started $source", args).use { rows ->
            while (rows.moveToNext()) {
                val date = Instant.ofEpochMilli(rows.getLong(0)).atZone(zone).toLocalDate()
                daily[date] = (daily[date] ?: 0) + 1
            }
        }
        readableDatabase.rawQuery(
            "SELECT COUNT(*), SUM(seconds), COUNT(DISTINCT artist), COUNT(DISTINCT song) $source",
            args,
        ).use { row ->
            row.moveToFirst()
            Listening(
                row.getInt(0), row.getLong(1), row.getInt(2), row.getInt(3),
                top("artist"), top("song"), activitySeries(daily, days, today),
            )
        }
    }
}
