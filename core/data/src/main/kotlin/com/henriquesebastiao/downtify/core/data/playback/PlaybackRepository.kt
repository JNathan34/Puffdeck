package com.henriquesebastiao.downtify.core.data.playback

import android.database.sqlite.SQLiteException
import android.util.Log
import com.henriquesebastiao.downtify.core.data.listens.AccountSync
import kotlinx.coroutines.withTimeoutOrNull
import com.henriquesebastiao.downtify.core.data.db.DowntifyDatabase
import com.henriquesebastiao.downtify.core.data.di.ApplicationScope
import com.henriquesebastiao.downtify.core.model.PlaybackSnapshot
import com.henriquesebastiao.downtify.core.network.session.Session
import com.henriquesebastiao.downtify.core.network.session.SessionStore
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Owns durable playback state. Service shutdown does not cancel an already queued write. */
@Singleton
class PlaybackRepository @Inject constructor(
    db: DowntifyDatabase,
    private val sessions: SessionStore,
    @ApplicationScope scope: CoroutineScope,
    private val account: AccountSync? = null,
) {
    private val dao = db.playback()
    private val lock = Mutex()
    private data class Write(val owner: String, val snapshot: PlaybackSnapshot?, val publish: Boolean)
    private val writes = Channel<Write>(Channel.CONFLATED)
    private var previous: Pair<String, PlaybackSnapshot>? = null

    init {
        scope.launch(Dispatchers.IO) {
            sessions.ensureLoaded()
            sessions.session.map { it?.playbackOwner }.distinctUntilChanged().collect { owner ->
                lock.withLock {
                    if (owner == null || dao.readOwner()?.let { it != owner } == true) {
                        dao.clear()
                        previous = null
                    }
                }
            }
        }
        scope.launch(Dispatchers.IO) {
            for ((owner, snapshot, publish) in writes) {
                try {
                    lock.withLock {
                        val session = sessions.current?.takeIf { it.playbackOwner == owner } ?: return@withLock
                        if (snapshot == null) {
                            dao.clear()
                            previous = null
                        } else {
                            val old = previous?.takeIf { it.first == owner }?.second
                            if (old != null && sameContents(old, snapshot)) {
                                dao.checkpoint(owner, snapshot.index, snapshot.positionMs)
                            } else {
                                dao.write(PlaybackCodec.encode(owner, snapshot))
                            }
                            previous = owner to snapshot
                        }
                        if (publish) account?.edit(session, "playback") { PlaybackCodec.cloud(snapshot) }
                    }
                } catch (error: SQLiteException) {
                    Log.w("PlaybackRepository", "Could not save playback state", error)
                }
            }
        }
    }

    suspend fun load(owner: String): PlaybackSnapshot? = withContext(Dispatchers.IO) {
        val session = sessions.current?.takeIf { it.playbackOwner == owner } ?: return@withContext null
        val cached = lock.withLock { dao.read()?.takeIf { it.owner == owner }?.let(PlaybackCodec::decode) }
        if (account == null || session.accountId <= 0) return@withContext cached
        if (cached == null && account.read(session, "playback").isEmpty()) {
            withTimeoutOrNull(2_000) { account.sync(session) }
        }
        if (sessions.current?.token != session.token) return@withContext null
        val saved = account.read(session, "playback").firstOrNull() ?: return@withContext cached
        PlaybackCodec.restore(owner, saved)
    }

    /** The latest checkpoint carries the latest queue too: conflation cannot drop a queue edit. */
    fun save(owner: String, snapshot: PlaybackSnapshot?) {
        writes.trySend(Write(owner, snapshot, true))
    }

    fun saveLocal(owner: String, snapshot: PlaybackSnapshot?) {
        writes.trySend(Write(owner, snapshot, false))
    }

    private fun sameContents(old: PlaybackSnapshot, new: PlaybackSnapshot): Boolean =
        old.items === new.items && old.shuffleOrder === new.shuffleOrder && old.shuffle == new.shuffle &&
            old.repeatMode == new.repeatMode && old.speed == new.speed && old.context == new.context
}

/** A renamed account or a changed LAN/VPN address must not lose the same device's session. */
val Session.playbackOwner: String get() = "${serverId.ifBlank { baseUrl }}\u001f$deviceId"
