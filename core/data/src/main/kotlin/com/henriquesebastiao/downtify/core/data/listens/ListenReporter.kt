package com.henriquesebastiao.downtify.core.data.listens

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.henriquesebastiao.downtify.core.data.db.DowntifyDatabase
import com.henriquesebastiao.downtify.core.network.session.Session
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.update
import com.henriquesebastiao.downtify.core.data.playback.playbackOwner
import com.henriquesebastiao.downtify.core.network.ApiFactory
import com.henriquesebastiao.downtify.core.network.dto.ListenRequest
import com.henriquesebastiao.downtify.core.network.session.SessionStore
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.Instant
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Plays to report: queued with an account owner first, then
 * sent by [ListenReportWorker] once there's a connection — so plays made
 * offline are reported later, with the time they happened.
 */
@Singleton
class ListenReporter @Inject constructor(
    @ApplicationContext private val context: Context,
    private val db: DowntifyDatabase,
    private val sessions: SessionStore,
    private val apis: ApiFactory,
    private val history: ListeningHistory,
    private val accounts: AccountSync,
) {
    suspend fun lastTrack(owner: String): com.henriquesebastiao.downtify.core.model.Track? {
        val session = sessions.current?.takeIf { it.playbackOwner == owner } ?: return null
        val id = history.lastSong(session.accountOwner) ?: return null
        return db.tracks().byId(id)?.toModel()?.takeIf { sessions.current?.playbackOwner == owner }
    }

    val current get() = sessions.current

    suspend fun syncAccount() {
        sessions.current?.let { accounts.sync(it) }
    }

    suspend fun report(session: Session, trackId: String, playId: String, playedAt: Instant) {
        if (sessions.current?.token != session.token) return
        val track = db.tracks().byId(trackId)?.toModel() ?: return
        if (sessions.current?.token != session.token) return
        history.record(session.accountOwner, playId, playedAt.toEpochMilli(), track)
        schedule()
    }

    /** Queues a run of the worker (after the current one, if it's running). */
    fun schedule() {
        val request = OneTimeWorkRequestBuilder<ListenReportWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, BACKOFF_SECONDS, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(WORK_NAME, ExistingWorkPolicy.APPEND_OR_REPLACE, request)
    }

    internal suspend fun flush(): ListenFlusher.Result = withContext(Dispatchers.IO) {
        sessions.ensureLoaded()
        val session = sessions.current ?: return@withContext ListenFlusher.Result.Stopped
        val owner = session.accountOwner
        // Never drain the old pending_listens table. Its rows have no proof of ownership.
        val store = object : PendingListenStore {
            override suspend fun oldest(limit: Int) = history.pending(owner).take(limit)
            override suspend fun remove(playId: String) {
                history.writableDatabase.execSQL(
                    "UPDATE listens SET serverId=0 WHERE owner=? AND play=? AND serverId IS NULL",
                    arrayOf(owner, playId),
                )
            }
        }
        var sent = false
        val sender = ListenSender { listen ->
            if (sessions.current?.token != session.token) return@ListenSender 401
            val status = if (session.accountId > 0) accounts.send(session, listen)
                else apis.create(session.baseUrl).reportListen(
                    ListenRequest(listen.trackId, listen.playId, listen.playedAt), session,
                ).code()
            if (status in 200..299) sent = true
            else if (status in 400..499 && status !in setOf(401, 408, 429)) {
                // A permanently rejected play must not become part of the account's history.
                history.writableDatabase.delete("listens", "owner=? AND play=? AND serverId IS NULL",
                    arrayOf(owner, listen.playId))
                history.revision.update { it + 1 }
            }
            status
        }
        val result = ListenFlusher(store, sender).flush()
        if (sent) accounts.sync(session)
        result
    }

    private companion object {
        const val WORK_NAME = "listen-reports"
        const val BACKOFF_SECONDS = 30L
    }
}
