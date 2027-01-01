package com.henriquesebastiao.downtify.feature.settings

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.henriquesebastiao.downtify.core.network.session.SessionStore
import com.henriquesebastiao.downtify.core.player.AudioOutputs
import com.henriquesebastiao.downtify.core.player.GlassesProfile
import com.henriquesebastiao.downtify.core.player.OutputState
import com.henriquesebastiao.downtify.core.player.GlassesControls
import com.henriquesebastiao.downtify.core.player.PlayerController
import com.meta.wearable.dat.core.Wearables
import com.meta.wearable.dat.core.registration.RegistrationRequest
import com.meta.wearable.dat.core.selectors.AutoDeviceSelector
import com.meta.wearable.dat.core.selectors.SpecificDeviceSelector
import com.meta.wearable.dat.core.session.DeviceSessionState
import com.meta.wearable.dat.core.types.*
import com.meta.wearable.dat.inputs.addInputs
import com.meta.wearable.dat.inputs.removeInputs
import com.meta.wearable.dat.inputs.types.*
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

internal data class MetaStatus(
    val linked: Boolean = false,
    val pending: Boolean = false,
    val name: String = "",
    val connected: Boolean = false,
    val battery: Int? = null,
    val remote: RemoteState = RemoteState.Off,
    val message: String = "",
)

internal enum class RemoteState { Off, Starting, Ready }

internal fun Context.nearbyGranted() = Build.VERSION.SDK_INT < 31 ||
    checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED

private class LinkError(val detail: String) : Exception(detail)
private fun <T, E : DatError> DatResult<T, E>.checked(context: Context): T =
    fold({ it }, { error, _ -> throw LinkError(error.getLocalizedDescription(context)) })

internal val supportsMeta: Boolean get() = Build.VERSION.SDK_INT >= 29 &&
    Build.SUPPORTED_ABIS.firstOrNull() == "arm64-v8a"

/** Reject a mirrored event and any gesture that the remote has not requested. */
internal class CaptureHolds {
    private var last: Long? = null

    fun accept(event: InputEvent, active: Boolean): Boolean {
        if (!active || event !is InputEvent.Capture || event.source != InputSource.CAPTURE_BUTTON ||
            event.pressType != CapturePressType.HOLD || last == event.timestampMs) return false
        last = event.timestampMs
        return true
    }
}

/** Bound to this one session. Route metadata changes must not extend a pause. */
internal fun CoroutineScope.guardRemote(
    ownerPresent: Flow<Boolean>, route: Flow<OutputState>, controls: Flow<GlassesProfile>,
    name: String, outputId: Int,
) {
    launch {
        ownerPresent.first { !it }
        this@guardRemote.cancel()
    }
    launch {
        combine(route, controls) { state, current ->
            val routing = state.playing && (state.pending || state.routed == null)
            current.name == name && current.connected(state.devices)?.id == outputId &&
                !(state.failed && state.failedDevice == outputId) && (routing || current.active(state))
        }.first { !it }
        this@guardRemote.cancel()
    }
    launch {
        route.map { it.playing }.distinctUntilChanged().collectLatest { playing ->
            if (!playing) {
                delay(120_000)
                this@guardRemote.cancel()
            }
        }
    }
}

