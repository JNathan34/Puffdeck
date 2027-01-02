package com.henriquesebastiao.downtify.feature.settings

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import com.henriquesebastiao.downtify.core.data.settings.*
import com.henriquesebastiao.downtify.core.designsystem.component.LocalCoverColors
import com.henriquesebastiao.downtify.core.designsystem.component.coverColorScheme
import com.henriquesebastiao.downtify.core.designsystem.theme.*

internal val LocalBaseColors = compositionLocalOf<ColorScheme?> { null }
// Keep the finished Theme Studio palette available inside any number of nested cover themes.
internal val LocalAppColors = compositionLocalOf<ColorScheme?> { null }
private val LocalOriginalDensity = compositionLocalOf<Density?> { null }
internal val LocalStudioSettings = compositionLocalOf { UserSettings() }
internal val LocalLook = compositionLocalOf { Look() }

internal fun Int.opaque() = Color(this or 0xff000000.toInt())
internal fun Color.ink() = if (luminance() < 0.179f) Color.White else Color.Black

internal fun UserSettings.isDark(systemDark: Boolean) = looks.active.canvas?.opaque()?.let {
    it.ink() == Color.White
} ?: (theme == ThemeMode.Dark || (theme == ThemeMode.System && systemDark))

// Keep the chosen hue, bringing very bright dark-mode surfaces (and the reverse) into a
// readable range. Body copy, secondary copy and actions must all work on the same surfaces.
private fun Color.towards(target: Color, accept: (Float) -> Boolean): Color {
    if (accept(luminance())) return this
    var low = 0f
    var high = 1f
    repeat(9) {
        val mid = (low + high) / 2
        if (accept(lerp(this, target, mid).luminance())) high = mid else low = mid
    }
    return lerp(this, target, high)
}

internal fun studioColors(base: ColorScheme, look: Look, dark: Boolean): ColorScheme {
    if (look.accent == null && look.canvas == null && look.cards == null && look.secondary == null) return base
    val scheme = look.accent?.let { coverColorScheme(it, dark) } ?: base
    val paper = if (dark) Color.Black else Color.White
    val ink = if (dark) Color.White else Color.Black
    fun Color.surfaceTone() = towards(paper) { if (dark) it <= 0.052f else it >= 0.68f }
    fun Color.actionTone() = towards(ink) { if (dark) it >= 0.42f else it <= 0.11f }
    val background = (look.canvas?.opaque() ?: base.surface).surfaceTone()
    val card = (look.cards?.opaque() ?: lerp(background, ink, if (dark) 0.09f else 0.06f)).surfaceTone()
    val primary = (look.accent?.opaque() ?: base.primary).actionTone()
    val secondary = (look.secondary?.opaque() ?: scheme.secondary).actionTone()
    val first = lerp(card, primary, if (dark) 0.26f else 0.16f)
        .towards(paper) { if (dark) it <= .14f else it >= .42f }
    val second = lerp(card, secondary, if (dark) 0.20f else 0.12f)
    return scheme.copy(
        background = background, surface = background, surfaceTint = primary,
        surfaceDim = lerp(background, Color.Black, 0.04f), surfaceBright = lerp(card, Color.White, 0.06f),
        surfaceContainerLowest = background, surfaceContainerLow = lerp(background, card, 0.64f),
        surfaceContainer = card, surfaceContainerHigh = lerp(card, ink, 0.04f).surfaceTone(),
        surfaceContainerHighest = lerp(card, ink, 0.08f).surfaceTone(), surfaceVariant = card,
        onBackground = ink, onSurface = ink, onSurfaceVariant = lerp(ink, background, 0.22f),
        outline = lerp(ink, background, 0.43f), outlineVariant = lerp(ink, background, 0.76f),
        primary = primary, onPrimary = primary.ink(), primaryContainer = first, onPrimaryContainer = first.ink(),
        secondary = secondary, onSecondary = secondary.ink(), secondaryContainer = second, onSecondaryContainer = second.ink(),
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun SoundTheme(settings: UserSettings, dark: Boolean = settings.isDark(isSystemInDarkTheme()), content: @Composable () -> Unit) {
    val look = settings.looks.active
    DowntifyTheme(
        darkTheme = dark,
        dynamicColor = false,
        amoled = settings.amoled,
        font = settings.font,
    ) {
        val base = MaterialTheme.colorScheme
        val colors = remember(base, look.accent, look.secondary, look.canvas, look.cards, dark) { studioColors(base, look, dark) }
        val scale = look.rounding / 100f
        val density = LocalOriginalDensity.current ?: LocalDensity.current
        CompositionLocalProvider(
            LocalOriginalDensity provides density,
            LocalBaseColors provides base,
            LocalAppColors provides colors,
            LocalStudioSettings provides settings,
            LocalLook provides look,
            LocalCoverColors provides look.coverColors,
            LocalCornerScale provides scale,
            LocalDensity provides Density(
                density.density * settings.appScale.coerceIn(75, 125) / 100f,
                density.fontScale * look.textSize / 100f,
            ),
        ) {
            MaterialExpressiveTheme(
                colorScheme = colors, motionScheme = MaterialTheme.motionScheme,
                shapes = remember(scale) { scaledShapes(scale) }, typography = MaterialTheme.typography,
                content = content,
            )
        }
    }
}
