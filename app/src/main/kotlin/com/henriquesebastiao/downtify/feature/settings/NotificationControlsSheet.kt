package com.henriquesebastiao.downtify.feature.settings

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.henriquesebastiao.downtify.R
import com.henriquesebastiao.downtify.core.data.settings.NotificationAction
import com.henriquesebastiao.downtify.core.data.settings.NotificationControls
import com.henriquesebastiao.downtify.core.designsystem.component.ChoiceGroup
import com.henriquesebastiao.downtify.core.designsystem.component.DowntifyIcons
import com.henriquesebastiao.downtify.ui.common.PuffSheet

private val NotificationAction.label: Int get() = when (this) {
    NotificationAction.Shuffle -> R.string.notification_shuffle
    NotificationAction.Like -> R.string.notification_like
    NotificationAction.Repeat -> R.string.notification_repeat
}

private val NotificationAction.icon: Int get() = when (this) {
    NotificationAction.Shuffle -> DowntifyIcons.Shuffle
    NotificationAction.Like -> DowntifyIcons.Favorite
    NotificationAction.Repeat -> DowntifyIcons.RepeatOne
}

@Composable
internal fun notificationSummary(controls: NotificationControls) = if (!controls.showExtras) {
    stringResource(R.string.notification_three)
} else stringResource(
    R.string.notification_summary, stringResource(controls.left.label), stringResource(controls.right.label),
)

@Composable
internal fun NotificationControlsSheet(
    current: NotificationControls,
    onSave: (NotificationControls) -> Unit,
    dismiss: () -> Unit,
) {
    var left by rememberSaveable { mutableStateOf(current.left) }
    var right by rememberSaveable { mutableStateOf(current.right) }
    var editingLeft by rememberSaveable { mutableStateOf(true) }
    var showExtras by rememberSaveable { mutableStateOf(current.showExtras) }
    val controls = NotificationControls(left, right, showExtras)
    val colors = MaterialTheme.colorScheme
    val selected = if (editingLeft) left else right
    val other = if (editingLeft) right else left
    PuffSheet(dismiss) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(stringResource(R.string.notification_controls), style = MaterialTheme.typography.headlineSmall)
            ChoiceGroup(
                options = listOf(false, true),
                selected = showExtras,
                label = { stringResource(if (it) R.string.notification_five else R.string.notification_three) },
                onSelect = { showExtras = it },
                containerColor = colors.surfaceContainerHigh,
            )
            Surface(shape = RoundedCornerShape(28.dp), color = colors.surfaceContainerHigh) {
                Column {
                    Row(Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        ExampleSong(compact = true)
                    }
                    Row(
                        Modifier.fillMaxWidth().padding(12.dp).selectableGroup(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = if (showExtras) Arrangement.SpaceBetween
                            else Arrangement.spacedBy(32.dp, Alignment.CenterHorizontally),
                    ) {
                        @Composable
                        fun edge(isLeft: Boolean) {
                            val action = if (isLeft) left else right
                            val focused = isLeft == editingLeft
                            Surface(
                                modifier = Modifier.size(48.dp).clip(CircleShape)
                                    .selectable(focused, role = Role.Tab) { editingLeft = isLeft },
                                shape = CircleShape,
                                color = if (focused) colors.primaryContainer else colors.surfaceContainerLow,
                                contentColor = if (focused) colors.onPrimaryContainer else colors.onSurfaceVariant,
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(painterResource(action.icon), stringResource(
                                        if (isLeft) R.string.notification_left else R.string.notification_right,
                                    ))
                                }
                            }
                        }
                        if (showExtras) edge(true)
                        Icon(painterResource(DowntifyIcons.Previous), null)
                        Surface(shape = CircleShape, color = colors.primary, modifier = Modifier.size(48.dp)) {
                            Box(contentAlignment = Alignment.Center) { Icon(painterResource(DowntifyIcons.Pause), null) }
                        }
                        Icon(painterResource(DowntifyIcons.Next), null)
                        if (showExtras) edge(false)
                    }
                }
            }
            Text(stringResource(if (showExtras) R.string.notification_hint else R.string.notification_trio_hint), color = colors.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium)
            if (showExtras) {
                Text(stringResource(if (editingLeft) R.string.notification_left else R.string.notification_right),
                    style = MaterialTheme.typography.titleMedium)
                Surface(shape = RoundedCornerShape(24.dp), color = colors.surfaceContainer) {
                    Column(Modifier.selectableGroup()) {
                        NotificationAction.entries.forEach { action ->
                            val active = selected == action
                            Row(
                                Modifier.fillMaxWidth().selectable(active, role = Role.RadioButton) {
                                    val updated = controls.select(editingLeft, action)
                                    left = updated.left
                                    right = updated.right
                                }.heightIn(min = 52.dp).padding(horizontal = 16.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(painterResource(action.icon), null, tint = if (active) colors.primary else colors.onSurfaceVariant)
                                Text(stringResource(action.label), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                                if (active) Icon(painterResource(DowntifyIcons.Check), null, tint = colors.primary)
                                else if (action == other) {
                                    Text(stringResource(R.string.notification_swap), style = MaterialTheme.typography.labelMedium,
                                        color = colors.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(onClick = {
                    showExtras = true
                    left = NotificationControls().left
                    right = NotificationControls().right
                }, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) { Text(stringResource(R.string.notification_reset)) }
                Button(onClick = { onSave(controls); dismiss() }, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.notification_save))
                }
            }
        }
    }
}
