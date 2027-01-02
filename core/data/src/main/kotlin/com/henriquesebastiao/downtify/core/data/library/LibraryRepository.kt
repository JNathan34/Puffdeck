package com.henriquesebastiao.downtify.core.data.library

import android.util.Log
import android.util.LruCache
import androidx.room.withTransaction
import com.henriquesebastiao.downtify.core.data.db.DowntifyDatabase
import com.henriquesebastiao.downtify.core.data.db.LikeEntity
import com.henriquesebastiao.downtify.core.data.db.LyricsOffsetEntity
import com.henriquesebastiao.downtify.core.data.db.PlaylistEntity
import com.henriquesebastiao.downtify.core.data.di.ApplicationScope
import com.henriquesebastiao.downtify.core.data.listens.AccountSync
import org.json.JSONObject
import com.henriquesebastiao.downtify.core.data.sync.LibraryLocalStore
import com.henriquesebastiao.downtify.core.data.sync.LibraryRemote
import com.henriquesebastiao.downtify.core.data.sync.LibrarySyncer
import com.henriquesebastiao.downtify.core.data.sync.SyncOutcome
import com.henriquesebastiao.downtify.core.model.Lyrics
import com.henriquesebastiao.downtify.core.model.LyricsTiming
import com.henriquesebastiao.downtify.core.model.Playlist
import com.henriquesebastiao.downtify.core.network.ApiFactory
import com.henriquesebastiao.downtify.core.network.DowntifyApi
import com.henriquesebastiao.downtify.core.network.dto.LikeRequest
import com.henriquesebastiao.downtify.core.network.dto.CreatePlaylistRequest
import com.henriquesebastiao.downtify.core.network.dto.AddPlaylistTracksRequest
import com.henriquesebastiao.downtify.core.network.dto.PlaylistFavoriteRequest
import com.henriquesebastiao.downtify.core.network.session.SessionStore
import javax.inject.Inject
import javax.inject.Singleton
import com.henriquesebastiao.downtify.core.network.dto.PlaylistDto
import com.henriquesebastiao.downtify.core.network.dto.PlaylistTitle
import com.henriquesebastiao.downtify.core.network.dto.PlaylistSharing
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import com.henriquesebastiao.downtify.core.model.PlaylistImport
import com.henriquesebastiao.downtify.core.network.session.Session
import com.henriquesebastiao.downtify.core.network.session.cacheOwner
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.withContext
import retrofit2.HttpException

sealed interface SyncStatus {
    data object Idle : SyncStatus
    data object Syncing : SyncStatus
    data class Failed(val offline: Boolean) : SyncStatus
}

