package com.henriquesebastiao.downtify.ui.common

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import com.henriquesebastiao.downtify.R
import com.henriquesebastiao.downtify.core.designsystem.component.DowntifyIcons
import com.henriquesebastiao.downtify.core.designsystem.theme.Spacing

internal val LocalSwipeToQueueEnabled = compositionLocalOf { false }

/**
 * Swipe a song to the right to add it to the queue, as in Spotify. The row
 * springs back once the swipe passes the threshold; nothing is dismissed.
 */
@Composable
fun SwipeToQueue(
    onAddToQueue: () -> Unit,
    modifier: Modifier = Modifier,
    shape: Shape = RectangleShape,
    content: @Composable RowScope.() -> Unit,
) {
    // SwipeToDismissBox claims both directions even with only one anchor enabled.
    // Leave opposite swipes for the surrounding pager and vertical drags for the list.
    val sign = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1 else 1
    val haptics = LocalHapticFeedback.current
    val enqueue by rememberUpdatedState(onAddToQueue)
    var drag by remember { mutableFloatStateOf(0f) }
    val offset by animateFloatAsState(drag, if (drag == 0f) spring(dampingRatio = 1f) else snap(), label = "Queue swipe")
    Box(modifier.clip(shape).pointerInput(sign, haptics) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val start = awaitHorizontalTouchSlopOrCancellation(down.id) { change, over ->
                if (over * sign > 0) change.consume()
            } ?: return@awaitEachGesture
            fun distance(x: Float) = ((x - down.position.x) * sign).coerceIn(0f, size.width.toFloat())
            drag = distance(start.position.x)
            try {
                val released = horizontalDrag(start.id) { change ->
                    drag = distance(change.position.x)
                    change.consume()
                }
                if (released && drag >= 56.dp.toPx()) {
                    haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                    enqueue()
                }
            } finally {
                drag = 0f
            }
        }
    }) {
        if (offset > 0f) {
            // Some song rows are transparent. Paint only the revealed strip.
            Row(
                Modifier.matchParentSize().drawWithContent {
                    val left = if (sign == 1) 0f else size.width - offset
                    clipRect(left = left, right = left + offset) { this@drawWithContent.drawContent() }
                }.background(MaterialTheme.colorScheme.primary).padding(horizontal = Spacing.xl),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(painterResource(DowntifyIcons.AddToQueue), null, tint = MaterialTheme.colorScheme.onPrimary)
                Text(stringResource(R.string.track_add_to_queue), Modifier.padding(horizontal = Spacing.sm),
                    style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onPrimary)
            }
        }
        Row(Modifier.offset { IntOffset(offset.roundToInt(), 0) }, content = content)
    }
}

/** Swipe a queue row to the left to take it out of the queue. */
@Composable
fun SwipeToRemove(
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
    shape: Shape = RectangleShape,
    content: @Composable RowScope.() -> Unit,
) {
    val state = rememberSwipeToDismissBoxState()
    val haptics = LocalHapticFeedback.current
    SwipeToDismissBox(
        state = state,
        backgroundContent = {
            if (state.dismissDirection == SwipeToDismissBoxValue.EndToStart) {
                Row(
                    Modifier.fillMaxSize().background(MaterialTheme.colorScheme.errorContainer, shape)
                        .padding(horizontal = Spacing.xl),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(painterResource(DowntifyIcons.Delete), null, tint = MaterialTheme.colorScheme.onErrorContainer)
                    Text(
                        stringResource(R.string.player_queue_remove),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(horizontal = Spacing.sm),
                    )
                }
            }
        },
        enableDismissFromStartToEnd = false,
        enableDismissFromEndToStart = true,
        onDismiss = { value ->
            if (value == SwipeToDismissBoxValue.EndToStart) {
                haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                onRemove()
            }
        },
        modifier = modifier,
        content = content,
    )
}
