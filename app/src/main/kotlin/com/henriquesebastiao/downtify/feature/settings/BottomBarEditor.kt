package com.henriquesebastiao.downtify.feature.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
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
import com.henriquesebastiao.downtify.ui.navigation.NavLabel
import com.henriquesebastiao.downtify.ui.navigation.TopLevelDestination as Tab
import com.henriquesebastiao.downtify.ui.navigation.barPreference
import kotlinx.coroutines.launch

@Composable
internal fun barSummary(value: String) = Tab.buttons(value).map { stringResource(it.label) }.joinToString(" · ")

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun BottomBarEditor(current: String, save: (String) -> Unit, close: () -> Unit) {
    var draft by rememberSaveable { mutableStateOf(Tab.buttons(current).barPreference()) }
    val buttons = remember(draft) { Tab.buttons(draft) }
    var preview by rememberSaveable { mutableStateOf(buttons.first()) }
    val full = buttons.size == Tab.MAX
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val colors = MaterialTheme.colorScheme
    val compact = LocalConfiguration.current.screenWidthDp < 350
    val landscape = LocalConfiguration.current.screenHeightDp < 460
    fun move(index: Int, to: Int) {
        if (to !in buttons.indices) return
        preview = buttons[index]
        draft = buttons.toMutableList().apply { add(to, removeAt(index)) }.barPreference()
    }
    BackHandler(onBack = close)
    SoundScaffold(topBar = {
        PageHeader(title = stringResource(R.string.settings_bottom_bar), onBack = close,
            backLabel = stringResource(R.string.action_back))
    }) { padding ->
        Column(Modifier.padding(padding).fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            Column(Modifier.widthIn(max = 600.dp).fillMaxSize().padding(horizontal = if (compact) 10.dp else 16.dp)) {
                val bar: @Composable () -> Unit = {
                    Surface(shape = RoundedCornerShape(16.dp), color = colors.surfaceContainerHigh) {
                        ShortNavigationBar(windowInsets = WindowInsets(0), containerColor = colors.surfaceContainerHigh) {
                            for (button in buttons) {
                                val selected = preview == button
                                ShortNavigationBarItem(
                                    selected = selected, onClick = { preview = button },
                                    icon = { Icon(painterResource(if (selected) button.selectedIcon else button.icon), null) },
                                    label = { NavLabel(stringResource(button.label), Modifier.padding(horizontal = 1.dp)) },
                                )
                            }
                        }
                    }
                }
                if (!landscape) bar()
                val hint = when {
                    full -> R.string.bar_full
                    Tab.defaults.any { it !in buttons } -> R.string.bar_drawer
                    else -> R.string.bar_hint
                }
                Text(stringResource(hint), Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 10.dp),
                    style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                LazyColumn(
                    Modifier.weight(1f).fillMaxWidth(), state = list,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (landscape) item("preview") { bar() }
                    item("current") { BarHeading(stringResource(R.string.bar_current), buttons.size.toString() + " / " + Tab.MAX) }
                    itemsIndexed(buttons, key = { _, tab -> tab.name }) { index, button ->
                        val label = stringResource(button.label)
                        val control = if (compact) Modifier.size(40.dp) else Modifier.size(48.dp)
                        Surface(Modifier.animateItem(), shape = RoundedCornerShape(18.dp), color = colors.surfaceContainer) {
                            Row(Modifier.fillMaxWidth().heightIn(min = 54.dp).padding(start = 14.dp, end = 4.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                BarLabel(button, label, compact)
                                IconButton({ move(index, index - 1) }, control, enabled = index > 0) {
                                    Icon(painterResource(DowntifyIcons.ArrowUpward), stringResource(R.string.bar_earlier, label),
                                        Modifier.size(20.dp))
                                }
                                IconButton({ move(index, index + 1) }, control, enabled = index < buttons.lastIndex) {
                                    Icon(painterResource(DowntifyIcons.ArrowUpward), stringResource(R.string.bar_later, label),
                                        Modifier.size(20.dp).rotate(180f))
                                }
                                IconButton({
                                    val next = buttons - button
                                    if (preview == button) preview = next.first()
                                    draft = next.barPreference()
                                }, control, enabled = buttons.size > Tab.MIN) {
                                    Icon(painterResource(DowntifyIcons.Remove), stringResource(R.string.bar_remove, label))
                                }
                            }
                        }
                    }
                    item("available") { BarHeading(stringResource(R.string.bar_available)) }
                    items(Tab.entries - buttons.toSet(), key = { it.name }) { button ->
                        val label = stringResource(button.label)
                        Surface(
                            onClick = {
                                draft = (buttons + button).barPreference()
                                preview = button
                                scope.launch { list.animateScrollToItem(0) }
                            },
                            enabled = !full, modifier = Modifier.animateItem(), shape = RoundedCornerShape(18.dp),
                            color = colors.surfaceContainer,
                        ) {
                            Row(Modifier.fillMaxWidth().heightIn(min = 54.dp).padding(horizontal = 14.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                BarLabel(button, label, compact)
                                Icon(painterResource(DowntifyIcons.Add), stringResource(R.string.bar_add, label),
                                    tint = if (full) colors.onSurfaceVariant.copy(alpha = .35f) else colors.primary)
                            }
                        }
                    }
                }
                Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton({
                        draft = Tab.defaults.barPreference()
                        preview = Tab.Home
                        scope.launch { list.animateScrollToItem(0) }
                    }, Modifier.weight(1f).heightIn(min = 48.dp)) { Text(stringResource(R.string.bar_reset)) }
                    Button({ save(draft); close() }, Modifier.weight(1f).heightIn(min = 48.dp)) {
                        Text(stringResource(R.string.bar_save))
                    }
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
private fun RowScope.BarLabel(button: Tab, label: String, compact: Boolean) {
    Icon(painterResource(button.icon), null, Modifier.size(if (compact) 20.dp else 22.dp),
        tint = MaterialTheme.colorScheme.primary)
    Spacer(Modifier.width(if (compact) 8.dp else 12.dp))
    Text(label, Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis,
        style = MaterialTheme.typography.titleSmall)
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
