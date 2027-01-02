package com.henriquesebastiao.downtify.feature.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.platform.LocalLayoutDirection
import kotlin.math.roundToInt
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.henriquesebastiao.downtify.R
import com.henriquesebastiao.downtify.core.data.settings.LibraryTab
import com.henriquesebastiao.downtify.feature.library.label
import com.henriquesebastiao.downtify.core.designsystem.component.DowntifyIcons
import com.henriquesebastiao.downtify.core.designsystem.component.PageHeader
import com.henriquesebastiao.downtify.ui.navigation.TopLevelDestination as Tab
import com.henriquesebastiao.downtify.ui.navigation.barPreference

@Composable
internal fun barSummary(value: String) = Tab.buttons(value).map { stringResource(it.label) }.joinToString(" · ")

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun BottomBarEditor(current: String, save: (String) -> Unit, close: () -> Unit) {
    var draft by rememberSaveable { mutableStateOf(Tab.buttons(current).barPreference()) }
    val buttons = remember(draft) { Tab.buttons(draft) }
    val colors = MaterialTheme.colorScheme
    val short = LocalConfiguration.current.screenHeightDp < 480
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val scroll = rememberScrollState()
    val holdToDrag by remember { derivedStateOf { scroll.maxValue in 1 until Int.MAX_VALUE } }
    var dragging by remember { mutableStateOf<Tab?>(null) }
    var finger by remember { mutableStateOf(Offset.Zero) }
    var containerWidth by remember { mutableIntStateOf(0) }
    var origin by remember { mutableStateOf(Offset.Zero) }
    var bar by remember { mutableStateOf(Rect.Zero) }
    var pool by remember { mutableStateOf(Rect.Zero) }
    fun slot(): Int {
        if (finger !in bar || bar.width <= 0f) return -1
        val x = if (rtl) bar.right - finger.x else finger.x - bar.left
        return (x * Tab.MAX / bar.width).toInt().coerceIn(0, minOf(Tab.MAX - 1, buttons.size))
    }
    fun place(tab: Tab, index: Int) {
        val next = (buttons - tab).toMutableList()
        if (index >= 0) next.add(index.coerceAtMost(next.size), tab)
        if (next.size in Tab.MIN..Tab.MAX) draft = next.barPreference()
    }
    fun drop() {
        dragging?.let {
            if (finger in bar) place(it, slot())
            else if (finger in pool) place(it, -1)
        }
        dragging = null
    }
    @Composable
    fun Tile(tab: Tab, index: Int, modifier: Modifier) {
        val active = index >= 0
        val label = stringResource(tab.label)
        val action = stringResource(if (active) R.string.bar_remove else R.string.bar_add, label)
        val enabled = if (active) buttons.size > Tab.MIN else buttons.size < Tab.MAX
        val earlier = stringResource(R.string.bar_earlier, label)
        val later = stringResource(R.string.bar_later, label)
        var start by remember { mutableStateOf(Offset.Zero) }
        val finish by rememberUpdatedState(::drop)
        val highlighted = dragging != null && active && slot() == index
        Column(modifier.onGloballyPositioned { start = it.positionInRoot() }
            .background(if (highlighted) colors.primary.copy(alpha = .2f) else androidx.compose.ui.graphics.Color.Transparent,
                RoundedCornerShape(16.dp))
            .semantics {
                contentDescription = action
                customActions = buildList {
                    if (index > 0) add(CustomAccessibilityAction(earlier) { place(tab, index - 1); true })
                    if (active && index < buttons.lastIndex) add(CustomAccessibilityAction(later) { place(tab, index + 1); true })
                }
            }
            .then(if (!enabled) Modifier else Modifier.pointerInput(tab, draft, holdToDrag) {
                val begin: (Offset) -> Unit = { finger = start + it; dragging = tab }
                val cancel: () -> Unit = { dragging = null }
                val move: (PointerInputChange, Offset) -> Unit = { change, _ ->
                    change.consume()
                    finger = start + change.position
                }
                if (!active && holdToDrag) {
                    detectDragGesturesAfterLongPress(begin, { finish() }, cancel, move)
                } else {
                    detectDragGestures(begin, { finish() }, cancel, move)
                }
            })
            .clickable(enabled = enabled) { place(tab, if (active) -1 else buttons.size) },
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            val faded = dragging == tab || (!active && !enabled)
            Box(contentAlignment = Alignment.Center) {
                Box(Modifier.size(if (short) 36.dp else 42.dp).background(
                    if (active) colors.primaryContainer else colors.surfaceContainerHighest, CircleShape),
                    contentAlignment = Alignment.Center) {
                    Icon(painterResource(if (active) tab.selectedIcon else tab.icon), null, Modifier.size(21.dp),
                        tint = (if (active) colors.onPrimaryContainer else colors.onSurface).copy(alpha = if (faded) .32f else 1f))
                }
                if (enabled) Icon(painterResource(if (active) DowntifyIcons.Remove else DowntifyIcons.Add), null,
                    Modifier.align(Alignment.TopEnd).size(15.dp).background(colors.primary, CircleShape).padding(2.dp),
                    tint = colors.onPrimary)
            }
            Spacer(Modifier.height(4.dp))
            Text(label, style = MaterialTheme.typography.labelSmall,
                fontSize = if (active && label.length >= 9) 9.sp else 11.sp, letterSpacing = 0.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                color = colors.onSurface.copy(alpha = if (faded) .38f else 1f))
        }
    }
    BackHandler(onBack = close)
    SoundScaffold(topBar = {
        PageHeader(title = stringResource(R.string.settings_bottom_bar), onBack = close,
            backLabel = stringResource(R.string.action_back))
    }) { padding ->
        Box(Modifier.padding(padding).fillMaxSize().onGloballyPositioned { origin = it.positionInRoot(); containerWidth = it.size.width },
            contentAlignment = Alignment.TopCenter) {
            Column(Modifier.widthIn(max = 560.dp).fillMaxSize().padding(horizontal = 12.dp)) {
                if (!short) {
                    BarHeading(stringResource(R.string.bar_current), buttons.size.toString() + " / 5")
                    Text(stringResource(R.string.bar_hint), Modifier.padding(start = 6.dp, bottom = 12.dp),
                        style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                }
                Row(Modifier.fillMaxWidth().background(colors.surfaceContainer, RoundedCornerShape(24.dp))
                    .padding(6.dp).onGloballyPositioned { bar = it.boundsInRoot() },
                    verticalAlignment = Alignment.CenterVertically) {
                    repeat(Tab.MAX) { i ->
                        val tab = buttons.getOrNull(i)
                        val cell = Modifier.weight(1f).height(if (short) 62.dp else 82.dp)
                        if (tab != null) Tile(tab, i, cell)
                        else Box(cell, contentAlignment = Alignment.Center) {
                            val hover = dragging != null && slot() == i
                            Box(Modifier.size(40.dp).border(1.dp, if (hover) colors.primary else colors.outlineVariant, CircleShape),
                                contentAlignment = Alignment.Center) {
                                Icon(painterResource(DowntifyIcons.Add), null, Modifier.size(18.dp),
                                    tint = if (hover) colors.primary else colors.outline)
                            }
                        }
                    }
                }
                Column(Modifier.weight(1f).fillMaxWidth().onGloballyPositioned { pool = it.boundsInRoot() }) {
                    BarHeading(stringResource(R.string.bar_available), if (holdToDrag) "Hold to drag" else null)
                    val removing = dragging in buttons && finger in pool
                    Column(Modifier.fillMaxWidth().background(if (removing) colors.secondaryContainer else colors.surfaceContainerLow,
                        RoundedCornerShape(24.dp)).verticalScroll(scroll).padding(6.dp)) {
                        if (buttons.size == Tab.MAX) Text(stringResource(R.string.bar_full), Modifier.padding(8.dp),
                            style = MaterialTheme.typography.bodySmall, color = colors.primary)
                        val columns = if (short) 7 else 4
                        (Tab.entries - buttons.toSet()).chunked(columns).forEach { row ->
                            Row(Modifier.fillMaxWidth()) {
                                row.forEach { Tile(it, -1, Modifier.weight(1f).height(if (short) 64.dp else 82.dp)) }
                                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                            }
                        }
                        Text(stringResource(R.string.bar_drawer), Modifier.padding(10.dp),
                            style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                    }
                }
                Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton({ draft = Tab.defaults.barPreference() }, Modifier.weight(1f)) { Text(stringResource(R.string.bar_reset)) }
                    Button({ save(draft); close() }, Modifier.weight(1f)) { Text(stringResource(R.string.bar_save)) }
                }
            }
            dragging?.let { tab ->
                Box(Modifier.align(Alignment.TopStart).absoluteOffset {
                    val point = finger - origin
                    val rtlOffset = if (rtl) containerWidth - 54.dp.roundToPx() else 0
                    IntOffset(point.x.roundToInt() - 27.dp.roundToPx() - rtlOffset, point.y.roundToInt() - 40.dp.roundToPx())
                }.size(54.dp).background(colors.primary, CircleShape), contentAlignment = Alignment.Center) {
                    Icon(painterResource(tab.selectedIcon), null, tint = colors.onPrimary)
                }
            }
        }
    }
}

@Composable
private fun BarHeading(text: String, count: String? = null) {
    Row(Modifier.fillMaxWidth().padding(start = 6.dp, end = 8.dp, top = 10.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(text, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleMedium)
        if (count != null) Text(count, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
    }
}

@Composable
internal fun LibraryOrderDialog(current: List<LibraryTab>, save: (List<LibraryTab>) -> Unit, close: () -> Unit) {
    var draft by rememberSaveable { mutableStateOf(current.joinToString(",") { it.name }) }
    val order = remember(draft) { LibraryTab.ordered(draft) }
    fun move(index: Int, delta: Int) {
        val copy = order.toMutableList()
        copy.add(index + delta, copy.removeAt(index))
        draft = copy.joinToString(",") { it.name }
    }
    AlertDialog(
        onDismissRequest = close,
        title = { Text("Library tab order") },
        text = {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                itemsIndexed(order, key = { _, tab -> tab.name }) { index, tab ->
                    val label = stringResource(tab.label)
                    Surface(Modifier.animateItem(), shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                        Row(Modifier.fillMaxWidth().padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                            IconButton({ move(index, -1) }, enabled = index > 0) {
                                Icon(painterResource(DowntifyIcons.ArrowUpward), stringResource(R.string.bar_earlier, label))
                            }
                            IconButton({ move(index, 1) }, enabled = index < order.lastIndex) {
                                Icon(painterResource(DowntifyIcons.ArrowUpward), stringResource(R.string.bar_later, label),
                                    Modifier.rotate(180f))
                            }
                        }
                    }
                }
                item { TextButton({ draft = "" }) { Text("Reset order") } }
            }
        },
        dismissButton = { TextButton(close) { Text("Cancel") } },
        confirmButton = { Button({ save(order); close() }) { Text("Save") } },
    )
}
