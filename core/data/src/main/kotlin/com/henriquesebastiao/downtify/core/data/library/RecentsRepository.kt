package com.henriquesebastiao.downtify.core.data.library

import com.henriquesebastiao.downtify.core.data.listens.AccountSync
import com.henriquesebastiao.downtify.core.model.PlaybackContext
import com.henriquesebastiao.downtify.core.model.PlaybackContextType
import com.henriquesebastiao.downtify.core.model.RecentContext
import com.henriquesebastiao.downtify.core.network.session.Session
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONObject

/** Recently opened contexts follow the listener, independently of counted plays. */
@Singleton
class RecentsRepository @Inject constructor(private val account: AccountSync) {
    fun recents(limit: Int = 6, owner: String? = null): Flow<List<RecentContext>> = account.values("recent", owner).map { rows ->
        rows.take(limit).mapNotNull { value ->
            runCatching {
                val row = JSONObject(value)
                RecentContext(PlaybackContextType.valueOf(row.getString("type")), row.getString("id"),
                    row.getString("title"), row.optString("cover").ifBlank { null }, row.getLong("time"))
            }.getOrNull()
        }
    }

    suspend fun record(session: Session, context: PlaybackContext, coverTrackId: String?, now: Long = System.currentTimeMillis()) {
        val key = "${context.type.name}:${context.refId}"
        account.edit(session, "recent", key, now) {
            JSONObject().put("key", key).put("type", context.type.name).put("id", context.refId)
                .put("title", context.title).put("cover", coverTrackId).put("time", now).toString()
        }
    }
}
