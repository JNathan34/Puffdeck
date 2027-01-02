package com.henriquesebastiao.downtify.feature.player

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonColors
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.ToggleButtonShapes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import android.os.SystemClock
import androidx.compose.runtime.LongState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.henriquesebastiao.downtify.R
import com.henriquesebastiao.downtify.core.designsystem.component.CircleButton
import com.henriquesebastiao.downtify.core.designsystem.component.CoverTheme
import com.henriquesebastiao.downtify.core.designsystem.component.DowntifyIcons
import com.henriquesebastiao.downtify.core.designsystem.component.PhonePreviews
import com.henriquesebastiao.downtify.core.designsystem.theme.DowntifyTheme
import com.henriquesebastiao.downtify.core.designsystem.theme.DowntifyType
import com.henriquesebastiao.downtify.core.designsystem.theme.Spacing
import com.henriquesebastiao.downtify.core.model.LrcParser
import com.henriquesebastiao.downtify.core.model.LyricLine
import com.henriquesebastiao.downtify.core.model.Lyrics
import com.henriquesebastiao.downtify.core.model.LyricsTiming
import com.henriquesebastiao.downtify.core.player.PlayerState
import com.henriquesebastiao.downtify.ui.common.PreviewData
import com.henriquesebastiao.downtify.ui.common.PuffSheet
import kotlinx.coroutines.flow.first

/**
 * The lyrics over the whole window, in the cover's colors: back and the title, Synced / Static
 * tabs when the server has an LRC, then the words — synced, the line with a moving word glow
 * and kept in the middle, the others faded, a tap on one jumps to it; static, the plain text. A
 * separate transport row stays below the lyrics.
 *
 * An LRC can be timed to another cut of the song (a live take, a video's longer intro): the
 * timing button opens earlier / later buttons that move the synced lines by [offsetMs], kept per
 * track ([NowPlayingActions.onShiftLyrics]).
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun LyricsScreen(
    lyrics: LyricsState,
    state: PlayerState,
    controls: NowPlayingActions,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    offsetMs: Long = 0L,
    canControl: Boolean = true,
) {
    var static by rememberSaveable { mutableStateOf(false) }
    var adjusting by rememberSaveable { mutableStateOf(false) }
    var immersive by rememberSaveable { mutableStateOf(false) }
    CoverTheme(playingCoverUrl(state)) {
        val loaded = (lyrics as? LyricsState.Loaded)?.lyrics
        val synced = loaded?.isSynced == true && !static
        if (immersive) {
            FullLyrics(state, controls, modifier, canControl, onExit = { immersive = false }) {
                when {
                    loaded == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        LoadingIndicator(color = Color.White)
                    }
                    loaded.isEmpty -> Text(stringResource(R.string.player_lyrics_none), Modifier.padding(28.dp))
                    synced -> {
                        val lines = remember(loaded.synced, offsetMs) { LyricsTiming.shift(loaded.synced, offsetMs) }
                        SyncedLyrics(lines, state, controls.onSeek.takeIf { canControl }, immersive = true)
                    }
                    else -> StaticLyrics(loaded.text, 0.dp, immersive = true)
                }
            }
            return@CoverTheme
        }
        val scheme = MaterialTheme.colorScheme
        val compact = LocalConfiguration.current.screenHeightDp < 520
        Surface(
            color = if (scheme.primaryContainer.luminance() < 0.16f) scheme.primaryContainer
                else lerp(scheme.primaryContainer, Color.Black, 0.67f),
            contentColor = Color.White,
            modifier = modifier.fillMaxSize(),
        ) {
            Box(
                Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)),
                contentAlignment = Alignment.TopCenter,
            ) {
                Column(Modifier.widthIn(max = MAX_WIDTH).fillMaxSize()) {
                    TopBar(
                        onBack, adjusting, onAdjust = { adjusting = !adjusting }.takeIf { synced },
                        expand = { immersive = true }.takeIf { loaded?.isEmpty == false },
                    )
                    if (loaded?.isSynced == true) ModeTabs(static, onSelect = { static = it })
                    AnimatedVisibility(
                        visible = synced && adjusting,
                        enter = expandVertically(MaterialTheme.motionScheme.defaultSpatialSpec()) +
                            fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()),
                        exit = shrinkVertically(MaterialTheme.motionScheme.defaultSpatialSpec()) +
                            fadeOut(MaterialTheme.motionScheme.defaultEffectsSpec()),
                    ) {
                        TimingBar(offsetMs, controls.onShiftLyrics, controls.onResetLyrics)
                    }
                    Box(Modifier.weight(1f).fillMaxWidth().then(if (synced) Modifier.edgeFade() else Modifier)) {
                        when {
                            loaded == null -> Box(
                                Modifier.fillMaxSize(),
                                contentAlignment = Alignment.Center,
                            ) {
                                LoadingIndicator(color = Color.White)
                            }

                            loaded.isEmpty -> Text(
                                stringResource(R.string.player_lyrics_none),
                                style = MaterialTheme.typography.bodyLarge,
                                modifier = Modifier
                                    .padding(horizontal = LINE_INSET, vertical = Spacing.lg)
                                    .alpha(INACTIVE_ALPHA),
                            )

                            synced -> {
                                val lines = remember(loaded.synced, offsetMs) {
                                    LyricsTiming.shift(loaded.synced, offsetMs)
                                }
                                SyncedLyrics(lines, state, controls.onSeek.takeIf { canControl })
                            }

                            else -> StaticLyrics(loaded.text, 0.dp)
                        }
                    }
                    if (canControl) LyricsTransport(state, controls, compact = compact)
                }
            }
        }
    }
}

/**
 * Back, title, optional timing adjustment and the full-screen toggle.
 */
