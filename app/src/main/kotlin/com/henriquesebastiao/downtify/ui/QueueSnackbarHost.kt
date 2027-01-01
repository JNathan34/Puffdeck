package com.henriquesebastiao.downtify.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.henriquesebastiao.downtify.R
import com.henriquesebastiao.downtify.core.player.PlayerEvent
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest

@Composable
internal fun QueueSnackbarHost(
    host: SnackbarHostState,
    events: Flow<PlayerEvent>,
    onUndo: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val message = stringResource(R.string.track_added_to_queue)
    val undo = stringResource(R.string.discover_undo)
    val currentUndo = rememberUpdatedState(onUndo)
    LaunchedEffect(events, host, message, undo) {
        // A second swipe replaces the prompt immediately instead of queuing stale Undo actions.
        events.collectLatest { event ->
            if (event is PlayerEvent.RoomNotice) {
                host.currentSnackbarData?.dismiss()
                host.showSnackbar(event.message, duration = SnackbarDuration.Short)
            }
            if (event is PlayerEvent.AddedToQueue) {
                host.currentSnackbarData?.dismiss()
                val result = host.showSnackbar(message, actionLabel = undo, duration = SnackbarDuration.Short)
                if (result == SnackbarResult.ActionPerformed) currentUndo.value(event.additionId)
            }
        }
    }
    SnackbarHost(host, modifier) { data ->
        if (data.visuals.actionLabel == null) {
            Snackbar(data)
        } else {
            Snackbar(
                snackbarData = data,
                shape = RoundedCornerShape(18.dp),
                containerColor = Color(0xFF242628),
                contentColor = Color.White,
                actionColor = Color(0xFF52E39D),
            )
        }
    }
}
