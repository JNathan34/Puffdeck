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
import com.henriquesebastiao.downtify.core.data.listens.Listening
import com.henriquesebastiao.downtify.core.data.listens.ListeningHistory
import com.henriquesebastiao.downtify.core.data.playback.playbackOwner
import com.henriquesebastiao.downtify.core.network.SocialCommand
import com.henriquesebastiao.downtify.core.network.SocialState
import com.henriquesebastiao.downtify.core.network.SocialProfile
import kotlinx.coroutines.flow.collectLatest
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
import retrofit2.HttpException

@HiltViewModel
class SocialViewModel @Inject constructor(
    private val server: ServerRepository,
    private val factory: ApiFactory,
    private val history: ListeningHistory,
    repository: LibraryRepository,
    recent: RecentsRepository,
    private val player: PlayerController,
) : ViewModel() {
    val library = repository.library
    val recents = recent.recents(24).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val playback = player.state
    var stats by mutableStateOf<Listening?>(null)
        private set
    var mine by mutableStateOf<SocialProfile?>(null)
        private set
    var visiting by mutableStateOf<Pair<Int, SocialProfile>?>(null)
        private set
    var friends by mutableStateOf<SocialState?>(null)
        private set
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
                    request?.cancel()
                    stopRoom()
                    mine = null
                    visiting = null
                    roomMessage = ""
                    stats = null
                    friends = null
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

    private fun submit(fallback: String, feature: String = "", forRoom: Boolean = false, block: suspend () -> Unit) {
        if (busy) return
        busy = true
        if (forRoom) roomMessage = "" else message = ""
        request = viewModelScope.launch {
            try {
                block()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                val explanation = when ((error as? HttpException)?.code()) {
                    401 -> "Sign in again to use this feature."
                    400, 403, 404, 405 -> if (feature.isNotEmpty()) {
                        "$feature needs a newer Simply Sound Server. Ask the server owner to update it."
                    } else fallback
                    413 -> "The server could not accept this photo. Try a smaller image."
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

    fun clearMessage() {
        message = ""
    }

    fun loadStats(days: Int) = submit("Could not read the listening history on this phone.") {
        stats = null
        stats = history.report(checkNotNull(server.session.value).playbackOwner, days)
    }

    fun social(action: String = "friends", code: String = "", peer: Int = 0, track: String = "") =
        submit(
            if (action == "invite") "Check the friend code and try again." else "Could not refresh friends. Check your connection.",
            if (action == "friends") "Sharing music" else "",
        ) {
            friends = api.command(SocialCommand(action, code.trim(), peer, track))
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
        visiting = null
        mine = mine?.copy(friends = friends?.people.orEmpty().count { it.state == "friend" })
        done()
    }

    fun loadProfile(peer: Int) = submit(
        if (peer == 0) "Could not load your profile." else "Could not open this profile. Refresh your friends list.",
        if (peer == 0) "Your profile" else "",
    ) {
        visiting = null
        val profile = api.command(SocialCommand("profile", peer = peer)).profile
        if (profile == null) message = "Profiles need a newer Simply Sound Server."
        else if (peer == 0) mine = profile else visiting = peer to profile
    }

    fun saveProfile(draft: SocialProfile, saved: () -> Unit) = submit("Changes were not saved. Try again.") {
        val clean = draft.copy(name = draft.name.trim(), bio = draft.bio.trim())
        mine = checkNotNull(api.command(SocialCommand("update_profile", profile = clean)).profile)
        saved()
    }

    fun play(track: Track) {
        player.play(listOf(track), 0, PlaybackContext(PlaybackContextType.Songs, "", ""))
    }

    private fun pulse(action: String, code: String, ack: Int): SocialCommand {
        val state = playback.value
        return SocialCommand(
            action, code, track = state.track?.id.orEmpty(), position = state.positionMs.coerceIn(0L, 604800000L),
            playing = state.isPlaying, queue = state.upNext.take(12).map { it.trackId }, ack = ack,
        )
    }

    fun start(host: Boolean, code: String) = submit(
        if (host) "Could not start a room. Check your connection." else "Check the room code and make sure the host is still connected.",
        if (host) "Listening together" else "", forRoom = true,
    ) {
        val first = if (host) pulse("host", "", 0) else SocialCommand("join", code.trim())
        val joined = api.command(first)
        room = joined
        player.inRoom = true
        roomNotice = ""
        loop = viewModelScope.launch {
            var ack = 0
            var lastTrack = ""
            var wasPlaying = false
            var failures = 0
            while (isActive) {
                try {
                    val command = if (host) pulse("pulse", joined.code, ack) else SocialCommand("poll", joined.code)
                    val start = SystemClock.elapsedRealtime()
                    val current = api.command(command)
                    val latency = (SystemClock.elapsedRealtime() - start) / 2
                    room = current
                    failures = 0
                    roomNotice = ""
                    if (host) {
                        for (entry in current.pending) {
                            if (entry.id <= ack) continue
                            val song = library.value?.byId?.get(entry.track)
                            if (song == null || !player.enqueueFromRoom(song)) {
                                roomNotice = "A requested song is unavailable in your library."
                            }
                            ack = entry.id
                        }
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

    fun add(track: Track) = submit("Could not add this track. Check the room connection.", forRoom = true) {
        val current = room ?: return@submit
        if (current.host && playback.value.track == null) {
            play(track)
            return@submit
        }
        api.command(SocialCommand("add", current.code, track = track.id))
        roomMessage = "Requested " + track.displayTitle
    }

    fun leave() {
        val current = room ?: return
        if (!current.host) player.pause()
        stopRoom()
        submit("Disconnected locally. The server will expire the session.", forRoom = true) {
            api.command(SocialCommand("leave", current.code))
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
