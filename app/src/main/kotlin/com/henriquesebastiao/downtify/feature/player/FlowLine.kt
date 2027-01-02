package com.henriquesebastiao.downtify.feature.player

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LongState
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.style.ResolvedTextDirection
import com.henriquesebastiao.downtify.core.model.LyricFlow
import com.henriquesebastiao.downtify.core.model.LyricLine

/** Paint over the real text layout so wrapping, ligatures and accessibility stay intact. */
@Composable
internal fun FlowLine(
    line: LyricLine,
    nextMs: Long,
    clock: LongState,
    style: TextStyle,
    modifier: Modifier = Modifier,
) {
    val ink = Color.White
    val chunks = remember(line, nextMs) { LyricFlow.chunks(line, nextMs) }
    var layout by remember(line.text) { mutableStateOf<TextLayoutResult?>(null) }
    Text(
        line.text.ifBlank { "♪" },
        style = style,
        color = ink.copy(alpha = if (chunks.isEmpty()) 1f else 0.62f),
        onTextLayout = { layout = it },
        modifier = modifier.drawWithCache {
            val result = layout
            if (result == null || chunks.isEmpty()) return@drawWithCache onDrawWithContent { drawContent() }
            // Cache just the current range, even for a long paragraph of enhanced LRC.
            var cached = -1
            var straight = false
            var startX = 0f
            var endX = 0f
            var gapX = 0f
            var sung = androidx.compose.ui.graphics.Path()
            var word = androidx.compose.ui.graphics.Path()
            val radius = style.fontSize.toPx() * 1.64f
            val halo = Brush.radialGradient(
                0f to ink.copy(alpha = 0.54f),
                0.32f to ink.copy(alpha = 0.30f),
                0.68f to ink.copy(alpha = 0.07f),
                1f to ink.copy(alpha = 0f),
                center = Offset.Zero, radius = radius,
            )
            onDrawWithContent {
                val time = clock.longValue - line.timeMs
                val index = chunks.indexOfFirst { time < it.untilMs }
                val cue = chunks.getOrNull(index)
                if (cue == null) {
                    drawText(result, color = ink)
                    return@onDrawWithContent
                }
                val end = cue.end
                if (index != cached) {
                    cached = index
                    sung = result.getPathForRange(0, cue.start)
                    word = result.getPathForRange(cue.start, end)
                    // Travel by rendered distance within a word, not UTF-16 units.
                    val first = result.getBoundingBox(cue.start)
                    val direction = result.getBidiRunDirection(cue.start)
                    val backwards = direction == ResolvedTextDirection.Rtl
                    straight = result.getLineForOffset(cue.start) == result.getLineForOffset(end - 1) &&
                        (cue.start until end).all { result.getBidiRunDirection(it) == direction }
                    val bounds = word.getBounds()
                    startX = if (backwards) bounds.right else bounds.left
                    endX = if (backwards) bounds.left else bounds.right
                    gapX = endX
                    val following = chunks.getOrNull(index + 1)
                    if (straight && following?.fromMs == cue.untilMs &&
                        result.getBidiRunDirection(following.start) == direction) {
                        val nextBox = result.getBoundingBox(following.start)
                        if (nextBox.center.y == first.center.y) {
                            gapX = if (backwards) minOf(endX, nextBox.right) else maxOf(endX, nextBox.left)
                        }
                    }
                }
                val fraction = ((time - cue.fromMs).toFloat() / (cue.untilMs - cue.fromMs).coerceAtLeast(1L)).coerceIn(0f, 1f)
                // Follow the measured glyphs across line breaks and right-to-left runs.
                val progress = fraction * (end - cue.start)
                val char = if (straight) cue.start else (cue.start + progress.toInt()).coerceAtMost(end - 1)
                val box = result.getBoundingBox(char)
                val rtl = result.getBidiRunDirection(char) == ResolvedTextDirection.Rtl
                val dx = (progress - (char - cue.start)) * box.width
                val x = if (straight) startX + (endX - startX) * fraction else if (rtl) box.right - dx else box.left + dx
                val center = Offset(x, box.center.y)
                if (time >= cue.fromMs) {
                    // Stay lit between adjacent words. Only fade across real gaps or at line ends.
                    val attack = if (chunks.getOrNull(index - 1)?.untilMs == cue.fromMs) 1f
                        else (time - cue.fromMs) / 90f
                    val release = if (chunks.getOrNull(index + 1)?.fromMs == cue.untilMs) 1f
                        else (cue.untilMs - time) / 140f
                    val strength = minOf(1f, attack, release)
                    // Carry the light across spaces. At a wrap crossfade the two positions
                    // instead of dragging the halo backwards over the entire row.
                    val next = chunks.getOrNull(index + 1)
                    val blend = if (next?.fromMs == cue.untilMs) {
                        ((fraction - 0.78f) / 0.22f).coerceIn(0f, 1f)
                    } else 0f
                    if (straight && gapX != endX) {
                        glow(halo, radius, Offset(startX + (gapX - startX) * fraction, center.y), strength)
                    } else if (next == null || blend == 0f) {
                        glow(halo, radius, center, strength)
                    } else {
                        val first = result.getBoundingBox(next.start)
                        val right = result.getBidiRunDirection(next.start) == ResolvedTextDirection.Rtl
                        val target = Offset(if (right) first.right else first.left, first.center.y)
                        if (center.y == target.y && rtl == right) {
                            glow(halo, radius, lerp(center, target, blend), strength)
                        } else {
                            glow(halo, radius, center, strength * (1f - blend))
                            glow(halo, radius, target, strength * blend)
                        }
                    }
                }
                drawContent()
                if (cue.start > 0) clipPath(sung) { drawText(result, color = ink) }
                if (time >= cue.fromMs) {
                    clipPath(word) {
                        drawText(result, color = ink.copy(alpha = 0.38f + 0.48f * fraction))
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

private fun androidx.compose.ui.graphics.drawscope.DrawScope.glow(
    halo: Brush, radius: Float, center: Offset, strength: Float,
) {
    translate(center.x, center.y) {
        scale(1.85f, 0.92f, Offset.Zero) {
            drawCircle(halo, radius, Offset.Zero, alpha = strength)
        }
    }
}
