package com.henriquesebastiao.downtify.feature.social

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.henriquesebastiao.downtify.R
import com.henriquesebastiao.downtify.core.data.library.LibrarySnapshot
import com.henriquesebastiao.downtify.core.data.listens.Listening
import com.henriquesebastiao.downtify.core.data.listens.Ranking
import com.henriquesebastiao.downtify.core.designsystem.component.Artwork
import com.henriquesebastiao.downtify.core.designsystem.component.CircleButton
import com.henriquesebastiao.downtify.core.designsystem.component.DowntifyIcons
import com.henriquesebastiao.downtify.core.designsystem.component.PageHeader
import com.henriquesebastiao.downtify.core.model.Track
import com.henriquesebastiao.downtify.feature.settings.SoundScaffold
import com.henriquesebastiao.downtify.ui.common.LocalCoverUrls
import com.henriquesebastiao.downtify.ui.common.plusBottomBars
import com.henriquesebastiao.downtify.core.network.Leader
import java.text.NumberFormat
import kotlinx.coroutines.flow.catch

@Composable
internal fun ListeningStatsRoute(
    model: SocialViewModel,
    back: () -> Unit,
    onArtist: (String, Track?) -> Unit,
) {
    var days by rememberSaveable { mutableIntStateOf(30) }
    var refresh by remember { mutableIntStateOf(0) }
    val library by model.library.collectAsStateWithLifecycle()
    var failed by remember(days, refresh) { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(refresh) { model.refreshAccount() }
    val report = key(days, refresh) {
        val flow = remember { model.listeningStats(days).catch { failed = true } }
        flow.collectAsStateWithLifecycle(initialValue = null).value
    }
    var comparing by rememberSaveable { mutableStateOf(false) }
    var boardFailed by remember(comparing, days, refresh) { mutableStateOf(false) }
    val leaders = if (comparing) key(days, refresh) {
        val board = remember { model.leaderboard(days).catch { boardFailed = true } }
        board.collectAsStateWithLifecycle(initialValue = null).value
    } else null
    ListeningStatsScreen(
        days, report, library, failed, back, onPeriod = { days = it },
        onRefresh = { refresh++ }, onPlay = model::playPins, onArtist = onArtist,
        comparing = comparing, onCompare = { comparing = it }, leaders = leaders, boardFailed = boardFailed,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ListeningStatsScreen(
    days: Int,
    report: Listening?,
    library: LibrarySnapshot?,
    failed: Boolean,
    back: () -> Unit,
    onPeriod: (Int) -> Unit,
    onRefresh: () -> Unit,
    onPlay: (List<Track>, Int) -> Unit,
    onArtist: (String, Track?) -> Unit,
    comparing: Boolean = false,
    onCompare: (Boolean) -> Unit = {},
    leaders: List<Leader>? = null,
    boardFailed: Boolean = false,
) {
    var songs by rememberSaveable { mutableStateOf(true) }
    val scheme = MaterialTheme.colorScheme
    SoundScaffold(
        contentWindowInsets = WindowInsets(0),
        topBar = {
            PageHeader(stringResource(R.string.listening_stats), onBack = back, backLabel = stringResource(R.string.action_back)) {
                CircleButton(DowntifyIcons.Refresh, "Refresh listening stats", onRefresh, enabled = if (comparing) leaders != null || boardFailed else report != null || failed)
            }
        },
    ) { insets ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(insets),
            horizontalAlignment = Alignment.CenterHorizontally,
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp).plusBottomBars(),
        ) {
            item {
                Row(Modifier.widthIn(max = 600.dp).fillMaxWidth().padding(bottom = 10.dp)
                    .clip(CircleShape).background(scheme.surfaceContainer).padding(4.dp).selectableGroup()) {
                    listOf("My stats", "Leaderboard").forEachIndexed { index, title ->
                        val selected = comparing == (index == 1)
                        val tint by animateColorAsState(if (selected) scheme.secondaryContainer else scheme.surfaceContainer)
                        Box(Modifier.weight(1f).heightIn(min = 48.dp).clip(CircleShape).background(tint)
                            .selectable(selected, role = Role.Tab) { onCompare(index == 1) },
                            contentAlignment = Alignment.Center) {
                            Text(title, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelLarge,
                                color = if (selected) scheme.onSecondaryContainer else scheme.onSurfaceVariant)
                        }
                    }
                }
                Row(
                    Modifier.widthIn(max = 600.dp).fillMaxWidth().selectableGroup(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    for ((period, label) in listOf(7 to "7 days", 30 to "30 days", 0 to "All time")) {
                        val active = period == days
                        val fill by animateColorAsState(if (active) scheme.primary else scheme.surfaceContainerHigh)
                        Box(
                            Modifier.weight(1f).heightIn(min = 48.dp).clip(CircleShape)
                                .selectable(active, role = Role.Tab) { onPeriod(period) }
                                .padding(vertical = 4.dp).background(fill, CircleShape).padding(vertical = 10.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(label, style = MaterialTheme.typography.labelLarge,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                color = if (active) scheme.onPrimary else scheme.onSurface)
                        }
                    }
                }
            }
            when {
                comparing && boardFailed -> item {
                    Text("Couldn’t load the leaderboard.", Modifier.padding(top = 28.dp))
                    TextButton(onClick = onRefresh) { Text(stringResource(R.string.action_retry)) }
                }
                comparing && leaders == null -> item {
                    CircularProgressIndicator(Modifier.padding(top = 32.dp))
                }
                comparing -> {
                    val board = leaders.orEmpty()
                    item { FriendRank(board) }
                    itemsIndexed(board, key = { _, entry -> entry.id }) { _, entry -> LeaderRow(entry) }
                    item {
                        Text("Only accepted friends who share listening stats appear here. Listening time uses full song lengths.",
                            Modifier.widthIn(max = 600.dp).fillMaxWidth().padding(vertical = 16.dp),
                            style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                    }
                }
                failed -> item {
                    Text("Couldn’t read your listening history.", Modifier.padding(top = 32.dp))
                    TextButton(onClick = onRefresh) { Text(stringResource(R.string.action_retry)) }
                }
                report == null -> item {
                    LinearProgressIndicator(Modifier.padding(top = 16.dp).widthIn(max = 600.dp).fillMaxWidth())
                }
                report.plays == 0 -> item {
                    Column(
                        Modifier.widthIn(max = 420.dp).padding(horizontal = 24.dp, vertical = 72.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Record(Modifier.size(108.dp))
                        Text("No plays yet", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                        Text(
                            "Play songs from your library to see your listening habits here.",
                            color = scheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        )
                        if (days != 0) TextButton(onClick = { onPeriod(0) }) { Text("View all time") }
                    }
                }
                else -> {
                    item { ListeningSummary(report) }
                    item { ListeningChart(report.activity) }
                    item { RankingTabs(songs) { songs = it } }
                    val entries = if (songs) report.topTracks else report.topArtists
                    val queue = library?.tracks(report.topTracks.map { it.trackId }).orEmpty()
                    itemsIndexed(entries) { index, entry ->
                        val track = library?.byId?.get(entry.trackId)
                        RankingRow(index + 1, entry, track, songs) {
                            if (songs && track != null) onPlay(queue, queue.indexOf(track))
                            else if (!songs) onArtist(entry.name, track)
                        }
                    }
                    item {
                        Text(
                            "Listening time uses the full length of songs played on your account.",
                            Modifier.widthIn(max = 600.dp).fillMaxWidth().padding(top = 16.dp),
                            style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FriendRank(board: List<Leader>) {
    val me = board.firstOrNull { it.mine } ?: return
    val ahead = board.lastOrNull { it.plays > me.plays }
    val gap = (ahead?.plays ?: me.plays) - me.plays
    Surface(Modifier.widthIn(max = 600.dp).fillMaxWidth().padding(vertical = 14.dp),
        shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.primaryContainer) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Friends · Ranked by plays", style = MaterialTheme.typography.labelLarge)
            Text(if (board.size < 2) "Just you so far" else "You’re #" + me.rank + " of " + board.size,
                style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Text(when {
                board.size < 2 -> "Friends who share listening stats will appear here."
                ahead != null -> count(gap) + (if (gap == 1L) " play" else " plays") + " to catch " + ahead.name
                board.count { it.rank == 1 } > 1 -> "Tied for first place"
                else -> "You’re leading your friends"
            }, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun LeaderRow(entry: Leader) {
    val scheme = MaterialTheme.colorScheme
    val time = entry.seconds
    Surface(Modifier.widthIn(max = 600.dp).fillMaxWidth().padding(vertical = 3.dp),
        shape = RoundedCornerShape(18.dp), color = if (entry.mine) scheme.secondaryContainer else scheme.surfaceContainer) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("#" + count(entry.rank.toLong()), fontWeight = FontWeight.Bold,
                color = if (entry.mine) scheme.onSecondaryContainer else scheme.primary)
            Avatar(entry.name, entry.avatar, 40.dp)
            Column(Modifier.weight(1f)) {
                Text(if (entry.mine) "You" else entry.name, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(when {
                    time >= 3600 -> count(time / 3600) + "h " + (time / 60 % 60) + "m"
                    time >= 60 -> (time / 60).toString() + "m"
                    else -> time.toString() + "s"
                }, style = MaterialTheme.typography.bodySmall)
            }
            Text(count(entry.plays) + if (entry.plays == 1L) " play" else " plays", fontWeight = FontWeight.SemiBold)
        }
    }
}

private fun count(number: Long): String = NumberFormat.getIntegerInstance().format(number)

@Composable
private fun ListeningSummary(report: Listening) {
    val scheme = MaterialTheme.colorScheme
    val base = scheme.surfaceContainer
    val tint = lerp(base, scheme.primary, 0.24f)
    val time = buildAnnotatedString {
        val unit = SpanStyle(fontSize = 0.64.em, fontWeight = FontWeight.SemiBold)
        if (report.seconds >= 3600) {
            append(count(report.seconds / 3600))
            withStyle(unit) { append("h") }
            append("\u2004")
        }
        if (report.seconds >= 60) {
            append((report.seconds / 60 % 60).toString())
            withStyle(unit) { append("m") }
        } else {
            append(report.seconds.toString())
            withStyle(unit) { append("s") }
        }
    }
    Column(
        Modifier.widthIn(max = 600.dp).fillMaxWidth().padding(top = 12.dp)
            .clip(MaterialTheme.shapes.extraLarge)
            .background(Brush.linearGradient(listOf(tint, base))),
    ) {
        Box(Modifier.fillMaxWidth().heightIn(min = 126.dp).clip(androidx.compose.ui.graphics.RectangleShape)) {
            Box(Modifier.matchParentSize(), contentAlignment = Alignment.CenterEnd) {
                Record(Modifier.offset(x = 46.dp, y = 4.dp).requiredSize(164.dp))
            }
            Column(Modifier.align(Alignment.CenterStart).padding(start = 20.dp, end = 120.dp, top = 16.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(painterResource(R.drawable.ic_player_headphones), null, Modifier.size(18.dp))
                    Text("Listening time", style = MaterialTheme.typography.titleSmall)
                }
                Text(time, style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.5).sp, lineHeight = 48.sp, maxLines = 1,
                    autoSize = TextAutoSize.StepBased(minFontSize = 18.sp, maxFontSize = 42.sp, stepSize = 1.sp))
            }
        }
        Row(
            Modifier.fillMaxWidth().background(base).padding(vertical = 15.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SummaryCount(report.plays, "Plays")
            DividerMark()
            SummaryCount(report.tracks, "Songs")
            DividerMark()
            SummaryCount(report.artists, "Artists")
        }
    }
}

@Composable
private fun RowScope.SummaryCount(value: Int, label: String) {
    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(count(value.toLong()), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun DividerMark() {
    Box(Modifier.width(1.dp).height(28.dp).background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)))
}

/** The grooves and reflected light share one spindle, even when the record is cropped. */
@Composable
private fun Record(modifier: Modifier) {
    val label = lerp(MaterialTheme.colorScheme.primary, Color.White, 0.10f)
    Canvas(modifier) {
        val radius = size.minDimension / 2
        val black = Color(0xff0b0d11)
        val gleam = Color(0xff45464b)
        drawCircle(Brush.sweepGradient(
            0f to black, 0.10f to gleam, 0.16f to Color(0xff22242a), 0.21f to black,
            0.48f to black, 0.60f to gleam, 0.66f to Color(0xff22242a), 0.71f to black, 1f to black,
        ))
        for (line in 0..24) {
            drawCircle(
                Color.White.copy(alpha = if (line % 6 == 0) 0.16f else 0.055f),
                radius * (0.39f + line * 0.024f), style = Stroke(radius * 0.009f),
            )
        }
        drawCircle(black, radius * 0.37f)
        drawCircle(label, radius * 0.33f)
        drawCircle(Color.Black.copy(alpha = 0.18f), radius * 0.27f, style = Stroke(1.dp.toPx()))
        drawCircle(black, radius * 0.063f)
    }
}

@Composable
private fun RankingTabs(songs: Boolean, select: (Boolean) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Row(
        Modifier.widthIn(max = 600.dp).fillMaxWidth().padding(top = 12.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(Modifier.weight(1f).selectableGroup()) {
            for (songTab in listOf(true, false)) {
                val active = songs == songTab
                Column(
                    Modifier.weight(1f, fill = false).heightIn(min = 48.dp)
                        .selectable(active, role = Role.Tab) { select(songTab) }.padding(end = 16.dp),
                    verticalArrangement = Arrangement.Center,
                ) {
                    Text(
                        if (songTab) "Top songs" else "Top artists",
                        style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
                        autoSize = TextAutoSize.StepBased(12.sp, 16.sp), maxLines = 1,
                        color = if (active) scheme.onSurface else scheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.padding(top = 5.dp).size(24.dp, 3.dp)
                        .background(if (active) scheme.primary else Color.Transparent, CircleShape))
                }
            }
        }
        Text("Plays", Modifier.padding(bottom = 8.dp), style = MaterialTheme.typography.labelMedium,
            color = scheme.onSurfaceVariant)
    }
}

@Composable
private fun RankingRow(rank: Int, entry: Ranking, track: Track?, song: Boolean, action: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val url = LocalCoverUrls.current.track(track?.takeIf { it.hasCover }?.id)
    val enabled = !song || track != null
    Row(
        Modifier.widthIn(max = 600.dp).fillMaxWidth().clip(MaterialTheme.shapes.medium)
            .then(if (enabled) Modifier.clickable(
                role = Role.Button, onClickLabel = if (song) "Play song" else "Open artist", onClick = action,
            ) else Modifier)
            .padding(vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(rank.toString(), Modifier.widthIn(min = 26.dp),
            style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold,
            color = if (rank == 1) scheme.primary else scheme.onSurfaceVariant)
        val shape = if (song) RoundedCornerShape(11.dp) else CircleShape
        if (url != null) {
            Artwork(url, null, Modifier.size(44.dp), shape)
        } else {
            val accent = when (rank % 3) {
                1 -> scheme.primary
                2 -> scheme.tertiary
                else -> scheme.secondary
            }
            Box(Modifier.size(44.dp).background(lerp(scheme.surfaceContainer, accent, 0.15f), shape),
                contentAlignment = Alignment.Center) {
                if (song) Icon(painterResource(DowntifyIcons.Song), null, tint = scheme.onSurface)
                else Text(entry.name.take(1).uppercase(), fontWeight = FontWeight.Bold)
            }
        }
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(entry.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (song) Text(entry.artist, style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text(count(entry.plays.toLong()), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
    }
}