@Composable
private fun TopBar(onBack: () -> Unit, adjusting: Boolean, onAdjust: (() -> Unit)?, expand: (() -> Unit)?) {
    Row(
        Modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top))
            .padding(horizontal = Spacing.lg, vertical = Spacing.sm)
            .height(TOP_BAR_HEIGHT),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        CircleButton(
            DowntifyIcons.Back,
            stringResource(R.string.action_back),
            onBack,
            containerColor = Color.White.copy(alpha = 0.12f),
            contentColor = Color.White,
        )
        Text(
            stringResource(R.string.player_lyrics),
            style = MaterialTheme.typography.headlineSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(start = Spacing.sm).semantics { heading() },
        )
        if (onAdjust != null) {
            CircleButton(
                DowntifyIcons.LyricsTiming,
                stringResource(R.string.player_lyrics_timing),
                onAdjust,
                modifier = Modifier.semantics { selected = adjusting },
                containerColor = if (adjusting) Color.White else Color.White.copy(alpha = 0.12f),
                contentColor = if (adjusting) Color(0xFF10151C) else Color.White,
            )
        }
        if (expand != null) {
            CircleButton(
                R.drawable.ic_lyrics_expand, stringResource(R.string.lyrics_expand), expand,
                containerColor = Color.White, contentColor = Color(0xFF10151C),
            )
        }
    }
}