/** The synced library, playlists and likes, and keeping them in step with the server. */
// Server calls here fail soft: any error leaves the local library as it was.
@Suppress("TooGenericExceptionCaught")
@Singleton
class LibraryRepository @Inject constructor(
    private val db: DowntifyDatabase,
    private val store: LibraryLocalStore,
    private val sessions: SessionStore,
    private val apis: ApiFactory,
    @ApplicationScope scope: CoroutineScope,
    private val account: AccountSync? = null,
    val localMusic: LocalMusic? = null,
) {
    private val deviceTracks = localMusic?.tracks?.stateIn(scope, SharingStarted.Eagerly, emptyList())
        ?: MutableStateFlow(emptyList())

    /** Null until the database was read once. */
    val library: StateFlow<LibrarySnapshot?> = db.tracks().observeAll()
        .distinctUntilChanged()
        .combine(deviceTracks) { rows, local -> LibrarySnapshot(rows.map { it.toModel() } + local) }
        .flowOn(Dispatchers.Default)
        .stateIn(scope, SharingStarted.Eagerly, null)

    // Keep the server's transient queue state out of the offline playlist database.
    private val imports = MutableStateFlow<Pair<String, Map<String, PlaylistImport>>?>(null)
    private val syncMutex = Mutex()
    private val playlistMutex = Mutex()
    val playlists: StateFlow<List<Playlist>> = db.playlists().observeAll()
        .combine(imports) { rows, current ->
            val reports = current?.takeIf { it.first == sessions.current?.cacheOwner }?.second
            rows.map { row -> row.toModel().copy(importProgress = reports?.get(row.name)) }
        }
        .combine(deviceTracks) { lists, local ->
            lists.map { list ->
                val extra = local.filter { list.name in it.playlists }.map { it.id }
                if (extra.isEmpty()) list else list.copy(trackIds = list.trackIds + extra)
            }
        }
        .stateIn(scope, SharingStarted.Eagerly, emptyList())

    /** Liked track ids, most recently liked first. */
    val likedIds: StateFlow<List<String>> = db.likes().observeIds()
        .stateIn(scope, SharingStarted.Eagerly, emptyList())

    private val status = MutableStateFlow<SyncStatus>(SyncStatus.Idle)
    val syncStatus: StateFlow<SyncStatus> = status.asStateFlow()
    private val successful = MutableStateFlow(0L)
    val successfulSync: StateFlow<Long> = successful.asStateFlow()

    private val lyricsCache = LruCache<String, Lyrics>(LYRICS_CACHE_SIZE)

    private fun api(): DowntifyApi? = sessions.current?.let { apis.create(it.baseUrl) }

    /**
     * Pulls the library feed, then playlists and likes. [refresh] asks the server
     * to rescan its folder now (pull to refresh). Returns false when the server
     * couldn't be reached.
     */
    suspend fun sync(refresh: Boolean = false): Boolean = syncMutex.withLock {
        val session = sessions.current ?: return@withLock false
        val api = apis.create(session.baseUrl)
        status.value = SyncStatus.Syncing
        try {
            val syncer = LibrarySyncer(store, remoteFor(api, session))
            val outcome = try {
                syncer.sync(session.serverId, refresh)
            } catch (error: java.io.IOException) {
                // A slow folder scan must not leave the playlist and its counts frozen.
                if (sessions.current == session) refreshPlaylists(api, session)
                throw error
            }
            if (outcome != SyncOutcome.Unchanged) Log.i(TAG, "Library sync: $outcome")
            val lists = refreshPlaylists(api, session)
            // A playlist can change after the track delta, or gain access to tracks
            // older than the saved cursor. Repair missing references in one request.
            if (refresh && sessions.current == session) {
                val known = db.tracks().allIds().toHashSet()
                if (lists.any { list -> list.trackIds.any { it !in known } }) {
                    syncer.sync(session.serverId, full = true)
                }
            }
            if (sessions.current != session) {
                status.value = SyncStatus.Idle
                return@withLock false
            }
            refreshLikes(api)
            successful.value += 1
            status.value = SyncStatus.Idle
            true
        } catch (e: CancellationException) {
            status.value = SyncStatus.Idle
            throw e
        } catch (e: HttpException) {
            Log.w(TAG, "Library sync failed", e)
            status.value = SyncStatus.Failed(offline = false)
            false
        } catch (e: Exception) {
            Log.w(TAG, "Library sync failed", e)
            status.value = SyncStatus.Failed(offline = true)
            false
        }
    }

    suspend fun refreshLikes() {
        api()?.let { runCatching { refreshLikes(it) }.onFailure { if (it is CancellationException) throw it } }
    }

    /** Permissions can change between two visits to the picker. Never offer an imported list. */
    suspend fun editablePlaylists(): List<Playlist> {
        val session = checkNotNull(sessions.current)
        val lists = apis.create(session.baseUrl).playlists()
        check(sessions.current == session)
        return lists.filter { !it.liked && it.manual && (it.mine || it.canEditTracks) }.map { it.toModel() }
    }

    suspend fun playlistDetails(name: String): PlaylistDto {
        val session = checkNotNull(sessions.current)
        val result = apis.create(session.baseUrl).playlists().first { it.name == name }
        check(sessions.current == session)
        return result
    }

    suspend fun playlistAudience() = checkNotNull(api()).playlistAudience()

    suspend fun sharePlaylist(body: PlaylistSharing) = checkNotNull(api()).sharePlaylist(body)

    suspend fun updatePlaylist(name: String, title: String?, image: ByteArray?, reset: Boolean) {
        val session = checkNotNull(sessions.current)
        val api = apis.create(session.baseUrl)
        if (title != null) {
            val result = api.changeTitle(PlaylistTitle(name, title))
            db.withTransaction {
                check(sessions.current == session)
                val dao = db.playlists()
                dao.findByName(name)?.let { dao.upsert(listOf(it.copy(displayName = result.displayName))) }
            }
        }
        if (image != null || reset) {
            check(sessions.current == session)
            if (image != null) {
                api.uploadCover(name, image.toRequestBody("image/jpeg".toMediaType()))
            } else {
                api.resetCover(name)
            }
            check(sessions.current == session)
            refreshPlaylists(api, session)
        }
    }

    suspend fun createPlaylist(title: String): String {
        val session = checkNotNull(sessions.current)
        val result = apis.create(session.baseUrl).createPlaylist(CreatePlaylistRequest(title.trim()))
        check(sessions.current == session && result.name.isNotBlank())
        // Use the canonical name returned by the server, including any filename sanitisation.
        db.playlists().upsert(listOf(PlaylistEntity(result.name, false, result.cover, -1, result.trackIds)))
        return result.name
    }

    suspend fun addPlaylistTracks(name: String, ids: List<String>) {
        val session = checkNotNull(sessions.current)
        val (local, remote) = ids.distinct().partition { it.startsWith("device-") }
        if (remote.isEmpty()) {
            checkNotNull(localMusic).attach(session, local, name)
            return
        }
        val request = AddPlaylistTracksRequest(name, remote)
        val result = apis.create(session.baseUrl).addPlaylistTracks(request)
        check(sessions.current == session)
        db.withTransaction {
            val dao = db.playlists()
            val original = dao.findByName(name) ?: PlaylistEntity(name, false, "", -1, emptyList())
            dao.upsert(listOf(original.copy(trackIds = result.trackIds)))
        }
        if (local.isNotEmpty()) checkNotNull(localMusic).attach(session, local, name)
    }

    suspend fun setPlaylistFavorite(name: String, favorite: Boolean): Boolean {
        val session = sessions.current ?: return false
        val api = apis.create(session.baseUrl)
        return try {
            api.setPlaylistFavorite(PlaylistFavoriteRequest(name, favorite))
            if (sessions.current != session) return false
            refreshPlaylists(api, session)
            true
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            Log.w(TAG, "Could not change a playlist favorite", error)
            false
        }
    }

    /** Likes or unlikes [trackId] here at once, then on the server; undone if the server says no. */
    suspend fun setLiked(trackId: String, liked: Boolean): Boolean {
        val likes = db.likes()
        if (liked) likes.upsert(listOf(LikeEntity(trackId, (likes.minPosition() ?: 0) - 1))) else likes.delete(trackId)
        val api = api() ?: return false
        return try {
            api.setLike(LikeRequest(trackId, liked))
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Could not change the like of $trackId", e)
            runCatching { refreshLikes(api) }
            false
        }
    }

    /**
     * `{synced, plain}` lyrics, cached for the session; [Lyrics.Empty] when
     * there are none or the server can't be reached.
     */
    suspend fun lyrics(trackId: String): Lyrics {
        lyricsCache[trackId]?.let { return it }
        val api = api() ?: return Lyrics.Empty
        return try {
            withContext(Dispatchers.Default) { api.lyrics(trackId).toModel() }.also { lyricsCache.put(trackId, it) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "No lyrics for $trackId", e)
            Lyrics.Empty
        }
    }

    /** How much later than its LRC [trackId]'s synced lyrics run (0 until moved). */
    fun lyricsOffset(trackId: String): Flow<Long> =
        account?.values("preferences")?.map { values ->
            runCatching { JSONObject(values.firstOrNull() ?: "{}").optJSONObject("lyrics")?.optLong(trackId) ?: 0L }
                .getOrDefault(0L).let { LyricsTiming.clamp(it) }
        }?.distinctUntilChanged() ?: db.lyricsOffsets().observe(trackId).map { it ?: 0L }.distinctUntilChanged()

    private suspend fun saveLyricsTiming(trackId: String, shift: Long?) {
        val session = sessions.current ?: return
        account?.edit(session, "preferences") { previous ->
            val prefs = JSONObject(previous ?: "{}")
            val offsets = prefs.optJSONObject("lyrics") ?: JSONObject()
            val next = shift?.let { LyricsTiming.clamp(offsets.optLong(trackId) + it) } ?: 0L
            if (next == 0L) offsets.remove(trackId) else offsets.put(trackId, next)
            prefs.put("lyrics", offsets).toString()
        }
    }

    /** Moves [trackId]'s lyrics [byMs] later (earlier when negative), within [LyricsTiming.MAX_MS]. */
    suspend fun shiftLyrics(trackId: String, byMs: Long) {
        if (account != null) return saveLyricsTiming(trackId, byMs)
        val offsets = db.lyricsOffsets()
        // Read and write in one transaction, so quick presses add up instead of overwriting each other.
        db.withTransaction {
            val offset = LyricsTiming.clamp((offsets.get(trackId) ?: 0L) + byMs)
            if (offset == 0L) offsets.delete(trackId) else offsets.upsert(LyricsOffsetEntity(trackId, offset))
        }
    }

    /** Puts [trackId]'s lyrics back on their LRC's times. */
    suspend fun resetLyricsOffset(trackId: String) {
        if (account != null) saveLyricsTiming(trackId, null) else db.lyricsOffsets().delete(trackId)
    }

    private suspend fun refreshPlaylists(api: DowntifyApi, session: Session): List<PlaylistDto> = playlistMutex.withLock {
        if (sessions.current != session) return@withLock emptyList()
        val remote = api.playlists()
        db.withTransaction {
            if (sessions.current != session) return@withTransaction
            db.playlists().deleteAll()
            db.playlists().upsert(
                remote.mapIndexed { index, p ->
                    PlaylistEntity(
                        p.name,
                        p.liked,
                        p.coverRef,
                        index,
                        p.trackIds,
                        p.favorite == true,
                        p.displayName,
                        p.favorite != null,
                    )
                },
            )
        }
        if (sessions.current != session) return@withLock emptyList()
        val reports = try {
            if (remote.none { it.mine && !it.manual && !it.liked }) emptyMap()
            else playlistImports(remote, apis.createWeb(session.baseUrl).playlistBatches().playlists)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Older servers may not expose batch summaries. Membership still synced.
            Log.d(TAG, "Playlist progress unavailable", e)
            emptyMap()
        }
        if (sessions.current == session) imports.value = session.cacheOwner to reports
        remote
    }

    private suspend fun refreshLikes(api: DowntifyApi) {
        val owner = sessions.current ?: return
        val ids = api.likes().trackIds
        db.withTransaction {
            if (sessions.current?.token != owner.token) return@withTransaction
            db.likes().deleteAll()
            db.likes().upsert(ids.mapIndexed { index, id -> LikeEntity(id, index) })
        }
    }

    private fun remoteFor(api: DowntifyApi, session: Session) = LibraryRemote { since, refresh ->
        check(sessions.current == session)
        val response = api.library(since, if (refresh) true else null)
        check(sessions.current == session)
        when {
            response.code() == HTTP_NOT_MODIFIED -> null
            response.isSuccessful -> response.body()?.toModel() ?: error("Empty library response")
            else -> throw HttpException(response)
        }
    }

    private companion object {
        const val TAG = "LibraryRepository"
        const val HTTP_NOT_MODIFIED = 304
        const val LYRICS_CACHE_SIZE = 32
    }
}