/** Created on demand by the host activity. Registration and Bluetooth routing are separate. */
@RequiresApi(29)
@HiltViewModel
internal class MetaRemote @Inject constructor(
    @ApplicationContext private val app: Context,
    private val sessions: SessionStore,
    private val player: PlayerController,
) : ViewModel() {
    private val preferences = app.getSharedPreferences("wearables", Context.MODE_PRIVATE)
    var status by mutableStateOf(MetaStatus())
        private set
    private var initialized = false
    private var observation: Job? = null
    private var request: Job? = null
    private var remote: Job? = null
    private var selected: DeviceIdentifier? = null
    private var visible = false
    val registrations = MetaRegistrations()
    val requests = GlassesRequests(app, sessions, player, viewModelScope) {
        !status.pending && remote?.isCompleted != false && app.nearbyGranted()
    }

    suspend fun onVoiceLaunch(): Boolean {
        // The activity is already open. Only an opted-in user can start a separate music request.
        requests.onVoiceLaunch()
        return true
    }

    fun initialize(): Boolean = app.nearbyGranted() && prepareSdk()

    // DAT must be initialized to recognize an incoming request, even before the
    // wearer has granted Nearby devices. Only the confirmed flow uses Bluetooth.
    private fun prepareSdk(): Boolean {
        if (initialized) return true
        try {
            Wearables.initialize(app).onFailure { error, _ ->
                if (error != WearablesError.ALREADY_INITIALIZED) throw LinkError(error.getLocalizedDescription(app))
            }
            initialized = true
        } catch (error: Exception) {
            status = status.copy(message = (error as? LinkError)?.detail ?: "Couldn’t start Meta AI. Check the app and retry.")
        } catch (_: LinkageError) {
            status = status.copy(message = "Meta AI is unavailable on this phone.")
        }
        return initialized
    }

    fun enter() {
        visible = true
        if (!app.nearbyGranted()) {
            stopRemote()
            requests.disable()
            status = MetaStatus()
        } else if (preferences.getBoolean("requested", false) && initialize()) observe()
    }

    fun leave() {
        visible = false
        stopObservingIfIdle()
    }

    private fun stopObservingIfIdle() {
        if (!visible && !status.pending && status.remote == RemoteState.Off) {
            observation?.cancel()
            observation = null
        }
    }

    private fun observe() {
        if (observation?.isActive == true) return
        observation = viewModelScope.launch {
            val selector = AutoDeviceSelector()
            launch {
                Wearables.registrationErrorStream.collect {
                    finishRequest(it.getLocalizedDescription(app))
                }
            }
            combine(Wearables.registrationState, selector.activeDeviceFlow(), Wearables.devices) { state, active, devices ->
                state to (active ?: devices.singleOrNull())
            }.distinctUntilChanged().collectLatest { (state, identifier) ->
                val linked = state == RegistrationState.REGISTERED
                status = status.copy(linked = linked, connected = false, name = "", battery = null)
                val id = identifier.takeIf { linked }
                if (selected != id || !linked) stopRemote()
                selected = id
                if ((linked && !unlinking) || (state == RegistrationState.AVAILABLE && unlinking)) {
                    if (!linked) {
                        preferences.edit().remove("requested").apply()
                        requests.disable()
                    }
                    if (status.pending) finishRequest("")
                }
                if (id == null) return@collectLatest
                // The device list often precedes the corresponding metadata flow.
                var metadata = Wearables.devicesMetadata[id]
                while (metadata == null) {
                    delay(500)
                    metadata = Wearables.devicesMetadata[id]
                }
                metadata.collect { device ->
                    val online = device.linkState == LinkState.CONNECTED
                    status = status.copy(name = device.name, connected = online,
                        battery = device.batteryLevel.takeIf { online && it in 0..100 })
                    if (!online || device.hingeState == HingeState.CLOSED || device.donState == DonState.DOFFED) stopRemote()
                }
            }
        }
    }

    private var unlinking = false

    fun handleRegistration(intent: Intent): Boolean {
        if (!prepareSdk()) return false
        return try {
            Wearables.handleIntent(intent) { registrations.offer(it, status.pending) }
                .fold({ it }, { error, _ ->
                    status = status.copy(message = error.getLocalizedDescription(app))
                    true // A rejected registration is never a playback or sign-in request.
                })
        } catch (_: Exception) {
            false
        }
    }

    fun confirmRegistration(incoming: RegistrationRequest, activity: Activity) {
        if (status.pending || activity.isFinishing || activity.isDestroyed || !initialize()) {
            registrations.cancel(incoming)
            return
        }
        if (registrations.take(incoming)) beginRegistration(activity, remove = false, incoming = incoming)
    }

    override fun onCleared() {
        registrations.pending?.let(registrations::cancel)
        super.onCleared()
    }

    fun register(activity: Activity, remove: Boolean = false) {
        if (registrations.pending != null || status.pending || !initialize()) return
        beginRegistration(activity, remove, incoming = null)
    }

    private fun beginRegistration(activity: Activity, remove: Boolean, incoming: RegistrationRequest?) {
        unlinking = remove
        requests.disable()
        stopRemote()
        observe()
        if (incoming == null && status.linked != remove) return
        preferences.edit().putBoolean("requested", true).apply()
        status = status.copy(pending = true, message = "")
        request = viewModelScope.launch {
            delay(90_000)
            finishRequest("Meta AI hasn’t confirmed. Open Meta AI and try again.")
        }
        try {
            when {
                incoming != null -> {
                    val result = incoming.continueRegistration(activity)
                    result.onFailure { error, _ -> finishRequest(error.getLocalizedDescription(app)) }
                    if (result.isSuccess && Wearables.registrationState.value == RegistrationState.REGISTERED) {
                        finishRequest("")
                    }
                }
                remove -> Wearables.startUnregistration(activity)
                else -> Wearables.startRegistration(activity)
            }
        } catch (_: Exception) {
            finishRequest("Check Meta AI and try again.")
        }
    }

    private fun finishRequest(reason: String) {
        request?.cancel()
        request = null
        status = status.copy(pending = false, message = reason)
        stopObservingIfIdle()
    }

    fun stopRemote() {
        remote?.cancel()
    }

    fun startRemote() {
        val id = selected ?: return
        val owner = sessions.current?.token ?: return
        if (requests.busy || remote?.isCompleted == false || !status.connected || !app.nearbyGranted()) return
        val profile = GlassesControls.profile.value
        val output = profile.connected(AudioOutputs.state.value.devices) ?: return
        if (AudioOutputs.state.value.playing && !profile.active(AudioOutputs.state.value)) {
            status = status.copy(message = "Switch audio to your glasses first.")
            return
        }
        if (!AudioOutputs.state.value.playing) {
            AudioOutputs.choose(output.id)
            if (!profile.active(AudioOutputs.state.value)) {
                status = status.copy(message = "Choose your glasses in Audio output and retry.")
                return
            }
        }
        status = status.copy(remote = RemoteState.Starting, message = "")
        remote = viewModelScope.launch(start = CoroutineStart.LAZY) {
            try {
                runButtonSession(app, id, onReady = { status = status.copy(remote = RemoteState.Ready) },
                    watch = {
                        guardRemote(sessions.session.map { it?.token == owner }, AudioOutputs.state,
                            GlassesControls.profile, profile.name, output.id)
                    },
                    onHold = {
                        if (sessions.current?.token == owner && app.nearbyGranted() &&
                            profile.active(AudioOutputs.state.value) && !player.inRoom) {
                            val ok = player.resumeOrSwitchPlaylist()
                            status = status.copy(message = if (ok) "" else "Choose a song or add another playlist first.")
                        } else status = status.copy(message = "Check the audio output and leave any listening room first.")
                    })
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Exception) {
                status = status.copy(message = (error as? LinkError)?.detail ?: "Couldn’t start the glasses remote.")
            } finally {
                status = status.copy(remote = RemoteState.Off)
                stopObservingIfIdle()
            }
        }
        remote?.start()
    }
}

