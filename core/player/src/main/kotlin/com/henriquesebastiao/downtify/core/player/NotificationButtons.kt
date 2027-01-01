package com.henriquesebastiao.downtify.core.player

import android.content.Context
import android.os.Bundle
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.CommandButton
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand
import com.google.common.collect.ImmutableList
import com.henriquesebastiao.downtify.core.data.settings.NotificationAction
import com.henriquesebastiao.downtify.core.data.settings.NotificationControls
import com.henriquesebastiao.downtify.core.model.EpisodeIds
import com.henriquesebastiao.downtify.core.model.StreamIds

private const val LEFT_EXTRA = "simplysound.notification.left"
internal const val NOTIFICATION_SHUFFLE = "simplysound.notification.shuffle"
internal const val NOTIFICATION_REPEAT = "simplysound.notification.repeat"
internal const val NOTIFICATION_NEXT = "simplysound.notification.next"
internal const val NOTIFICATION_PREVIOUS = "simplysound.notification.previous"

internal val notificationCommands = listOf(
    NOTIFICATION_SHUFFLE, NOTIFICATION_REPEAT, NOTIFICATION_NEXT, NOTIFICATION_PREVIOUS,
).associateWith { SessionCommand(it, Bundle.EMPTY) }

/** Only explicit taps wrap. Reaching the end naturally still stops playback. */
internal fun handleNotificationAction(player: Player, action: String) {
    if (player.currentMediaItem == null) return
    when (action) {
        NOTIFICATION_SHUFFLE -> {
            player.repeatMode = Player.REPEAT_MODE_OFF
            player.shuffleModeEnabled = !player.shuffleModeEnabled
        }
        NOTIFICATION_REPEAT -> {
            player.shuffleModeEnabled = false
            player.repeatMode = if (player.repeatMode == Player.REPEAT_MODE_ONE) Player.REPEAT_MODE_OFF else Player.REPEAT_MODE_ONE
        }
        NOTIFICATION_NEXT -> {
            if (player.hasNextMediaItem()) {
                player.seekToNextMediaItem()
            } else if (!player.currentTimeline.isEmpty) {
                player.seekToDefaultPosition(player.currentTimeline.getFirstWindowIndex(player.shuffleModeEnabled))
            }
        }
        NOTIFICATION_PREVIOUS -> {
            if (player.hasPreviousMediaItem()) player.seekToPreviousMediaItem() else player.seekToDefaultPosition()
        }
    }
}

internal data class NotificationState(
    val id: String?,
    val previous: Boolean,
    val next: Boolean,
    val shuffle: Boolean,
    val repeat: Boolean,
) {
    companion object {
        fun read(player: Player): NotificationState {
            val commands = player.availableCommands
            return NotificationState(
                player.currentMediaItem?.mediaId,
                commands.containsAny(Player.COMMAND_SEEK_TO_PREVIOUS, Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM),
                commands.containsAny(Player.COMMAND_SEEK_TO_NEXT, Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM),
                player.shuffleModeEnabled,
                player.repeatMode == Player.REPEAT_MODE_ONE,
            )
        }
    }
}

/** Native transport actions take priority. Fill a missing transport slot before offering any extras. */
@UnstableApi
internal fun notificationButtons(
    context: Context,
    state: NotificationState,
    controls: NotificationControls,
    liked: Boolean,
): List<CommandButton> = buildList {
    val id = state.id ?: return@buildList
    fun addButton(action: String, icon: Int, label: Int, slot: Int, left: Boolean = false) {
        add(
            CommandButton.Builder(icon)
                .setDisplayName(context.getString(label))
                .setSessionCommand(notificationCommands[action] ?: SessionCommand(action, Bundle.EMPTY))
                .setSlots(slot)
                .setExtras(if (left) Bundle().apply { putBoolean(LEFT_EXTRA, true) } else Bundle.EMPTY)
                .build(),
        )
    }
    if (!state.previous) {
        addButton(NOTIFICATION_PREVIOUS, CommandButton.ICON_PREVIOUS, R.string.notification_previous, CommandButton.SLOT_BACK)
    }
    if (!state.next) {
        addButton(NOTIFICATION_NEXT, CommandButton.ICON_NEXT, R.string.notification_next, CommandButton.SLOT_FORWARD)
    }
    fun extra(action: NotificationAction, left: Boolean) {
        when (action) {
            NotificationAction.Shuffle -> addButton(
                NOTIFICATION_SHUFFLE,
                if (state.shuffle) CommandButton.ICON_SHUFFLE_ON else CommandButton.ICON_SHUFFLE_OFF,
                if (state.shuffle) R.string.notification_shuffle_off else R.string.notification_shuffle_on,
                CommandButton.SLOT_OVERFLOW, left,
            )
            NotificationAction.Repeat -> addButton(
                NOTIFICATION_REPEAT,
                if (state.repeat) CommandButton.ICON_REPEAT_ONE else CommandButton.ICON_REPEAT_OFF,
                if (state.repeat) R.string.notification_repeat_off else R.string.notification_repeat_on,
                CommandButton.SLOT_OVERFLOW, left,
            )
            NotificationAction.Like -> if (!EpisodeIds.isEpisode(id) && !StreamIds.isStream(id)) {
                addButton(
                    PlaybackService.ACTION_TOGGLE_LIKE,
                    if (liked) CommandButton.ICON_HEART_FILLED else CommandButton.ICON_HEART_UNFILLED,
                    if (liked) R.string.player_unlike else R.string.player_like,
                    CommandButton.SLOT_OVERFLOW, left,
                )
            }
            NotificationAction.None -> Unit
        }
    }
    extra(controls.left, true)
    if (controls.right != controls.left) extra(controls.right, false)
}

/** Older media notifications render in list order. Media3 still picks the three transport slots for compact mode. */
@UnstableApi
internal class PlayerNotificationProvider(context: Context) : DefaultMediaNotificationProvider(context) {
    public override fun getMediaButtons(
        session: MediaSession,
        playerCommands: Player.Commands,
        mediaButtonPreferences: ImmutableList<CommandButton>,
        showPauseButton: Boolean,
    ): ImmutableList<CommandButton> {
        val buttons = super.getMediaButtons(session, playerCommands, mediaButtonPreferences, showPauseButton)
        return ImmutableList.copyOf(buttons.sortedByDescending { it.extras.getBoolean(LEFT_EXTRA) })
    }
}
