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
    var friends by mutableStateOf<SocialState?>(null)
        private set
    var room by mutableStateOf<SocialState?>(null)
        private set
    var message by mutableStateOf("")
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
            server.session.collect {
                if (owner != it?.token) {
                    owner = it?.token
                    request?.cancel()
                    stopRoom()
                    stats = null
                    friends = null
                    message = ""
                }
            }
        }
    }

    private fun submit(fallback: String, block: suspend () -> Unit) {
        if (busy) return
        busy = true
        message = ""
        request = viewModelScope.launch {
            try {
                block()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                message = when ((error as? HttpException)?.code()) {
                    403 -> "Check your account and sharing permissions."
                    409 -> "This room is full or already in use."
                    else -> fallback
                }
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
        submit(if (action == "invite") "Check the friend code." else "Check your connection and the Simply Sound companion.") {
            friends = api.command(SocialCommand(action, code.trim(), peer, track))
            if (action == "send") message = "Song sent"
        }

    fun play(track: Track) {
        player.play(listOf(track), 0, PlaybackContext(PlaybackContextType.Songs, "", ""))
    }

    private fun pulse(action: String, code: String, ack: Int): SocialCommand {
        val state = playback.value
        return SocialCommand(
            action, code, track = state.track?.id.orEmpty(), position = state.positionMs,
            playing = state.isPlaying, queue = state.upNext.take(12).map { it.trackId }, ack = ack,
        )
    }

    fun start(host: Boolean, code: String) = submit("Check the room code and the Simply Sound companion connection.") {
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
                            if (wasPlaying) player.pause()
                            roomNotice = "Waiting for a song available in your library."
                            lastTrack = ""
                            wasPlaying = false
                        } else {
                            val following = player.followRoom(song, current.position + latency, current.playing, lastTrack, wasPlaying)
                            if (!following) {
                                stopRoom()
                                message = "You left the room after changing local playback."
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
                        message = "Room ended or connection lost."
                        break
                    }
                    roomNotice = "Reconnecting…"
                }
                delay(1500)
            }
        }
    }

    fun add(track: Track) = submit("Could not add this track. Check the room connection.") {
        val current = room ?: return@submit
        api.command(SocialCommand("add", current.code, track = track.id))
        message = "Requested " + track.displayTitle
    }

    fun leave() {
        val current = room ?: return
        if (!current.host) player.pause()
        stopRoom()
        submit("Disconnected locally. The server will expire the session.") {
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
