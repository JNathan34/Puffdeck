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
        NOTIFICATION_SHUFFLE -> advanceMode(player)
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

@UnstableApi
private fun fallbackButton(context: Context, previous: Boolean): CommandButton {
    val action = if (previous) NOTIFICATION_PREVIOUS else NOTIFICATION_NEXT
    return CommandButton.Builder(if (previous) CommandButton.ICON_PREVIOUS else CommandButton.ICON_NEXT)
        .setSessionCommand(notificationCommands.getValue(action))
        .setDisplayName(context.getString(if (previous) R.string.notification_previous else R.string.notification_next))
        .setSlots(if (previous) CommandButton.SLOT_BACK else CommandButton.SLOT_FORWARD)
        .build()
}

private fun canLike(id: String) = !EpisodeIds.isEpisode(id) && !StreamIds.isStream(id)

/** Native transport actions take priority. Fill a missing transport slot before offering any extras. */
@UnstableApi
internal fun notificationButtons(
    context: Context,
    state: NotificationState,
    controls: NotificationControls,
    liked: Boolean,
): List<CommandButton> = buildList {
    val id = state.id ?: return@buildList
    fun addButton(action: String, icon: Int, label: Int, left: Boolean) {
        add(
            CommandButton.Builder(icon)
                .setDisplayName(context.getString(label))
                .setSessionCommand(notificationCommands[action] ?: SessionCommand(action, Bundle.EMPTY))
                .setSlots(CommandButton.SLOT_OVERFLOW)
                .setExtras(if (left) Bundle().apply { putBoolean(LEFT_EXTRA, true) } else Bundle.EMPTY)
                .build(),
        )
    }
    if (!state.previous) add(fallbackButton(context, previous = true))
    if (!state.next) add(fallbackButton(context, previous = false))
    // The system lays out overflow buttons around the fixed transport trio.
    // A lone extra can otherwise displace a skip button on a compact player.
    if (!controls.showExtras || controls.left == controls.right) return@buildList
    val needsLike = controls.left == NotificationAction.Like || controls.right == NotificationAction.Like
    if (needsLike && !canLike(id)) return@buildList

    fun extra(action: NotificationAction, left: Boolean) {
        when (action) {
            NotificationAction.Shuffle -> addButton(
                NOTIFICATION_SHUFFLE,
                when {
                    state.repeat && controls.left != NotificationAction.Repeat && controls.right != NotificationAction.Repeat ->
                        CommandButton.ICON_REPEAT_ONE
                    state.shuffle -> CommandButton.ICON_SHUFFLE_ON
                    else -> CommandButton.ICON_SHUFFLE_OFF
                },
                when {
                    state.repeat -> R.string.notification_repeat_off
                    state.shuffle -> R.string.notification_repeat_on
                    else -> R.string.notification_shuffle_on
                },
                left,
            )
            NotificationAction.Repeat -> addButton(
                NOTIFICATION_REPEAT,
                if (state.repeat) CommandButton.ICON_REPEAT_ONE else CommandButton.ICON_REPEAT_OFF,
                if (state.repeat) R.string.notification_repeat_off else R.string.notification_repeat_on,
                left,
            )
            NotificationAction.Like -> addButton(
                PlaybackService.ACTION_TOGGLE_LIKE,
                if (liked) CommandButton.ICON_HEART_FILLED else CommandButton.ICON_HEART_UNFILLED,
                if (liked) R.string.player_unlike else R.string.player_like,
                left,
            )
        }
    }
    extra(controls.left, true)
    extra(controls.right, false)
}

/** Older media notifications render in list order. Media3 still picks the three transport slots for compact mode. */
@UnstableApi
internal class PlayerNotificationProvider(private val app: Context) : DefaultMediaNotificationProvider(app) {
    public override fun getMediaButtons(
        session: MediaSession,
        playerCommands: Player.Commands,
        mediaButtonPreferences: ImmutableList<CommandButton>,
        showPauseButton: Boolean,
    ): ImmutableList<CommandButton> {
        val id = session.player.currentMediaItem?.mediaId
            ?: return super.getMediaButtons(session, playerCommands, mediaButtonPreferences, showPauseButton)
        // A skip can change the player's commands before the new preferences arrive.
        // Always resolve the transport against the commands for this notification.
        val preferences = ImmutableList.builder<CommandButton>()
        if (!playerCommands.containsAny(Player.COMMAND_SEEK_TO_PREVIOUS, Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)) {
            preferences.add(fallbackButton(app, previous = true))
        }
        if (!playerCommands.containsAny(Player.COMMAND_SEEK_TO_NEXT, Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)) {
            preferences.add(fallbackButton(app, previous = false))
        }
        val extras = mediaButtonPreferences.filter { it.slots[0] == CommandButton.SLOT_OVERFLOW }
        if (extras.size == 2 && extras.all { it.isEnabled } &&
            (canLike(id) || extras.none { it.sessionCommand?.customAction == PlaybackService.ACTION_TOGGLE_LIKE })
        ) {
            preferences.addAll(extras)
        }
        val buttons = super.getMediaButtons(session, playerCommands, preferences.build(), showPauseButton)
        return ImmutableList.copyOf(buttons.sortedByDescending { it.extras.getBoolean(LEFT_EXTRA) })
    }
}
