package com.henriquesebastiao.downtify.feature.social

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import com.henriquesebastiao.downtify.core.data.listens.ActivitySeries
import com.henriquesebastiao.downtify.core.data.listens.Interval
import java.text.NumberFormat
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

@Composable
internal fun ListeningChart(series: ActivitySeries) {
    val counts = series.counts
    if (counts.isEmpty()) return
    val peak = counts.maxOf { it.plays }.coerceAtLeast(1)
    var focus by remember(series) { mutableIntStateOf(counts.indexOfLast { it.plays == peak }.coerceAtLeast(0)) }
    val colors = MaterialTheme.colorScheme
    val title = when (series.interval) {
        Interval.Day -> "Daily plays"
        Interval.Month -> "Monthly plays"
        Interval.Year -> "Yearly plays"
    }
    val current = counts[focus]
    val format = DateTimeFormatter.ofPattern(when (series.interval) {
        Interval.Day -> "d MMM"
        Interval.Month -> "MMM yyyy"
        Interval.Year -> "yyyy"
    })
    val amount = NumberFormat.getIntegerInstance().format(current.plays)
    val caption = "${current.date.format(format)} · ${amount} ${if (current.plays == 1) "play" else "plays"}"
    val short = counts.size == 7 && series.interval == Interval.Day
    val evenlySpaced = short || counts.size <= 3 || (series.interval == Interval.Year && counts.size <= 6)
    val labels = if (evenlySpaced) counts.indices.toList() else listOf(0, counts.lastIndex / 2, counts.lastIndex).distinct()
    fun select(x: Float, width: Int) {
        focus = (x / width.coerceAtLeast(1) * counts.size).toInt().coerceIn(counts.indices)
    }
    Column(Modifier.widthIn(max = 600.dp).fillMaxWidth().padding(top = 20.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween) {
            Text(title, Modifier.weight(1f).padding(end = 4.dp), style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold)
            Row(Modifier.weight(1.42f, fill = false), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Canvas(Modifier.size(7.dp)) { drawCircle(colors.primary) }
                Text(caption, style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant,
                    autoSize = TextAutoSize.StepBased(11.sp, 14.sp), maxLines = 1)
            }
        }
        Canvas(
            Modifier.fillMaxWidth().padding(top = 12.dp).height(90.dp)
                .semantics {
                    contentDescription = title
                    stateDescription = caption
                    progressBarRangeInfo = ProgressBarRangeInfo(focus.toFloat(), 0f..counts.lastIndex.toFloat(),
                        (counts.size - 2).coerceAtLeast(0))
                    setProgress {
                        val previous = focus
                        focus = it.roundToInt().coerceIn(counts.indices)
                        previous != focus
                    }
                }
                .pointerInput(series) { detectTapGestures { select(it.x, size.width) } }
                .pointerInput(series) {
                    detectHorizontalDragGestures { change, _ -> select(change.position.x, size.width) }
                },
        ) {
            val step = size.width / counts.size
            val width = (step * if (short) 0.53f else 0.68f).coerceAtMost(32.dp.toPx())
            val muted = lerp(colors.surfaceContainer, colors.primary, 0.55f)
            val line = colors.outlineVariant.copy(alpha = 0.45f)
            for (level in 0..2) {
                val y = size.height * level / 3
                drawLine(line, Offset(0f, y), Offset(size.width, y),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 4.dp.toPx())))
            }
            counts.forEachIndexed { index, day ->
                val height = (size.height * day.plays / peak).coerceAtLeast(3.dp.toPx())
                val tint = when {
                    index == focus -> colors.primary
                    day.plays == 0 -> colors.outlineVariant
                    else -> muted
                }
                drawRoundRect(
                    tint, topLeft = Offset((index + 0.5f) * step - width / 2, size.height - height),
                    size = Size(width, height), cornerRadius = CornerRadius(width / 2),
                )
                if (index == focus) {
                    val x = (index + 0.5f) * step
                    drawLine(colors.primary, Offset(x - width / 2, size.height + 3.dp.toPx()),
                        Offset(x + width / 2, size.height + 3.dp.toPx()), strokeWidth = 1.5.dp.toPx())
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            labels.forEach { index ->
                val date = counts[index].date
                Text(if (short) date.format(DateTimeFormatter.ofPattern("EEE")) else date.format(format),
                    modifier = if (evenlySpaced) Modifier.weight(1f) else Modifier,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}
