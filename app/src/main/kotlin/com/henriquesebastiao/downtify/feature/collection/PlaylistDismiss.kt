package com.henriquesebastiao.downtify.feature.collection

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs

@Composable
internal fun Modifier.playlistDismiss(list: LazyListState, headerHeight: () -> Int, onBack: () -> Unit): Modifier {
    val close by rememberUpdatedState(onBack)
    val header by rememberUpdatedState(headerHeight)
    val scope = rememberCoroutineScope()
    var offset by remember { mutableFloatStateOf(0f) }
    var settling by remember { mutableStateOf<Job?>(null) }
    // Keep the input plane still as the sheet moves. Decide who owns each
    // gesture on touch-down so scrolling back to the first song never closes it.
    return pointerInput(list) {
        awaitEachGesture {
            val down = awaitFirstDown(pass = PointerEventPass.Initial)
            if (down.position.y >= header() && list.canScrollBackward) return@awaitEachGesture
            val velocity = VelocityTracker()
            velocity.addPosition(down.uptimeMillis, down.position)
            val slop = viewConfiguration.touchSlop
            var dragging = false
            var start = 0f
            var dismiss = false
            try {
                while (true) {
                    val change = awaitPointerEvent(PointerEventPass.Initial).changes.singleOrNull() ?: break
                    if (change.id != down.id || change.isConsumed) break
                    val delta = change.position - down.position
                    velocity.addPosition(change.uptimeMillis, change.position)
                    if (!change.pressed) {
                        if (dragging) {
                            change.consume()
                            val speed = velocity.calculateVelocity().y
                            val distance = minOf(size.height * .22f, 160.dp.toPx())
                            dismiss = speed > -650.dp.toPx() && (offset >= distance ||
                                (offset > 36.dp.toPx() && speed > 950.dp.toPx()))
                        }
                        break
                    }
                    if (!dragging) {
                        if (abs(delta.x) > slop || delta.y < -slop) break
                        if (delta.y <= slop) continue
                        settling?.cancel()
                        start = offset
                        dragging = true
                    }
                    change.consume()
                    offset = (start + delta.y - slop).coerceIn(0f, size.height.toFloat())
                }
            } finally {
                if (dragging) {
                    // Navigation handles the return animation to the original cover tile.
                    if (dismiss) close()
                    else settling = scope.launch {
                        animate(offset, 0f, animationSpec = spring(dampingRatio = 1f, stiffness = 480f)) { value, _ ->
                            offset = value
                        }
                    }
                }
            }
        }
    }.graphicsLayer {
        val progress = (offset / size.height.coerceAtLeast(1f) * 2f).coerceIn(0f, 1f)
        translationY = offset
        scaleX = 1f - .06f * progress
        scaleY = scaleX
        clip = offset > 0f
        shape = RoundedCornerShape(32.dp * progress)
    }
}