/**
 * Earlier and later around how far the lyrics are moved, in seconds ([LyricsTiming.STEP_MS] a
 * press), and back to the LRC's times.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun TimingBar(offsetMs: Long, onShift: (Long) -> Unit, onReset: () -> Unit) {
    val colors = IconButtonDefaults.filledIconButtonColors(
        containerColor = Color.White.copy(alpha = TAB_ALPHA),
        contentColor = Color.White,
        disabledContainerColor = Color.White.copy(alpha = TAB_ALPHA / 2),
        disabledContentColor = Color.White.copy(alpha = INACTIVE_ALPHA),
    )
    val locale = LocalConfiguration.current.locales[0]
    Row(
        Modifier.fillMaxWidth().padding(start = Spacing.xl, end = Spacing.xl, bottom = Spacing.lg),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        TimingButton(DowntifyIcons.Remove, R.string.player_lyrics_earlier, colors, offsetMs > -LyricsTiming.MAX_MS) {
            onShift(-LyricsTiming.STEP_MS)
        }
        Text(
            stringResource(R.string.player_lyrics_offset, LyricsTiming.seconds(offsetMs, locale)),
            style = DowntifyType.dataLarge,
            textAlign = TextAlign.Center,
            maxLines = 1,
            // Read out as it changes, after each press.
            modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
        )
        TimingButton(DowntifyIcons.Add, R.string.player_lyrics_later, colors, offsetMs < LyricsTiming.MAX_MS) {
            onShift(LyricsTiming.STEP_MS)
        }
        TimingButton(DowntifyIcons.Reset, R.string.player_lyrics_timing_reset, colors, offsetMs != 0L, onReset)
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun TimingButton(
    @DrawableRes icon: Int,
    @StringRes label: Int,
    colors: IconButtonColors,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    FilledIconButton(
        onClick = onClick,
        enabled = enabled,
        shapes = IconButtonDefaults.shapes(),
        colors = colors,
        modifier = Modifier.size(TIMING_BUTTON_SIZE),
    ) {
        Icon(painterResource(icon), contentDescription = stringResource(label))
    }
}

/** Synced or static, as two pills side by side: the one showing filled with primary. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ModeTabs(static: Boolean, onSelect: (Boolean) -> Unit) {
    val colors = ToggleButtonDefaults.colors(
        containerColor = Color.White.copy(alpha = TAB_ALPHA),
        contentColor = Color.White,
        checkedContainerColor = Color.White,
        checkedContentColor = Color(0xFF10151C),
    )
    // Pills when checked too: the stock toggle squares off its checked state.
    val shapes = ToggleButtonShapes(
        shape = CircleShape,
        pressedShape = ToggleButtonDefaults.pressedShape,
        checkedShape = CircleShape,
    )
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.xl, vertical = Spacing.sm)
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        listOf(false to R.string.player_lyrics_synced, true to R.string.player_lyrics_static).forEach { (option, id) ->
            val checked = option == static
            val label = stringResource(id)
            ToggleButton(
                checked = checked,
                onCheckedChange = { onSelect(option) },
                shapes = shapes,
                colors = colors,
                contentPadding = PaddingValues(horizontal = Spacing.md),
                modifier = Modifier
                    .weight(1f)
                    .height(TAB_HEIGHT)
                    // Two views of one screen: read as "Synced, tab, selected".
                    .clearAndSetSemantics {
                        role = Role.Tab
                        selected = checked
                        text = AnnotatedString(label)
                        onClick {
                            onSelect(option)
                            true
                        }
                    },
            ) {
                Text(
                    label,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    autoSize = TabAutoSize,
                )
            }
        }
    }
}

/** Keep fractional milliseconds between frames, including across player ticks. */
internal class LyricMotion {
    private var lastFrame: Long? = null
    private var position = 0.0

    fun reset() { lastFrame = null }

    fun frame(frameNs: Long, targetMs: Long, speed: Float): Long {
        val previous = lastFrame
        lastFrame = frameNs
        val elapsed = if (previous == null) 0.0 else (frameNs - previous).coerceAtLeast(0) / 1_000_000.0
        val step = elapsed * speed
        val predicted = position + step
        val error = targetMs - predicted
        // A seek needs an immediate jump. For clock noise, adjust the rate by at most
        // 20% so a late sample can never replay the preceding word.
        position = if (previous == null || kotlin.math.abs(error) >= 250 || elapsed > 250) {
            targetMs.toDouble()
        } else {
            predicted + (error * (elapsed / 200.0)).coerceIn(-step * .2, step * .2)
        }
        return position.toLong()
    }
}

