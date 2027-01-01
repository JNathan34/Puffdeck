package com.henriquesebastiao.downtify.feature.player

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.henriquesebastiao.downtify.R
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
internal fun TimerDialog(remaining: Int, onDismiss: () -> Unit, onSelect: (Int) -> Unit) {
    // Snapshot once. The service continues counting down while the user edits.
    val initial = remember { remaining.takeIf { it > 0 } ?: 30 * 60 }
    val hours = rememberLazyListState(25 * 500 + initial / 3600)
    val minutes = rememberLazyListState(60 * 500 + initial / 60 % 60)
    val seconds = rememberLazyListState(60 * 500 + initial % 60)
    val duration = hours.centerIndex() % 25 * 3600 +
        minutes.centerIndex() % 60 * 60 + seconds.centerIndex() % 60
    val moving = hours.isScrollInProgress || minutes.isScrollInProgress || seconds.isScrollInProgress
    val colors = MaterialTheme.colorScheme
    BackHandler(onBack = onDismiss)
    Box(Modifier.fillMaxSize().semantics { dialog() }, contentAlignment = Alignment.Center) {
        Box(
            Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.58f))
                .clickable(interactionSource = null, indication = null, onClick = onDismiss),
        )
        Surface(
            modifier = Modifier.padding(16.dp).widthIn(max = 380.dp).fillMaxWidth(),
            shape = RoundedCornerShape(32.dp),
            color = colors.surfaceContainer,
        ) {
            Column(
                Modifier.verticalScroll(rememberScrollState()).padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(painterResource(R.drawable.ic_player_sleep), null, tint = colors.primary)
                    Text(stringResource(R.string.sleep_timer), style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold)
                }
                Spacer(Modifier.height(20.dp))
                val labels = listOf(stringResource(R.string.timer_hours), stringResource(R.string.timer_minutes),
                    stringResource(R.string.timer_seconds))
                Row {
                    labels.forEach { label ->
                        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                            Text(label, style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
                BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    val rowHeight = WheelStep
                    Box(Modifier.fillMaxWidth().height(rowHeight).background(colors.primaryContainer, RoundedCornerShape(16.dp)))
                    listOf(-1, 1).forEach { sign ->
                        Text(":", Modifier.offset(x = maxWidth / 6 * sign, y = (-2).dp),
                            color = colors.onPrimaryContainer, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    }
                    Row {
                        Wheel(hours, 25, labels[0], Modifier.weight(1f))
                        Wheel(minutes, 60, labels[1], Modifier.weight(1f))
                        Wheel(seconds, 60, labels[2], Modifier.weight(1f))
                    }
                }
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    FilledTonalButton(onClick = onDismiss, modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                        contentPadding = PaddingValues(8.dp)) {
                        Text(stringResource(if (remaining > 0) R.string.action_close else R.string.action_cancel))
                    }
                    Button(onClick = { onSelect(duration) }, enabled = !moving && duration > 0,
                        modifier = Modifier.weight(1.25f).heightIn(min = 48.dp), contentPadding = PaddingValues(8.dp)) {
                        Text(stringResource(R.string.timer_start))
                    }
                }
                if (remaining > 0) {
                    TextButton(onClick = { onSelect(0) }) { Text(stringResource(R.string.timer_stop)) }
                }
            }
        }
    }
}

private val WheelStep = 48.dp

@Composable
private fun LazyListState.centerIndex(): Int {
    val pixels = with(LocalDensity.current) { WheelStep.roundToPx() }
    val index by remember(this, pixels) {
        derivedStateOf { firstVisibleItemIndex + (firstVisibleItemScrollOffset.toFloat() / pixels).roundToInt() }
    }
    return index
}

@Composable
private fun Wheel(state: LazyListState, count: Int, label: String, modifier: Modifier) {
    val scope = rememberCoroutineScope()
    val step = WheelStep
    val pixels = with(LocalDensity.current) { step.roundToPx() }
    val selected = state.centerIndex()
    val value = selected % count
    val colors = MaterialTheme.colorScheme
    LazyColumn(
        state = state,
        modifier = modifier.height(step * 5).clearAndSetSemantics {
            contentDescription = label
            stateDescription = value.toString()
            progressBarRangeInfo = ProgressBarRangeInfo(value.toFloat(), 0f..(count - 1f), count - 2)
            setProgress { target ->
                val newValue = target.roundToInt().coerceIn(0, count - 1)
                scope.launch { state.scrollToItem(count * 500 + newValue) }
                true
            }
        },
        contentPadding = PaddingValues(vertical = step * 2),
        flingBehavior = rememberSnapFlingBehavior(state),
    ) {
        items(count * 1000) { index ->
            Box(
                Modifier.fillMaxWidth().height(step)
                    .clickable(interactionSource = null, indication = null) {
                        scope.launch { state.animateScrollToItem(index) }
                    }.graphicsLayer {
                        val offset = index - state.firstVisibleItemIndex - state.firstVisibleItemScrollOffset.toFloat() / pixels
                        val distance = abs(offset).coerceAtMost(2.5f)
                        alpha = (1f - 0.39f * distance).coerceAtLeast(0f)
                        scaleX = 1f - 0.13f * distance
                        scaleY = scaleX
                        rotationX = -offset * 16f
                    },
                contentAlignment = Alignment.Center,
            ) {
                Text((index % count).toString().padStart(2, '0'),
                    fontSize = 28.sp, lineHeight = 32.sp, fontWeight = FontWeight.SemiBold,
                    color = if (index == selected) colors.onPrimaryContainer else colors.onSurface)
            }
        }
    }
}