/** Only the physical capture button is requested. A temple hold belongs to Meta AI. */
@RequiresApi(29)
internal suspend fun runButtonSession(
    app: Context,
    device: DeviceIdentifier,
    onReady: () -> Unit,
    watch: CoroutineScope.() -> Unit,
    onHold: suspend () -> Unit,
) {
    val session = Wearables.createSession(SpecificDeviceSelector(device)).checked(app)
    var attached = false
    try {
        coroutineScope {
            watch()
            launch { throw LinkError(session.errors.first().getLocalizedDescription(app)) }
            val inputs = withTimeoutOrNull(15_000) {
                session.start()
                val started = session.state.first {
                    it == DeviceSessionState.STARTED || it == DeviceSessionState.STOPPED || it == DeviceSessionState.PAUSED
                }
                if (started != DeviceSessionState.STARTED) throw LinkError("Put on your glasses and try again.")
                val config = InputsConfiguration(sources = setOf(InputSource.CAPTURE_BUTTON), consumeBack = false)
                val inputs = session.addInputs(config).checked(app)
                attached = true
                inputs
            } ?: throw LinkError("Glasses didn’t respond. Check the connection.")
            launch { throw LinkError(inputs.errors.filterNotNull().first().getLocalizedDescription(app)) }
            launch {
                session.state.first { it != DeviceSessionState.STARTED }
                this@coroutineScope.cancel()
            }
            withTimeoutOrNull(10_000) { inputs.state.first { it == InputsState.ACTIVE } }
                ?: throw LinkError("Button access is unavailable. Check Meta AI and the glasses firmware.")
            launch {
                inputs.state.first { it != InputsState.ACTIVE }
                this@coroutineScope.cancel()
            }
            onReady()
            val holds = CaptureHolds()
            inputs.events.collect { event ->
                val active = inputs.state.value == InputsState.ACTIVE && session.state.value == DeviceSessionState.STARTED
                if (holds.accept(event, active)) onHold()
            }
        }
    } finally {
        if (attached) runCatching { session.removeInputs() }
        runCatching { session.stop() }
    }
}
