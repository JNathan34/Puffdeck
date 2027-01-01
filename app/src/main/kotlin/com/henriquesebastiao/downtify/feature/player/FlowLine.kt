package com.henriquesebastiao.downtify.feature.player

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.style.ResolvedTextDirection
import androidx.compose.ui.text.style.TextOverflow
import com.henriquesebastiao.downtify.core.model.LyricFlow
import com.henriquesebastiao.downtify.core.model.LyricLine
import com.henriquesebastiao.downtify.core.player.PlayerState

/** Paint over the real text layout so wrapping, ligatures and accessibility stay intact. */
@Composable
internal fun FlowLine(
    line: LyricLine,
    nextMs: Long,
    state: PlayerState,
    style: TextStyle,
    ink: Color,
    modifier: Modifier = Modifier,
    maxLines: Int = Int.MAX_VALUE,
) {
    val chunks = remember(line, nextMs) { LyricFlow.chunks(line, nextMs) }
    // The active-line timer can reach a boundary between player ticks. In that
    // case this row is already starting, even if the last tick predates it.
    val base = (state.positionMs - line.timeMs).coerceAtLeast(0L)
    val now = remember(line) { mutableLongStateOf(base) }
    val running = state.isPlaying && !state.isBuffering && state.speed > 0f
    LaunchedEffect(line, state.positionMs, running, state.speed, chunks) {
        now.longValue = base
        val end = chunks.lastOrNull()?.untilMs ?: return@LaunchedEffect
        if (!running || base >= end) return@LaunchedEffect
        // Re-anchor on every half-second tick. Don't coast indefinitely if playback stalls.
        val start = withFrameMillis { it }
        do {
            val elapsed = withFrameMillis { it } - start
            now.longValue = base + (elapsed * state.speed).toLong()
        } while (elapsed < 750 && now.longValue < end)
    }

    var layout by remember(line.text) { mutableStateOf<TextLayoutResult?>(null) }
    Text(
        line.text.ifBlank { "♪" },
        style = style,
        color = ink.copy(alpha = if (chunks.isEmpty()) 1f else 0.48f),
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
        onTextLayout = { layout = it },
        modifier = modifier.drawWithCache {
            val result = layout
            if (result == null || chunks.isEmpty()) return@drawWithCache onDrawWithContent { drawContent() }
            val limit = result.getLineEnd(result.lineCount - 1, visibleEnd = true)
            // Cache just the current range, even for a long paragraph of enhanced LRC.
            var cached = -1
            var sung = androidx.compose.ui.graphics.Path()
            var word = androidx.compose.ui.graphics.Path()
            val radius = style.fontSize.toPx() * 1.08f
            onDrawWithContent {
                val time = now.longValue
                val index = chunks.indexOfFirst { time < it.untilMs }
                val cue = chunks.getOrNull(index)
                if (cue == null || cue.start >= limit) {
                    drawText(result, color = ink)
                    return@onDrawWithContent
                }
                val end = minOf(cue.end, limit)
                if (index != cached) {
                    cached = index
                    sung = result.getPathForRange(0, cue.start)
                    word = result.getPathForRange(cue.start, end)
                }
                val fraction = ((time - cue.fromMs).toFloat() / (cue.untilMs - cue.fromMs)).coerceIn(0f, 1f)
                // Follow the measured glyphs across line breaks and right-to-left runs.
                val progress = fraction * (end - cue.start)
                val char = (cue.start + progress.toInt()).coerceAtMost(end - 1)
                val box = result.getBoundingBox(char)
                val rtl = result.getBidiRunDirection(char) == ResolvedTextDirection.Rtl
                val dx = (progress - (char - cue.start)) * box.width
                val center = Offset(if (rtl) box.right - dx else box.left + dx, box.center.y)
                if (time >= cue.fromMs) {
                    val strength = minOf(1f, fraction * 6f, (1f - fraction) * 5f)
                    val width = word.getBounds().width
                    val stretch = (width / radius * 0.76f).coerceIn(1.25f, 2.3f)
                    scale(stretch, 1f, center) {
                        drawCircle(
                            Brush.radialGradient(
                                0f to ink.copy(alpha = 0.38f * strength),
                                0.55f to ink.copy(alpha = 0.12f * strength),
                                1f to ink.copy(alpha = 0f),
                                center = center, radius = radius,
                            ),
                            radius, center,
                        )
                    }
                }
                drawContent()
                if (cue.start > 0) clipPath(sung) { drawText(result, color = ink) }
                if (time >= cue.fromMs) {
                    clipPath(word) {
                        drawText(result, color = ink.copy(alpha = 0.55f))
                        if (box.top > 0) clipRect(bottom = box.top) { drawText(result, color = ink) }
                        clipRect(
                            left = if (rtl) center.x else 0f, right = if (rtl) size.width else center.x,
                            top = box.top, bottom = box.bottom,
                        ) { drawText(result, color = ink) }
                    }
                }
            }
        },
    )
}
