package com.henriquesebastiao.downtify

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.henriquesebastiao.downtify.core.data.session.ServerRepository
import com.henriquesebastiao.downtify.core.data.settings.SettingsRepository
import com.henriquesebastiao.downtify.core.data.settings.UserSettings
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface AppState {
    data object Loading : AppState
    data object SignedOut : AppState
    data class SignedIn(val baseUrl: String, val serverName: String) : AppState
}

@HiltViewModel
class MainViewModel @Inject constructor(private val server: ServerRepository, settings: SettingsRepository) :
    ViewModel() {
    val openPlayer = MutableStateFlow(false)
    internal val chatTarget = MutableStateFlow<com.henriquesebastiao.downtify.feature.social.ChatTarget?>(null)
    internal val browserScan = MutableStateFlow<String?>(null)
    internal val signedInSession = server.session

    internal suspend fun browserLogin(
        session: com.henriquesebastiao.downtify.core.network.session.Session,
        scan: String,
        action: String,
    ) = server.browserLogin(session, scan, action)

    private val loaded = MutableStateFlow(false)

    val settings: StateFlow<UserSettings?> = settings.settings
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val appState: StateFlow<AppState> = combine(loaded, serverSession()) { isLoaded, session ->
        when {
            !isLoaded -> AppState.Loading
            session == null -> AppState.SignedOut
            else -> AppState.SignedIn(session.baseUrl, session.serverName)
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, AppState.Loading)

    init {
        viewModelScope.launch {
            server.ensureLoaded()
            loaded.value = true
        }
    }

    /** Keep the splash screen until the session and settings are read (a few ms). */
    val isReady: Boolean get() = appState.value != AppState.Loading && settings.value != null

    private fun serverSession() = flow {
        server.ensureLoaded()
        emitAll(server.session)
    }
}
