package com.henriquesebastiao.downtify.feature.social

import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.henriquesebastiao.downtify.core.data.library.LibraryRepository
import com.henriquesebastiao.downtify.core.data.library.RecentsRepository
import com.henriquesebastiao.downtify.core.data.session.ServerRepository
import com.henriquesebastiao.downtify.core.model.PlaybackContext
import com.henriquesebastiao.downtify.core.model.PlaybackContextType
import com.henriquesebastiao.downtify.core.model.Track
import com.henriquesebastiao.downtify.core.network.ApiFactory
import com.henriquesebastiao.downtify.core.network.FriendPresence
import com.henriquesebastiao.downtify.core.network.ProfileActivity
import com.henriquesebastiao.downtify.core.data.listens.Listening
import com.henriquesebastiao.downtify.core.data.listens.ListeningHistory
import com.henriquesebastiao.downtify.core.data.listens.AccountSync
import com.henriquesebastiao.downtify.core.data.listens.accountOwner
import com.henriquesebastiao.downtify.core.network.RoomInvitation
import com.henriquesebastiao.downtify.core.network.SocialCommand
import com.henriquesebastiao.downtify.core.network.SocialState
import com.henriquesebastiao.downtify.core.network.SocialProfile
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import com.henriquesebastiao.downtify.core.player.PlayerController
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import retrofit2.HttpException