@Composable
private fun rememberLyricsPosition(state: PlayerState): LongState {
    val clock = remember(state.track?.id) {
        mutableLongStateOf(state.lyricPosition(SystemClock.elapsedRealtime()))
    }
    val motion = remember(clock) { LyricMotion() }
    val running = state.isPlaying && !state.isBuffering && state.speed > 0f && state.sampledAtMs != 0L
    LaunchedEffect(clock, state.positionMs, state.sampledAtMs, running, state.speed, state.durationMs) {
        if (!running) {
            motion.reset()
            clock.longValue = state.positionMs
            return@LaunchedEffect
        }
        while (true) {
            val stale = withFrameNanos { frame ->
                val now = SystemClock.elapsedRealtime()
                val position = motion.frame(frame, state.lyricPosition(now), state.speed)
                clock.longValue = if (state.durationMs > 0) position.coerceAtMost(state.durationMs) else position
                now - state.sampledAtMs >= 750L
            }
            if (stale) {
                motion.reset()
                break
            }
        }
    }
    return clock
}

@Composable
internal fun SyncedLyrics(
    lines: List<LyricLine>,
    state: PlayerState,
    onSeek: ((Long) -> Unit)?,
    immersive: Boolean = false,
    mini: Boolean = false,
) {
    val clock = rememberLyricsPosition(state)
    val active by remember(lines, clock) { derivedStateOf { LrcParser.activeIndex(lines, clock.longValue) } }
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = active.coerceAtLeast(0))
    var previous by remember(lines) { mutableStateOf<Int?>(null) }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val style = when {
            mini -> MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
            immersive -> {
                val size = (maxWidth.value / 12).coerceIn(26f, 44f)
                MaterialTheme.typography.headlineLarge.copy(
                    fontSize = size.sp, lineHeight = (size * 1.19f).sp, fontWeight = FontWeight.ExtraBold,
                )
            }
            else -> MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold)
        }
        LaunchedEffect(lines, active, maxHeight, maxWidth) {
            val glide = previous == active - 1 && active >= 0
            previous = active
            listState.centerOn(active.coerceAtLeast(0), if (glide) tween(360) else null)
        }
        LazyColumn(
            state = listState,
            userScrollEnabled = !mini,
            contentPadding = PaddingValues(
                top = if (mini) 4.dp else maxHeight * 0.38f,
                bottom = if (mini) 4.dp else maxHeight / 2,
            ),
            modifier = Modifier.fillMaxSize(),
        ) {
            itemsIndexed(lines) { index, line ->
                val row = Modifier.fillMaxWidth()
                    .then(if (onSeek == null) Modifier else Modifier.clickable { onSeek(line.timeMs.coerceAtLeast(0)) })
                    .padding(
                        horizontal = if (mini) 20.dp else LINE_INSET,
                        vertical = if (mini) 4.dp else if (immersive) 12.dp else LINE_GAP,
                    )
                if (index == active) {
                    FlowLine(line, lines.getOrNull(index + 1)?.timeMs ?: state.durationMs, clock, style, row)
                } else {
                    Text(
                        line.text.ifBlank { "♪" }, style = style,
                        color = Color.White.copy(alpha = if (kotlin.math.abs(index - active) == 1) 0.56f else INACTIVE_ALPHA),
                        modifier = row,
                    )
                }
            }
        }
    }
}

/** Scrolls item [index] to the middle of the list: at once without a [spec], else animated on it. */
private suspend fun LazyListState.centerOn(index: Int, spec: AnimationSpec<Float>?) {
    // Nothing to measure before the list's first layout.
    snapshotFlow { layoutInfo.visibleItemsInfo.isNotEmpty() }.first { it }
    if (layoutInfo.visibleItemsInfo.none { it.index == index }) scrollToItem(index)
    val info = layoutInfo
    val item = info.visibleItemsInfo.firstOrNull { it.index == index } ?: return
    val distance = item.offset + item.size / 2f - (info.viewportStartOffset + info.viewportEndOffset) / 2f
    if (spec == null) scrollBy(distance) else animateScrollBy(distance, spec)
}

