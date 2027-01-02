package com.henriquesebastiao.downtify.feature.settings

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.henriquesebastiao.downtify.core.data.settings.Look

private enum class Part { Accent, Detail, Canvas, Cards }

@Composable
internal fun ColourPanel(look: Look, update: (Look) -> Unit, chat: Boolean = false, icon: Boolean = false) {
    var target by rememberSaveable { mutableStateOf(Part.Accent) }
    val colors = MaterialTheme.colorScheme
    val original = LocalBaseColors.current ?: colors
    val values = mapOf(
        Part.Accent to (look.accent?.opaque() ?: original.primary),
        Part.Detail to (look.secondary?.opaque() ?: original.secondary),
        Part.Canvas to (look.canvas?.opaque() ?: original.background),
        Part.Cards to (look.cards?.opaque() ?: original.surfaceContainer),
    ).filterKeys { !icon || it != Part.Cards }
    val change: (Int?) -> Unit = { color ->
        update(when (target) {
            Part.Accent -> look.copy(accent = color)
            Part.Detail -> look.copy(secondary = color)
            Part.Canvas -> look.copy(canvas = color)
            Part.Cards -> look.copy(cards = color)
        })
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        values.forEach { (part, color) ->
            val selected = part == target
            val shape = RoundedCornerShape(16.dp)
            Column(Modifier.weight(1f).clip(shape).background(colors.surfaceContainer)
                .border(if (selected) 2.dp else 1.dp, if (selected) colors.primary else colors.outlineVariant, shape)
                .selectable(selected) { target = part }.padding(vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Box(Modifier.size(23.dp).background(color, CircleShape).border(1.dp, colors.outline, CircleShape))
                Text(when {
                    icon && part == Part.Accent -> "Background"
                    icon && part == Part.Detail -> "Ring"
                    icon && part == Part.Canvas -> "Play"
                    chat && part == Part.Detail -> "Sent"
                    chat && part == Part.Cards -> "Received"
                    else -> part.name
                }, style = MaterialTheme.typography.labelMedium)
            }
        }
    }
    key(target) {
        val initial = values.getValue(target)
        val hsv = remember { FloatArray(3).also { android.graphics.Color.colorToHSV(initial.toArgb(), it) } }
        var hue by rememberSaveable { mutableFloatStateOf(hsv[0]) }
        var sat by rememberSaveable { mutableFloatStateOf(hsv[1]) }
        var value by rememberSaveable { mutableFloatStateOf(hsv[2]) }
        fun hex(rgb: Int) = "%06X".format(rgb and 0xffffff)
        var input by rememberSaveable { mutableStateOf(hex(initial.toArgb())) }
        fun refresh() {
            val rgb = Color.hsv(hue, sat, value).toArgb() and 0xffffff
            input = hex(rgb)
            change(rgb)
        }
        fun read(color: Int) {
            android.graphics.Color.colorToHSV(color, hsv)
            hue = hsv[0]
            sat = hsv[1]
            value = hsv[2]
        }
        val currentRefresh by rememberUpdatedState(::refresh)
        Column {
            Canvas(Modifier.fillMaxWidth().height(126.dp).clip(RoundedCornerShape(18.dp))
                .semantics { contentDescription = "Saturation and brightness" }
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        fun select(position: Offset) {
                            sat = (position.x / size.width).coerceIn(0f, 1f)
                            value = 1f - (position.y / size.height).coerceIn(0f, 1f)
                            currentRefresh()
                        }
                        down.consume()
                        select(down.position)
                        do {
                            val pointer = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                            if (pointer.isConsumed) break
                            pointer.consume()
                            select(pointer.position)
                        } while (pointer.pressed)
                    }
                }) {
                drawRect(Brush.horizontalGradient(listOf(Color.White, Color.hsv(hue, 1f, 1f))))
                drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black)))
                val point = Offset(size.width * sat, size.height * (1 - value))
                drawCircle(Color.Black, 9.dp.toPx(), point, style = Stroke(4.dp.toPx()))
                drawCircle(Color.White, 9.dp.toPx(), point, style = Stroke(2.dp.toPx()))
            }
            Box(contentAlignment = Alignment.Center) {
                Box(Modifier.fillMaxWidth().padding(horizontal = 6.dp).height(14.dp)
                    .background(Brush.horizontalGradient((0..6).map { Color.hsv(it * 60f, 1f, 1f) }), CircleShape))
                Slider(hue, { hue = it; refresh() }, valueRange = 0f..360f,
                    colors = SliderDefaults.colors(activeTrackColor = Color.Transparent, inactiveTrackColor = Color.Transparent,
                        thumbColor = colors.onSurface), modifier = Modifier.semantics { contentDescription = "Hue" })
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = input, singleLine = true, label = { Text("Hex colour") }, prefix = { Text("#") },
                    onValueChange = { raw ->
                        val text = raw.trim().removePrefix("#").uppercase()
                        if (text.length <= 6 && text.all { it in "0123456789ABCDEF" }) {
                            input = text
                            if (text.length == 6) {
                                val rgb = text.toInt(16)
                                read(rgb)
                                change(rgb)
                            }
                        }
                    },
                    isError = input.length != 6, modifier = Modifier.weight(1f),
                )
                TextButton(onClick = {
                    if (!icon) change(null)
                    val reset = when (target) {
                        Part.Accent -> original.primary
                        Part.Detail -> original.secondary
                        Part.Canvas -> original.background
                        Part.Cards -> original.surfaceContainer
                    }.toArgb()
                    if (icon) change(reset and 0xffffff)
                    input = hex(reset)
                    read(reset)
                }) { Text("Auto") }
            }
        }
        Note(if (input.length != 6) "Enter six hex digits to change this colour." else "The preview adjusts tones for readable text. Auto follows the base theme.")
    }
}
