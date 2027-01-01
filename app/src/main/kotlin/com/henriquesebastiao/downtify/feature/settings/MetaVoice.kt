package com.henriquesebastiao.downtify.feature.settings

import android.content.Intent
import androidx.annotation.MainThread
import com.henriquesebastiao.downtify.BuildConfig
import com.meta.wearable.dat.core.Wearables
import com.meta.wearable.dat.core.selectors.AutoDeviceSelector
import com.meta.wearable.dat.core.voiceinvocations.VoiceInvocationsStream
import com.meta.wearable.dat.core.voiceinvocations.isVoiceInvocationsIntent
import com.meta.wearable.dat.core.voiceinvocations.startVoiceInvocationsStream
import com.meta.wearable.dat.core.voiceinvocations.types.actions.LaunchApp
import com.meta.wearable.dat.core.voiceinvocations.types.actions.ResponseHandle
import java.util.WeakHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** An intent only opens the stream. A verified LaunchApp action is not a transport command. */
internal object MetaVoice {
    private val window by lazy {
        VoiceWindow(CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)) {
            Wearables.startVoiceInvocationsStream(AutoDeviceSelector())
        }
    }

    @MainThread
    fun handle(intent: Intent, onLaunch: suspend () -> Boolean): Boolean {
        if (!BuildConfig.META_BETA || !isVoiceInvocationsIntent(intent)) return false
        window.listen(onLaunch)
        return true
    }
}

/** A single short-lived stream survives activity recreation and overlapping warm launches. */
internal class VoiceWindow(
    private val scope: CoroutineScope,
    private val open: () -> VoiceInvocationsStream,
) {
    private var collector: Job? = null
    private var expiry: Job? = null
    private var action: (suspend () -> Boolean)? = null
    private var responding = false

    @MainThread
    fun listen(onLaunch: suspend () -> Boolean) {
        action = onLaunch
        if (collector?.isActive != true) {
            collector = scope.launch {
                try {
                    open().use { stream ->
                        val handled = WeakHashMap<ResponseHandle, Unit>()
                        stream.invocations.collect { request ->
                            if (request !is LaunchApp || handled.put(request.responseHandle, Unit) != null) return@collect
                            expiry?.cancel()
                            responding = true
                            answer(request.responseHandle)
                            responding = false
                            expireWhenIdle()
                        }
                    }
                } catch (_: Exception) {
                    // Registration or the glasses connection may disappear during launch.
                    currentCoroutineContext().ensureActive()
                } finally {
                    action = null
                    responding = false
                    expiry?.cancel()
                }
            }
        }
        if (!responding && collector?.isActive == true) expireWhenIdle()
    }

    private fun expireWhenIdle() {
        expiry?.cancel()
        expiry = scope.launch {
            delay(15_000)
            collector?.cancel()
        }
    }

    private suspend fun answer(handle: ResponseHandle) {
        val opened = try {
            withTimeoutOrNull(10_000) { action?.invoke() } == true
        } catch (_: Exception) {
            currentCoroutineContext().ensureActive()
            false
        }
        // Never retry an action when only the reply failed to reach the glasses.
        try {
            withTimeoutOrNull(3_000) {
                if (opened) handle.sendSuccess(null) else handle.sendFailure(null)
            }
        } catch (_: Exception) {
            currentCoroutineContext().ensureActive()
        }
    }
}
