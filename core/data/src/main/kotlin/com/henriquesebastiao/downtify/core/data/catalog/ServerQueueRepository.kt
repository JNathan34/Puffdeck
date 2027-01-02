package com.henriquesebastiao.downtify.core.data.catalog

import android.util.Log
import com.henriquesebastiao.downtify.core.data.ServerResult
import com.henriquesebastiao.downtify.core.data.callServer
import com.henriquesebastiao.downtify.core.network.AccountStorage
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.longOrNull
import com.henriquesebastiao.downtify.core.model.ServerJob
import com.henriquesebastiao.downtify.core.model.ServerJobStatus
import com.henriquesebastiao.downtify.core.model.ServerQueueSummary
import com.henriquesebastiao.downtify.core.network.ApiFactory
import com.henriquesebastiao.downtify.core.network.CatalogJson
import com.henriquesebastiao.downtify.core.network.live.LiveEvent
import com.henriquesebastiao.downtify.core.network.session.SessionStore
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import retrofit2.HttpException

/**
 * The server's download queue (`GET /api/queue`), kept fresh by the
 * WebSocket's progress messages. Only retry the signed-in account's failures.
 */
@Singleton
class ServerQueueRepository @Inject constructor(private val sessions: SessionStore, private val apis: ApiFactory) {
    private val state = MutableStateFlow<Map<String, ServerJob>>(emptyMap())

    /** By song id, in the server's order. */
    val jobs: StateFlow<Map<String, ServerJob>> = state.asStateFlow()

    fun summary(): ServerQueueSummary = ServerQueueSummary.of(state.value.values.toList())

    suspend fun refresh() {
        val session = sessions.current ?: return
        try {
            val rows = personal(apis.createWeb(session.baseUrl).queue(), session.accountId)
            if (sessions.current == session) state.value = CatalogJson.jobs(rows).associateBy { it.songId }
        } catch (e: IOException) {
            Log.d(TAG, "Queue not refreshed", e)
        } catch (e: HttpException) {
            Log.d(TAG, "Queue refused: ${e.code()}")
        }
    }

    // Older servers return every user's queue to administrators.
    internal fun personal(rows: JsonArray, accountId: Long) = JsonArray(rows.filter { row ->
        val users = (row as? JsonObject)?.get("user_ids") as? JsonArray
        users == null || users.any { (it as? JsonPrimitive)?.longOrNull == accountId }
    })

    suspend fun storage(): AccountStorage? {
        val session = sessions.current ?: return null
        val result = callServer(sessions, apis) { it.accountStorage() }
        return (result as? ServerResult.Ok)?.value?.takeIf { sessions.current == session }
    }

    suspend fun retry(ids: Set<String>): ServerResult<Int> {
        val session = sessions.current ?: return ServerResult.Unreachable
        val result = callServer(sessions, apis) { api ->
            val rows = personal(api.queue(), session.accountId)
            val songs = rows.mapNotNull { element ->
                val row = element as? JsonObject ?: return@mapNotNull null
                val job = CatalogJson.job(row) ?: return@mapNotNull null
                if (job.songId !in ids || job.status != ServerJobStatus.Error) return@mapNotNull null
                (row["song"] as? JsonObject)?.let(CatalogJson::song)
            }.distinctBy { it.id }
            if (songs.isEmpty() || sessions.current != session) return@callServer 0
            val response = api.retryBatch(session, CatalogJson.batch(songs, null))
            if (!response.isSuccessful) throw HttpException(response)
            songs.size
        }
        if (sessions.current == session) refresh()
        return result
    }

    /** Applies a WebSocket message; true when the whole queue should be fetched again. */
    fun onEvent(event: LiveEvent): Boolean = when (event) {
        is LiveEvent.DownloadProgress -> {
            var known = false
            state.update { jobs ->
                val previous = jobs[event.job.songId]
                known = previous != null
                // Admin sockets also receive other users’ events. Verify new jobs via GET first.
                if (previous == null) return@update jobs
                // Keep the queue row's details; the message carries status and progress.
                val merged = previous.copy(
                    status = event.job.status,
                    progress = event.job.progress,
                    message = event.job.message,
                    filename = event.job.filename.ifBlank {
                        if (event.job.status == ServerJobStatus.Done) previous.filename else ""
                    },
                )
                jobs + (event.job.songId to merged)
            }
            !known
        }

        LiveEvent.QueueReload -> true

        else -> false
    }

    /** Forgets the queue (unpaired, another server). */
    fun clear() {
        state.value = emptyMap()
    }

    private companion object {
        const val TAG = "ServerQueue"
    }
}