/** The words without their times, line by line as the synced ones, all in full color. */
@Composable
private fun StaticLyrics(
    text: String, covered: Dp, modifier: Modifier = Modifier.fillMaxSize(), immersive: Boolean = false,
) {
    val inset = if (immersive) (LocalConfiguration.current.screenHeightDp * 0.14f).dp else Spacing.sm
    LazyColumn(
        contentPadding = PaddingValues(top = inset, bottom = covered + Spacing.lg + inset),
        modifier = modifier,
    ) {
        itemsIndexed(text.lines()) { _, line ->
            if (line.isBlank()) {
                // A blank line splits the verses.
                Spacer(Modifier.height(LINE_GAP * 2))
            } else {
                Text(
                    line,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = LINE_INSET, vertical = LINE_GAP),
                )
            }
        }
    }
}

/**
 * The lyrics of a song that isn't playing (a downloaded search result) in a sheet: the words
 * without their times, as there is nothing to follow or seek.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun LyricsSheet(lyrics: LyricsState, onDismiss: () -> Unit) {
    PuffSheet(onDismiss) {
        val scheme = MaterialTheme.colorScheme
        Text(
            stringResource(R.string.player_lyrics),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.padding(horizontal = LINE_INSET, vertical = Spacing.sm).semantics { heading() },
        )
        val loaded = (lyrics as? LyricsState.Loaded)?.lyrics
        when {
            loaded == null -> Box(
                Modifier.fillMaxWidth().heightIn(min = SHEET_MIN_HEIGHT),
                contentAlignment = Alignment.Center,
            ) {
                LoadingIndicator(color = scheme.onPrimaryContainer)
            }

            loaded.isEmpty -> Text(
                stringResource(R.string.player_lyrics_none),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.padding(horizontal = LINE_INSET, vertical = Spacing.lg).alpha(INACTIVE_ALPHA),
            )

            else -> StaticLyrics(loaded.text, Spacing.lg, Modifier.heightIn(max = SHEET_MAX_HEIGHT))
        }
    }
}

// "Συγχρονισμένοι" in half a 360 dp phone: smaller rather than cut.
private val TabAutoSize = TextAutoSize.StepBased(minFontSize = 12.sp, maxFontSize = 18.sp, stepSize = 1.sp)

private val MAX_WIDTH = 640.dp
private val SHEET_MIN_HEIGHT = 200.dp
private val SHEET_MAX_HEIGHT = 520.dp
private val TOP_BAR_HEIGHT = 48.dp
private val TAB_HEIGHT = 48.dp
private val TIMING_BUTTON_SIZE = 48.dp
private val LINE_INSET = 28.dp
private val LINE_GAP = 9.dp
private const val INACTIVE_ALPHA = 0.45f
private const val TAB_ALPHA = 0.15f

private val previewLines = listOf(
    "The tide came in slowly",
    "And took what I left on the sand",
    "",
    "And the sky turned the sea's color",
    "Long after you'd gone",
)
    .mapIndexed { i, text -> LyricLine(i * 4_000L, text) }

private val previewState = PlayerState(
    track = PreviewData.tracks[1],
    isPlaying = true,
    positionMs = 5_000,
    durationMs = 190_000,
)

@PhonePreviews
@Composable
private fun LyricsSyncedPreview() {
    DowntifyTheme {
        LyricsScreen(
            lyrics = LyricsState.Loaded("t", Lyrics(previewLines, "")),
            state = previewState,
            controls = NowPlayingActions(),
            onBack = {},
        )
    }
}

@PhonePreviews
@Composable
private fun LyricsPlainPreview() {
    DowntifyTheme {
        LyricsScreen(
            lyrics = LyricsState.Loaded("t", Lyrics(emptyList(), previewLines.joinToString("\n") { it.text })),
            state = previewState.copy(isPlaying = false),
            controls = NowPlayingActions(),
            onBack = {},
        )
    }
}

@PhonePreviews
@Composable
private fun LyricsTimingPreview() {
    DowntifyTheme {
        Surface(color = MaterialTheme.colorScheme.primaryContainer) {
            TimingBar(offsetMs = 1_250, onShift = {}, onReset = {})
        }
    }
}
