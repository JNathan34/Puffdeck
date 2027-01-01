package com.henriquesebastiao.downtify.core.player

import android.os.Bundle
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.CommandButton
import androidx.media3.session.MediaController
import androidx.media3.session.MediaNotification
import androidx.media3.session.SessionCommand
import androidx.media3.session.MediaSession
import com.google.common.collect.ImmutableList
import com.henriquesebastiao.downtify.core.data.settings.NotificationAction
import com.henriquesebastiao.downtify.core.data.settings.NotificationControls
import io.mockk.every
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@UnstableApi
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NotificationButtonsTest {
    private fun withPlayer(test: (ExoPlayer, MediaSession) -> Unit) {
        val app = RuntimeEnvironment.getApplication()
        val player = ExoPlayer.Builder(app).setLooper(Looper.getMainLooper()).build()
        val session = MediaSession.Builder(app, player).build()
        try {
            test(player, session)
        } finally {
            session.release()
            player.release()
        }
    }

    private fun song(id: Int) = MediaItem.Builder().setMediaId(id.toString()).setUri("file:///$id.mp3").build()

    @Test
    fun transportStaysCenteredAcrossQueueAndWithExtrasDisabled() = withPlayer { player, session ->
        val app = RuntimeEnvironment.getApplication()
        val provider = PlayerNotificationProvider(app)
        val middle = listOf(CommandButton.ICON_PREVIOUS, CommandButton.ICON_PAUSE, CommandButton.ICON_NEXT)
        fun buttons(controls: NotificationControls): List<CommandButton> {
            val prefs = notificationButtons(app, NotificationState.read(player), controls, liked = false)
            return provider.getMediaButtons(session, player.availableCommands, ImmutableList.copyOf(prefs), true)
        }
        for (size in listOf(1, 3)) {
            player.setMediaItems(List(size, ::song))
            repeat(size) { index ->
                player.seekToDefaultPosition(index)
                val row = buttons(NotificationControls())
                assertEquals(listOf(CommandButton.ICON_SHUFFLE_OFF) + middle + CommandButton.ICON_HEART_UNFILLED,
                    row.map { it.icon })
                assertEquals(middle, buttons(NotificationControls(showExtras = false)).map { it.icon })
                if (index == size - 1) assertEquals(NOTIFICATION_NEXT, row[3].sessionCommand?.customAction)
                else assertEquals(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM, row[3].playerCommand)
            }
            handleNotificationAction(player, NOTIFICATION_NEXT)
            assertEquals(0, player.currentMediaItemIndex)
            assertEquals(Player.REPEAT_MODE_OFF, player.repeatMode)
        }
    }

    @Test
    @Config(sdk = [31])
    fun compactViewOnlyUsesTheThreeTransportButtons() = withPlayer { player, session ->
        player.setMediaItem(song(1))
        val app = RuntimeEnvironment.getApplication()
        val provider = PlayerNotificationProvider(app)
        val factory = mockk<MediaNotification.ActionFactory>(relaxed = true)
        every { factory.createMediaAction(any(), any(), any(), any()) } answers {
            NotificationCompat.Action.Builder(1, arg<CharSequence>(2), null).build()
        }
        every { factory.createCustomActionFromCustomCommandButton(any(), any()) } answers {
            NotificationCompat.Action.Builder(1, arg<CommandButton>(1).displayName, null).build()
        }
        fun compact(controls: NotificationControls): List<String> {
            val prefs = notificationButtons(app, NotificationState.read(player), controls, liked = false)
            val notification = provider.createNotification(session, ImmutableList.copyOf(prefs), factory) {}.notification
            val indices = checkNotNull(notification.extras.getIntArray("android.compactActions"))
            assertEquals(3, indices.size)
            return indices.map { notification.actions[it].title.toString() }
        }
        val center = compact(NotificationControls(showExtras = false))
        assertEquals(center, compact(NotificationControls()))
        assertEquals(center, compact(NotificationControls(left = NotificationAction.Like, right = NotificationAction.Repeat)))
        player.setMediaItem(song(2).buildUpon().setMediaId("stream:demo").build())
        assertEquals(center, compact(NotificationControls()))
    }

    @Test
    fun bothOptionalButtonsDisappearTogetherWhenEitherCannotBeShown() = withPlayer { player, session ->
        val app = RuntimeEnvironment.getApplication()
        val provider = PlayerNotificationProvider(app)
        for (id in listOf("library", "stream:demo", "episode:81")) {
            player.setMediaItem(song(1).buildUpon().setMediaId(id).build())
            for (left in NotificationAction.entries) for (right in NotificationAction.entries) {
                for (enabled in listOf(true, false)) {
                    val controls = NotificationControls(left, right, enabled)
                    val prefs = notificationButtons(app, NotificationState.read(player), controls, false)
                    val needsLike = left == NotificationAction.Like || right == NotificationAction.Like
                    val five = enabled && left != right && (id == "library" || !needsLike)
                    assertEquals(if (five) 2 else 0, prefs.count { it.slots[0] == CommandButton.SLOT_OVERFLOW })
                    for (paused in listOf(true, false)) {
                        val row = provider.getMediaButtons(session, player.availableCommands, ImmutableList.copyOf(prefs), !paused)
                        val icons = row.map { it.icon }
                        assertEquals(if (five) 5 else 3, icons.size)
                        assertEquals(CommandButton.ICON_PREVIOUS, icons[icons.size / 2 - 1])
                        assertEquals(if (paused) CommandButton.ICON_PLAY else CommandButton.ICON_PAUSE, icons[icons.size / 2])
                        assertEquals(CommandButton.ICON_NEXT, icons[icons.size / 2 + 1])
                    }
                }
            }
        }
    }

    @Test
    fun transitionsAndPartiallyFilteredPreferencesKeepTheTransportIntact() = withPlayer { player, session ->
        val app = RuntimeEnvironment.getApplication()
        val provider = PlayerNotificationProvider(app)
        player.setMediaItems(List(3, ::song))
        player.seekToDefaultPosition(1)
        val prefs = notificationButtons(app, NotificationState.read(player), NotificationControls(), false)
        player.seekToDefaultPosition(2)
        val trio = listOf(CommandButton.ICON_PREVIOUS, CommandButton.ICON_PLAY, CommandButton.ICON_NEXT)
        fun row(actions: List<CommandButton>) = provider.getMediaButtons(
            session, player.availableCommands, ImmutableList.copyOf(actions), false,
        ).map { it.icon }
        assertEquals(listOf(CommandButton.ICON_SHUFFLE_OFF) + trio + CommandButton.ICON_HEART_UNFILLED, row(prefs))
        assertEquals(trio, row(prefs.take(1)))
        assertEquals(trio, row(prefs.takeLast(1)))
        player.setMediaItem(song(1).buildUpon().setMediaId("episode:9").build())
        assertEquals(trio, row(prefs))
    }

    @Test
    fun notificationControllerOffersNextBeforeOptionalActionsOnLastSong() {
        val app = RuntimeEnvironment.getApplication()
        val player = ExoPlayer.Builder(app).setLooper(Looper.getMainLooper()).build()
        val callback = object : MediaSession.Callback {
            override fun onConnect(session: MediaSession, controller: MediaSession.ControllerInfo): MediaSession.ConnectionResult {
                val commands = MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS.buildUpon()
                    .add(SessionCommand(PlaybackService.ACTION_TOGGLE_LIKE, Bundle.EMPTY))
                notificationCommands.values.forEach { commands.add(it) }
                return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                    .setAvailableSessionCommands(commands.build()).build()
            }
        }
        val session = MediaSession.Builder(app, player).setCallback(callback).build()
        val connection = MediaController.Builder(app, session.token)
            .setConnectionHints(Bundle().apply { putBoolean(MediaController.KEY_MEDIA_NOTIFICATION_CONTROLLER_FLAG, true) })
            .buildAsync()
        try {
            shadowOf(Looper.getMainLooper()).idle()
            check(connection.isDone)
            val controller = connection.get()
            player.setMediaItems(List(3, ::song))
            fun actionsAt(index: Int): List<String> {
                player.seekToDefaultPosition(index)
                session.setMediaButtonPreferences(notificationButtons(app, NotificationState.read(player), NotificationControls(), false))
                shadowOf(Looper.getMainLooper()).idle()
                assertTrue(controller.isCommandAvailable(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM))
                assertEquals(index < 2, controller.isCommandAvailable(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM))
                val buttons = controller.mediaButtonPreferences
                assertTrue(buttons.all { it.isEnabled })
                if (index == 2) assertEquals(CommandButton.SLOT_FORWARD, buttons.first().slots[0])
                return buttons.map { checkNotNull(it.sessionCommand).customAction }
            }
            val extras = listOf(NOTIFICATION_SHUFFLE, PlaybackService.ACTION_TOGGLE_LIKE)
            assertEquals(extras, actionsAt(1))
            assertEquals(listOf(NOTIFICATION_NEXT) + extras, actionsAt(2))
        } finally {
            MediaController.releaseFuture(connection)
            session.release()
            player.release()
        }
    }

    @Test
    fun modeFollowsNotificationWidgetAndPlayerWithoutChangingTheQueue() = withPlayer { player, _ ->
        val app = RuntimeEnvironment.getApplication()
        player.setMediaItems(List(4, ::song), 1, 17_000L)
        fun checkMode(shuffle: Boolean, repeat: Int, icon: Int) {
            assertEquals(shuffle, player.shuffleModeEnabled)
            assertEquals(repeat, player.repeatMode)
            assertEquals("1", player.currentMediaItem?.mediaId)
            assertEquals(17_000L, player.currentPosition)
            assertFalse(player.playWhenReady)
            assertEquals(List(4) { it.toString() }, List(player.mediaItemCount) { player.getMediaItemAt(it).mediaId })
            val buttons = notificationButtons(app, NotificationState.read(player), NotificationControls(), false)
            assertEquals(icon, buttons.single { it.sessionCommand?.customAction == NOTIFICATION_SHUFFLE }.icon)
        }
        repeat(2) { round ->
            checkMode(false, Player.REPEAT_MODE_OFF, CommandButton.ICON_SHUFFLE_OFF)
            handleNotificationAction(player, NOTIFICATION_SHUFFLE)
            checkMode(true, Player.REPEAT_MODE_OFF, CommandButton.ICON_SHUFFLE_ON)
            if (round == 0) handleNotificationAction(player, NOTIFICATION_SHUFFLE) else WidgetAction.MODE.applyTo(player)
            checkMode(false, Player.REPEAT_MODE_ONE, CommandButton.ICON_REPEAT_ONE)
            if (round == 0) handleNotificationAction(player, NOTIFICATION_SHUFFLE) else advanceMode(player)
            checkMode(false, Player.REPEAT_MODE_OFF, CommandButton.ICON_SHUFFLE_OFF)
        }
    }

    @Test
    fun extrasFollowLikesAndPlaybackMode() = withPlayer { player, _ ->
        player.setMediaItem(song(1))
        val app = RuntimeEnvironment.getApplication()
        fun icons(right: NotificationAction) = notificationButtons(
            app, NotificationState.read(player), NotificationControls(NotificationAction.Like, right), liked = true,
        ).filter { it.slots[0] == CommandButton.SLOT_OVERFLOW }.map { it.icon }
        handleNotificationAction(player, NOTIFICATION_SHUFFLE)
        assertTrue(player.shuffleModeEnabled)
        assertEquals(listOf(CommandButton.ICON_HEART_FILLED, CommandButton.ICON_SHUFFLE_ON), icons(NotificationAction.Shuffle))
        handleNotificationAction(player, NOTIFICATION_REPEAT)
        assertFalse(player.shuffleModeEnabled)
        assertEquals(Player.REPEAT_MODE_ONE, player.repeatMode)
        assertEquals(listOf(CommandButton.ICON_HEART_FILLED, CommandButton.ICON_REPEAT_ONE), icons(NotificationAction.Repeat))
        handleNotificationAction(player, NOTIFICATION_REPEAT)
        assertEquals(Player.REPEAT_MODE_OFF, player.repeatMode)
    }
}
