package com.henriquesebastiao.downtify.core.data.listens

import androidx.core.database.sqlite.transaction
import com.henriquesebastiao.downtify.core.data.db.DowntifyDatabase
import com.henriquesebastiao.downtify.core.data.di.ApplicationScope
import com.henriquesebastiao.downtify.core.data.playback.playbackOwner
import com.henriquesebastiao.downtify.core.network.AccountPage
import com.henriquesebastiao.downtify.core.network.AccountPlay
import com.henriquesebastiao.downtify.core.network.AccountRequest
import com.henriquesebastiao.downtify.core.network.ApiFactory
import com.henriquesebastiao.downtify.core.network.session.Session
import com.henriquesebastiao.downtify.core.network.session.SessionStore
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import retrofit2.HttpException

/** Stable through renames and re-pairing. Never guess the owner of old, unlabelled phone history. */
val Session.accountOwner: String get() = if (accountId > 0)
    "${serverId.ifBlank { baseUrl }}\u001fuser:$accountId" else "pair:$playbackOwner"

internal data class AccountValue(val kind: String, val key: String, val value: String, val time: Long, val fields: String?)

@Singleton
class AccountSync @Inject constructor(
    private val sessions: SessionStore,
    private val apis: ApiFactory,
    private val db: DowntifyDatabase,
    private val history: ListeningHistory,
    @ApplicationScope scope: CoroutineScope,
) {
    val current get() = sessions.current
    private val lock = Mutex()
    private val edits = Mutex()
    private val changes = MutableStateFlow(0L)
    private val wake = Channel<Unit>(Channel.CONFLATED)

    init {
        scope.launch(Dispatchers.IO) {
            for (event in wake) {
                delay(250)
                val session = current ?: continue
                safely { lock.withLock { pushDocuments(session) } }
            }
        }
    }

    private suspend fun safely(block: suspend () -> Unit): Boolean = try {
        block()
        true
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        // Unsent rows are durable and retried by the next foreground or worker sync.
        false
    }

    private fun documents(owner: String, where: String): List<AccountValue> =
        history.readableDatabase.rawQuery(
            "SELECT kind,ref,value,changed,fields FROM account_state WHERE owner=? AND $where ORDER BY changed DESC",
            arrayOf(owner),
        ).use { rows ->
            buildList {
                while (rows.moveToNext()) {
                    add(AccountValue(rows.getString(0), rows.getString(1), rows.getString(2), rows.getLong(3), rows.getString(4)))
                }
            }
        }

    internal fun values(kind: String, owner: String? = null): Flow<List<String>> = combine(sessions.session, changes) { session, _ ->
        session?.takeIf { owner == null || it.accountOwner == owner }?.let { read(it, kind) }.orEmpty()
    }.distinctUntilChanged().flowOn(Dispatchers.IO)

    internal fun read(session: Session, kind: String): List<String> {
        require(kind in setOf("preferences", "recent", "playback"))
        return documents(session.accountOwner, "kind='$kind'").take(24).map { it.value }
    }

    internal suspend fun edit(
        session: Session, kind: String, key: String = "", time: Long = System.currentTimeMillis(),
        transform: (String?) -> String,
    ) = withContext(Dispatchers.IO) {
        edits.withLock {
            if (current?.token != session.token) return@withLock
            val owner = session.accountOwner
            val previous = if (kind == "recent") null else read(session, kind).firstOrNull()
            val value = transform(previous)
            val limit = when (kind) {
                "preferences" -> 262144
                "recent" -> 8192
                else -> 1_500_000
            }
            if (value.length > limit || key.length > 512) return@withLock
            // An older device changing its font must not replace another phone's
            // new look. Keep the union of unsent fields across offline edits.
            val fields = if (kind == "preferences") {
                val pending = documents(owner, "kind='preferences' AND pending=1").singleOrNull()
                val before = JSONObject(previous ?: "{}")
                val after = JSONObject(value)
                val changed = (before.keys().asSequence() + after.keys().asSequence())
                    .filter { before.opt(it)?.toString() != after.opt(it)?.toString() }.toMutableSet()
                if (changed.isEmpty()) return@withLock
                pending?.fields?.let { changed.addAll(fieldNames(it)) }
                // Pre-upgrade pending rows used whole-document writes.
                if (pending != null && pending.fields == null) null else JSONArray(changed.toList()).toString()
            } else null
            history.writableDatabase.execSQL(
                "INSERT OR REPLACE INTO account_state VALUES(?,?,?,?,?,1,?)",
                arrayOf<Any?>(owner, kind, key, value, time, fields),
            )
            changes.update { it + 1 }
            wake.trySend(Unit)
        }
    }

    private suspend fun exchange(session: Session, cmd: AccountRequest): AccountPage {
        if (session.accountId <= 0 || current?.token != session.token) throw IOException("Account unavailable")
        val page = apis.account(session.baseUrl).exchange(session, cmd)
        if (page.accountId != session.accountId || current?.token != session.token) throw IOException("Account changed")
        return page
    }

    private fun fieldNames(raw: String): List<String> {
        val names = JSONArray(raw)
        return List(names.length()) { names.getString(it) }
    }

    private suspend fun pushDocuments(session: Session) {
        if (session.accountId <= 0) return
        val owner = session.accountOwner
        for (item in documents(owner, "pending=1")) {
            exchange(session, AccountRequest(item.kind, session.accountId, key = item.key, value = item.value,
                time = item.time, fields = item.fields?.let(::fieldNames)))
            history.writableDatabase.execSQL(
                "UPDATE account_state SET pending=0, fields=NULL WHERE owner=? AND kind=? AND ref=? AND changed=? AND value=?",
                arrayOf<Any>(owner, item.kind, item.key, item.time, item.value),
            )
        }
    }

    private suspend fun acceptDocuments(session: Session, page: AccountPage) = edits.withLock {
        val owner = session.accountOwner
        history.writableDatabase.transaction {
            delete("account_state", "owner=? AND pending=0", arrayOf(owner))
            fun insert(kind: String, key: String, value: String, time: Long) {
                if (value.isNotEmpty() && value.length <= 1_500_000) execSQL(
                    "INSERT OR IGNORE INTO account_state VALUES(?,?,?,?,?,0,NULL)", arrayOf<Any>(owner, kind, key, value, time),
                )
            }
            insert("preferences", "", page.preferences, page.preferencesTime)
            insert("playback", "", page.playback, page.playbackTime)
            for (value in page.recent) {
                val item = runCatching { JSONObject(value) }.getOrNull() ?: continue
                insert("recent", item.optString("key"), value, item.optLong("time"))
            }
        }
        changes.update { it + 1 }
    }

    /** Pull on login, foreground, library refresh and after an offline batch is acknowledged. */
    suspend fun sync(session: Session): Boolean = withContext(Dispatchers.IO) {
        if (session.accountId <= 0) return@withContext false
        safely {
            lock.withLock {
                safely { pushDocuments(session) }
                val owner = session.accountOwner
                val (cursor, count) = history.cursor(owner)
                var after = cursor
                val incoming = mutableListOf<AccountPlay>()
                var page = exchange(session, AccountRequest("sync", session.accountId, after))
                acceptDocuments(session, page)
                fun needsReset() = cursor > 0 && !page.more && page.total != count + incoming.size + page.plays.size
                var reset = false
                while (true) {
                    if (!reset && needsReset()) {
                        incoming.clear()
                        after = 0
                        reset = true
                    } else {
                        incoming.addAll(page.plays)
                        if (!page.more) break
                        val next = page.plays.last().id
                        check(next > after)
                        after = next
                    }
                    page = exchange(session, AccountRequest("sync", session.accountId, after))
                }
                // Older web plays have metadata but no ID. Only use unambiguous library matches.
                if (incoming.any { it.track.isEmpty() }) {
                    val tracks = db.tracks().observeAll().first().groupBy { it.title.lowercase() }
                    for ((index, row) in incoming.withIndex()) {
                        if (row.track.isNotEmpty() || row.title.isBlank()) continue
                        val match = tracks[row.title.lowercase()].orEmpty().singleOrNull {
                            (row.album.isBlank() || it.album.equals(row.album, true)) &&
                                (it.artist.equals(row.artist, true) || it.albumArtist.equals(row.artist, true))
                        }
                        if (match != null) incoming[index] = row.copy(track = match.id)
                    }
                }
                if (current?.token == session.token) history.applyPlays(owner, incoming, reset)
            }
        }
    }

    suspend fun send(session: Session, listen: PendingListen): Int = try {
        exchange(session, AccountRequest("listen", session.accountId, play = listen.playId,
            track = listen.trackId, started = listen.playedAt))
        200
    } catch (e: HttpException) {
        if (e.code() == 403) 401 else e.code()
    }
}
