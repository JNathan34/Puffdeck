package com.henriquesebastiao.downtify.feature.social

import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.henriquesebastiao.downtify.core.network.Person
import com.henriquesebastiao.downtify.core.network.RoomInvitation
import com.henriquesebastiao.downtify.core.network.SocialState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class FriendNotificationsTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val manager = context.getSystemService(NotificationManager::class.java)
    private val peer = Person(12, "Lena", "friend", preview = "Hi", latest = 123L, unread = 1)
    private val messages = SocialState(people = listOf(peer))
    private val invitation = RoomInvitation("room", peer, "first")

    @Test fun messageTapTargetsTheCorrectPairingAndDismissalsSurviveRestarts() {
        val alerts = FriendNotifications(context)
        alerts.select("one")
        alerts.update("one", messages)
        val current = manager.activeNotifications.single()
        assertEquals(Notification.VISIBILITY_PRIVATE, current.notification.visibility)
        val intent = shadowOf(current.notification.contentIntent).savedIntent
        assertEquals(12, intent.getIntExtra(EXTRA_CHAT, 0))
        assertEquals("one", intent.getStringExtra(EXTRA_OWNER))
        manager.cancel(current.tag, current.id)
        FriendNotifications(context).update("one", messages)
        assertTrue(manager.activeNotifications.isEmpty())
        alerts.update("one", messages.copy(people = listOf(peer.copy(latest = 124))))
        assertEquals(1, manager.activeNotifications.size)
        alerts.update("one", SocialState())
        assertTrue(manager.activeNotifications.isEmpty())
    }

    @Test fun conversationsAndAccountChangesClearOnlyTheRightAlerts() {
        val alerts = FriendNotifications(context)
        alerts.select("one")
        val both = messages.copy(invitations = listOf(invitation))
        alerts.update("one", both)
        assertEquals(2, manager.activeNotifications.size)
        alerts.reading(peer.id)
        assertTrue(manager.activeNotifications.isEmpty())
        alerts.update("one", both.copy(people = listOf(peer.copy(latest = 321))))
        assertTrue(manager.activeNotifications.isEmpty())
        alerts.reading(0)
        alerts.update("one", both.copy(invitations = listOf(invitation.copy(eventId = "second"))))
        assertEquals(1, manager.activeNotifications.size)
        alerts.resolved("room")
        assertTrue(manager.activeNotifications.isEmpty())
        alerts.select("two")
        alerts.update("one", both)
        assertTrue(manager.activeNotifications.isEmpty())
        alerts.update("two", both)
        assertEquals(2, manager.activeNotifications.size)
        alerts.select(null)
        assertTrue(manager.activeNotifications.isEmpty())
    }
}