@HiltViewModel
class SocialViewModel @Inject constructor(
    private val server: ServerRepository,
    private val factory: ApiFactory,
    private val alerts: SocialAlerts,
    private val history: ListeningHistory,
    private val accounts: AccountSync,
    private val repository: LibraryRepository,
    recent: RecentsRepository,
    private val player: PlayerController,
) : ViewModel() {
    val library = repository.library
    val playlists = repository.playlists
    internal suspend fun refreshSharedCollections() { repository.sync() }
    val recents = recent.recents(24).stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val playback = player.state
    var mine by mutableStateOf<SocialProfile?>(null)
        private set
    internal fun accountChanged(name: String, username: String) {
        mine = mine?.copy(name = name, handle = username)
    }

    var visiting by mutableStateOf<Pair<Int, SocialProfile>?>(null)
        private set
    var friends by mutableStateOf<SocialState?>(null)
        private set
    internal var presence by mutableStateOf<Map<Int, FriendPresence>>(emptyMap())
        private set
    internal var profileActivity by mutableStateOf<ProfileActivity?>(null)
        private set
    private var viewedPeer = 0
    internal fun viewingProfile(peer: Int) {
        viewedPeer = peer
        profileActivity = null
    }

    internal fun clearPresence() {
        presence = emptyMap()
        profileActivity = null
    }
    var invitations by mutableStateOf<List<RoomInvitation>>(emptyList())
        private set
    private var inviteRevision = 0
    internal var requestedChat by mutableStateOf(0)
    internal var visibleChat by mutableStateOf(0)
        private set

    internal fun reading(peer: Int) {
        visibleChat = peer
        alerts.reading(peer)
    }
    var room by mutableStateOf<SocialState?>(null)
        private set
    var message by mutableStateOf("")
        private set
    var roomMessage by mutableStateOf("")
        private set
    var roomNotice by mutableStateOf("")
        private set
    var busy by mutableStateOf(false)
        private set
    private var request: Job? = null
    private var loop: Job? = null
    private val api get() = factory.puffdeck(checkNotNull(server.session.value).baseUrl)

    init {
        viewModelScope.launch {
            var owner = server.session.value?.token
            server.session.collectLatest {
                if (owner != it?.token) {
                    owner = it?.token
                    requestedChat = 0
                    reading(0)
                    request?.cancel()
                    stopRoom()
                    invitations = emptyList()
                    inviteRevision++
                    mine = null
                    visiting = null
                    roomMessage = ""
                    friends = null
                    clearPresence()
                    message = ""
                }
                if (it != null && mine == null) {
                    // Loading the drawer must not block playback or show errors on older servers.
                    try {
                        val profile = api.command(SocialCommand("profile")).profile
                        if (mine == null) mine = profile
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        // Opening the profile retries and shows the error there.
                    }
                }
            }
        }
    }

    private fun submit(
        fallback: String,
        feature: String = "",
        forRoom: Boolean = false,
        readOnly: Boolean = false,
        block: suspend () -> Unit,
    ) {
        if (busy) return
        busy = true
        if (forRoom) roomMessage = "" else message = ""
        request = viewModelScope.launch {
            try {
                try {
                    block()
                } catch (error: HttpException) {
                    if (feature.isEmpty() || error.code() !in accessErrors) throw error
                    val supported = try {
                        factory.create(checkNotNull(server.session.value).baseUrl).serverInfo().capabilities.social
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        null
                    }
                    // A read may have hit the previous deployment. Never replay writes or room starts.
                    if (supported == true && readOnly) {
                        block()
                    } else {
                        val reason = socialAccessMessage(error.code(), supported, feature)
                        if (forRoom) roomMessage = reason else message = reason
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                val status = (error as? HttpException)?.code() ?: 0
                val explanation = when (status) {
                    401 -> "Sign in again to use this feature."
                    in accessErrors -> if (feature.isEmpty()) fallback else {
                        socialAccessMessage(status, true, feature)
                    }
                    413 -> "Try a smaller picture or a shorter GIF with fewer frames."
                    429 -> "The server is busy. Try saving again in a moment."
                    422 -> if (forRoom) fallback else "Check your profile details and photos, then try again."
                    409 -> "This room is full or already in use."
                    else -> fallback
                }
                if (forRoom) roomMessage = explanation else message = explanation
            } finally {
                busy = false
            }
        }
    }

    fun clearRoomMessage() {
        roomMessage = ""
    }

    fun clearMessage() {
        message = ""
    }

    suspend fun refreshAccount() {
        server.session.value?.let { accounts.sync(it) }
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    fun listeningStats(days: Int) = server.session.map { it?.accountOwner }.distinctUntilChanged()
        .flatMapLatest { owner ->
            if (owner == null) flowOf(null)
            else history.reports(owner, days).onStart<Listening?> { emit(null) }
        }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    fun leaderboard(days: Int) = server.session.flatMapLatest { session ->
        kotlinx.coroutines.flow.flow<List<com.henriquesebastiao.downtify.core.network.Leader>?> {
            emit(null)
            if (session != null) {
                val offset = java.time.OffsetDateTime.now().offset.totalSeconds / 60
                val result = factory.puffdeck(session.baseUrl).command(
                    SocialCommand("leaderboard", days = days, offsetMinutes = offset)
                )
                if (session == server.session.value) emit(checkNotNull(result.leaderboard))
            }
        }
    }

    internal val chatOwner get() = checkNotNull(server.session.value).accountOwner
    internal fun friendApi() = api

    internal suspend fun refreshThreads() {
        if (busy) return
        val previous = friends
        val session = server.session.value ?: return
        val updated = api.command(SocialCommand("friends"))
        if (!busy && previous === friends && session == server.session.value) friends = updated
    }

    fun social(action: String = "friends", peer: Int = 0, track: String = "") =
        submit(
            if (action == "invite") "Could not send the request. Try searching again." else "Could not refresh friends. Check your connection.",
            if (action == "friends") "Friends" else "",
            readOnly = action == "friends",
        ) {
            friends = api.command(SocialCommand(action, peer = peer, track = track))
            mine = mine?.copy(friends = friends?.people.orEmpty().count { it.state == "friend" })
            if (action == "friends" && mine == null) {
                try {
                    mine = api.command(SocialCommand("profile")).profile
                } catch (_: HttpException) {
                    // Legacy companions can still exchange songs.
                }
            }
            if (action == "send") message = "Song sent"
        }

    fun removeFriend(peer: Int, done: () -> Unit) = submit("Could not remove friend. Try again.") {
        friends = api.command(SocialCommand("remove", peer = peer))
        presence = presence - peer
        viewingProfile(0)
        visiting = null
        mine = mine?.copy(friends = friends?.people.orEmpty().count { it.state == "friend" })
        done()
    }

    fun loadProfile(peer: Int) = submit(
        if (peer == 0) "Could not load your profile." else "Could not open this profile. Refresh your friends list.",
        if (peer == 0) "Profiles" else "",
        readOnly = true,
    ) {
        visiting = null
        val response = api.command(SocialCommand("profile", peer = peer, foreground = peer > 0))
        val profile = response.profile
        if (peer == viewedPeer) profileActivity = response.profileActivity?.takeIf { it.id == peer }
        if (profile == null) message = "The server returned no profile. Try again."
        else if (peer == 0) mine = profile else visiting = peer to profile
    }

    fun saveProfile(draft: SocialProfile, saved: () -> Unit) = submit("Changes were not saved. Try again.") {
        val clean = draft.copy(name = draft.name.trim(), bio = draft.bio.trim(), totals = null)
        mine = checkNotNull(api.command(SocialCommand("update_profile", profile = clean)).profile)
        saved()
    }

    fun playChatSong(track: Track) {
        if (playback.value.track?.id == track.id) player.togglePlayPause() else play(track)
    }

    fun play(track: Track) = playPins(listOf(track), 0)

    fun playPins(tracks: List<Track>, index: Int) {
        player.play(tracks, index, PlaybackContext(PlaybackContextType.Songs, "", ""))
    }

    internal suspend fun refreshInvitations() {
        if (busy) return
        val owner = server.session.value ?: return
        val revision = inviteRevision
        val target = viewedPeer
        val inbox = api.command(SocialCommand("room_inbox", foreground = true, peer = target))
        if (server.session.value != owner || inviteRevision != revision) return
        invitations = inbox.invitations
        presence = inbox.presence.associateBy { it.id }
        if (target == viewedPeer) profileActivity = inbox.profileActivity?.takeIf { it.id == target }
        alerts.update(owner, inbox)
        try {
            api.confirmDelivery(inbox)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // The next inbox response will include any outstanding acknowledgements.
        }
    }

    fun decline(roomId: String) = submit("Couldn’t decline this invitation.", forRoom = true) {
        try {
            api.command(SocialCommand("room_decline", roomId))
        } catch (error: HttpException) {
            if (error.code() != 404) throw error
        }
        inviteRevision++
        invitations = invitations.filterNot { it.roomId == roomId }
        alerts.resolved(roomId)
    }

    fun inviteFriend(peer: Int, cancel: Boolean) = submit("Couldn’t update this invitation. Check your friendship and try again.", forRoom = true) {
        val current = room?.takeIf { it.host } ?: return@submit
        val result = api.command(SocialCommand(if (cancel) "room_cancel" else "room_invite", current.roomId, peer))
        inviteRevision++
        room = room?.takeIf { it.roomId == current.roomId }?.copy(invited = result.invited) ?: return@submit
    }

    private fun pulse(action: String, roomId: String, ack: Int): SocialCommand {
        val state = playback.value
        return SocialCommand(
            action, roomId, track = state.track?.id.orEmpty(), position = state.positionMs.coerceIn(0L, 604800000L),
            playing = state.isPlaying, queue = state.upNext.take(12).map { it.trackId }, ack = ack,
            supportsPlayNow = true,
        )
    }

    fun startRoom(roomId: String = "") = enterRoom(roomId) {}

    internal fun joinFromChat(roomId: String, peer: Int, open: () -> Unit) = enterRoom(roomId) {
        if (visibleChat == peer) open()
    }

    private fun enterRoom(roomId: String, joinedFromChat: () -> Unit) = submit(
        if (roomId.isBlank()) "Couldn’t start a room. Update Simply Sound Server and try again."
        else "This invitation is no longer available. Ask your friend to invite you again.",
        forRoom = true,
    ) {
        if (room != null) return@submit
        val host = roomId.isEmpty()
        val first = if (host) pulse("room_host", "", 0) else SocialCommand("room_join", roomId)
        val joined = try {
            api.command(first)
        } catch (error: HttpException) {
            if (!host && error.code() in setOf(403, 404)) {
                alerts.resolved(roomId)
                inviteRevision++
                invitations = invitations.filterNot { it.roomId == roomId }
            }
            throw error
        }
        check(joined.roomId.isNotBlank() && joined.host == host)
        if (!host) alerts.resolved(roomId)
        inviteRevision++
        invitations = invitations.filterNot { it.roomId == roomId }
        room = joined
        player.enterRoom(if (host) null else { track, playNow -> requestSong(joined.roomId, track, playNow) })
        roomNotice = ""
        joinedFromChat()
        loop = viewModelScope.launch {
            var ack = 0
            var lastTrack = ""
            var wasPlaying = false
            var failures = 0
            var polls = 0
            while (isActive) {
                try {
                    val previous = room ?: break
                    val revision = inviteRevision
                    val command = if (host) pulse("pulse", joined.roomId, ack) else SocialCommand("poll", joined.roomId)
                    val start = SystemClock.elapsedRealtime()
                    // Refresh photos every 30 seconds even when membership is unchanged.
                    val current = api.command(command.copy(roster = if (++polls % 20 == 0) 0 else previous.roster))
                    val latency = (SystemClock.elapsedRealtime() - start) / 2
                    if (room?.roomId != joined.roomId || current.roomId != joined.roomId) break
                    room = current.copy(
                        members = current.members.ifEmpty { previous.members },
                        invited = if (inviteRevision == revision) current.invited else room?.invited.orEmpty(),
                    )
                    failures = 0
                    roomNotice = ""
                    if (host) {
                        for (entry in current.pending) {
                            if (entry.id <= ack) continue
                            val song = library.value?.byId?.get(entry.track)
                            val accepted = when {
                                song == null -> false
                                entry.playNow -> player.playFromRoom(song)
                                else -> player.enqueueFromRoom(song)
                            }
                            if (!accepted) {
                                roomNotice = "A requested song is unavailable in your library."
                            }
                            ack = entry.id
                        }
                        // Publish the new playback and acknowledge requests straight away.
                        if (ack > command.ack) continue
                    } else {
                        val song = library.value?.byId?.get(current.track)
                        if (song == null) {
                            if (playback.value.isPlaying) player.pause()
                            roomNotice = if (current.track.isBlank()) "Waiting for the host to choose a song."
                            else "Waiting for a song available in your library."
                            lastTrack = ""
                            wasPlaying = false
                        } else {
                            val following = player.followRoom(song, current.position + latency, current.playing, lastTrack, wasPlaying)
                            if (!following) {
                                stopRoom()
                                roomMessage = "You left the room after changing local playback."
                                break
                            }
                            lastTrack = song.id
                            wasPlaying = current.playing
                        }
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    failures++
                    if ((error as? HttpException)?.code() in listOf(403, 404) || failures >= 3) {
                        if (!host && wasPlaying) player.pause()
                        stopRoom()
                        roomMessage = "Room ended or connection lost."
                        break
                    }
                    roomNotice = "Reconnecting…"
                }
                delay(1500)
            }
        }
    }

    // Taps and queue additions must retain their order even during an invite or profile refresh.
    private val songRequests = Mutex()
    private fun requestSong(id: String, track: Track, playNow: Boolean) {
        viewModelScope.launch {
            songRequests.withLock {
                if (room?.roomId != id) return@withLock
                val feedback = try {
                    api.command(SocialCommand(if (playNow) "play_now" else "add", id, track = track.id))
                    if (playNow) "Requested in room · ${track.displayTitle}" else "Added to room queue · ${track.displayTitle}"
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    "Couldn’t send this song. Check the room connection and host version."
                }
                if (room?.roomId == id) player.roomNotice(feedback)
            }
        }
    }

    fun leave() {
        val current = room ?: return
        if (!current.host) player.pause()
        stopRoom()
        submit("Disconnected locally. The server will expire the session.", forRoom = true) {
            api.command(SocialCommand("leave", current.roomId))
        }
    }

    private fun stopRoom() {
        loop?.cancel()
        loop = null
        room = null
        roomNotice = ""
        player.inRoom = false
    }

    override fun onCleared() = stopRoom()
}

private val accessErrors = setOf(400, 403, 404, 405)

internal fun socialAccessMessage(status: Int, supported: Boolean?, feature: String): String = when {
    supported == false -> "This server has social features disabled. Individual accounts must be enabled."
    status == 400 -> "The server rejected the request for $feature (400). Try again."
    status == 403 -> "Access to $feature was denied (403). Check which server and account you\u2019re using."
    supported == true -> "The server supports $feature, but the request failed ($status). Try again."
    else -> "$feature is unavailable at this server address ($status). Check the address in Settings."
}
