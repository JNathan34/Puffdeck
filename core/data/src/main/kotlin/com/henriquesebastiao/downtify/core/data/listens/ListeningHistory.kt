package com.henriquesebastiao.downtify.core.data.listens

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.henriquesebastiao.downtify.core.model.Track
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext

data class Ranking(val name: String, val plays: Int)

data class Listening(
    val plays: Int,
    val seconds: Long,
    val artists: Int,
    val tracks: Int,
    val topArtists: List<Ranking>,
    val topTracks: List<Ranking>,
)

@Singleton
class ListeningHistory @Inject constructor(@ApplicationContext context: Context) :
    SQLiteOpenHelper(context, "puffdeck-listens.db", null, 1) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE listens(play TEXT PRIMARY KEY, owner TEXT, started INTEGER, song TEXT,
               title TEXT, artist TEXT, seconds INTEGER)""",
        )
        db.execSQL("CREATE INDEX periods ON listens(owner,started)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    private val revision = MutableStateFlow(0L)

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
            "INSERT OR IGNORE INTO listens VALUES(?,?,?,?,?,?,?)",
            arrayOf<Any>(play, owner, time, track.id, track.displayTitle, track.displayArtist, track.duration.toLong()),
        )
        revision.update { it + 1 }
    }

    suspend fun lastSong(owner: String): String? = withContext(Dispatchers.IO) {
        readableDatabase.rawQuery(
            "SELECT song FROM listens WHERE owner=? ORDER BY started DESC LIMIT 1", arrayOf(owner),
        ).use { if (it.moveToFirst()) it.getString(0) else null }
    }

    suspend fun report(owner: String, days: Int): Listening = withContext(Dispatchers.IO) {
        val start = if (days == 0) 0L else LocalDate.now().minusDays(days - 1L)
            .atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val args = arrayOf(owner, start.toString())
        val source = "FROM listens WHERE owner=? AND started>=?"
        fun top(field: String, label: String): List<Ranking> = readableDatabase.rawQuery(
            "SELECT $label, COUNT(*) AS n $source GROUP BY $field ORDER BY n DESC, MAX(started) DESC LIMIT 10",
            args,
        ).use { rows ->
            buildList { while (rows.moveToNext()) add(Ranking(rows.getString(0), rows.getInt(1))) }
        }
        readableDatabase.rawQuery(
            "SELECT COUNT(*), SUM(seconds), COUNT(DISTINCT artist), COUNT(DISTINCT song) $source",
            args,
        ).use { row ->
            row.moveToFirst()
            Listening(
                row.getInt(0), row.getLong(1), row.getInt(2), row.getInt(3),
                top("artist", "artist"), top("song", "title || ' · ' || artist"),
            )
        }
    }
}
