package com.henriquesebastiao.downtify.feature.social

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.content.edit
import androidx.hilt.work.HiltWorker
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.henriquesebastiao.downtify.MainActivity
import com.henriquesebastiao.downtify.R
import com.henriquesebastiao.downtify.core.data.di.ApplicationScope
import com.henriquesebastiao.downtify.core.network.ApiFactory
import com.henriquesebastiao.downtify.core.network.PuffdeckApi
import com.henriquesebastiao.downtify.core.network.SocialCommand
import com.henriquesebastiao.downtify.core.network.SocialState
import com.henriquesebastiao.downtify.core.network.session.Session
import com.henriquesebastiao.downtify.core.network.session.SessionStore
import com.henriquesebastiao.downtify.core.network.session.cacheOwner
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.UUID
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

private const val MESSAGES = "friend_messages"
private const val ROOMS = "room_invitations"
private const val WORK = "social-inbox"
internal const val EXTRA_CHAT = "open_friend_chat"
internal const val EXTRA_OWNER = "chat_owner"

internal fun Session.alertOwner() = UUID.nameUUIDFromBytes(cacheOwner.toByteArray()).toString()

internal data class ChatTarget(val peer: Int, val owner: String)

// An inbox preview has reached this client. Only the open conversation marks it read.
internal suspend fun PuffdeckApi.confirmDelivery(inbox: SocialState) {
    val keys = inbox.people.map { it.delivery }.filter { it > 0 }.take(100)
    if (keys.isNotEmpty()) command(SocialCommand("delivered", receipts = keys))
}

/** Only opaque delivery markers are kept locally. Dismissing an alert does not mark chat read. */
internal class FriendNotifications(private val context: Context) {
    private val manager = context.getSystemService(NotificationManager::class.java)
    private val markers = context.getSharedPreferences("friend_alerts", Context.MODE_PRIVATE)
    private var visiblePeer = 0

    init {
        manager.createNotificationChannels(listOf(
            NotificationChannel(MESSAGES, "Friend messages", NotificationManager.IMPORTANCE_HIGH),
            NotificationChannel(ROOMS, "Room invitations", NotificationManager.IMPORTANCE_HIGH),
        ))
    }

    fun enabled() = manager.areNotificationsEnabled()

    @Synchronized
    fun select(owner: String?) {
        if (markers.getString("owner", null) == owner) return
        markers.all.keys.filter { it != "owner" }.forEach { manager.cancel(it, 0) }
        markers.edit { clear().putString("owner", owner) }
        visiblePeer = 0
    }

    @Synchronized
    fun reading(peer: Int) {
        visiblePeer = peer
        if (peer > 0) {
            manager.cancel("$MESSAGES:$peer", 0)
            manager.cancel("$ROOMS:$peer", 0)
        }
    }

    @Synchronized
    fun resolved(room: String) {
        markers.all.forEach { (key, value) ->
            if (key.startsWith("$ROOMS:") && value.toString().startsWith("$room/")) {
                manager.cancel(key, 0)
                markers.edit { remove(key) }
            }
        }
    }

    @SuppressLint("MissingPermission")
    @Synchronized
    fun update(owner: String, inbox: SocialState) {
        if (markers.getString("owner", null) != owner) return
        val stale = markers.all.keys.toMutableSet().apply { remove("owner") }
        val changes = markers.edit()
        fun publish(channel: String, peer: Int, title: String, body: String, marker: String) {
            val tag = "$channel:$peer"
            stale.remove(tag)
            val old = markers.getString(tag, null)
            if (old == marker) return
            // Removing the latest message must not make an earlier message ring again.
            if (channel == MESSAGES && (old?.toLongOrNull() ?: 0L) > marker.toLong()) {
                manager.cancel(tag, 0)
                return
            }
            if (peer == visiblePeer) {
                changes.putString(tag, marker)
                return
            }
            if (!enabled() || manager.getNotificationChannel(channel)?.importance == NotificationManager.IMPORTANCE_NONE) return
            val intent = Intent(context, MainActivity::class.java)
                .setAction("uk.plexpoint.puffdeck.OPEN_CHAT.$owner.$peer")
                .putExtra(EXTRA_CHAT, peer).putExtra(EXTRA_OWNER, owner)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            val tap = PendingIntent.getActivity(context, peer, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val notification = NotificationCompat.Builder(context, channel)
                .setSmallIcon(R.drawable.ic_chat_bubble)
                .setContentTitle(title)
                .setContentText(body)
                .setContentIntent(tap)
                .setAutoCancel(true)
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                .setCategory(if (channel == ROOMS) NotificationCompat.CATEGORY_EVENT else NotificationCompat.CATEGORY_MESSAGE)
                .apply { if (channel == ROOMS) setTimeoutAfter(90_000) }
                .build()
            try {
                manager.notify(tag, 0, notification)
                changes.putString(tag, marker)
            } catch (_: SecurityException) {
                // Notification permission can be revoked while an inbox request is in flight.
            }
        }
        inbox.people.filter { it.state == "friend" && it.unread > 0 }.forEach {
            val title = if (it.unread > 1) "${it.name} (${it.unread})" else it.name
            publish(MESSAGES, it.id, title, it.preview.ifBlank { "New message" }, it.latest.toString())
        }
        inbox.invitations.forEach {
            publish(ROOMS, it.sender.id, it.sender.name, "Invited you to listen together",
                "${it.roomId}/${it.eventId}")
        }
        stale.forEach { manager.cancel(it, 0); changes.remove(it) }
        changes.apply()
    }
}

@Singleton
class SocialAlerts @Inject constructor(
    @ApplicationContext private val context: Context,
    private val sessions: SessionStore,
    private val factory: ApiFactory,
    @ApplicationScope private val scope: CoroutineScope,
) {
    private val notices by lazy { FriendNotifications(context) }
    private val background = Mutex()
    private val foreground get() = ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)

    fun start() {
        val lifecycle = ProcessLifecycleOwner.get().lifecycle
        scope.launch(Dispatchers.IO) {
            sessions.ensureLoaded()
            sessions.session.collectLatest { session ->
                notices.select(session?.alertOwner())
                val work = WorkManager.getInstance(context)
                if (session == null) {
                    work.cancelUniqueWork(WORK)
                    return@collectLatest
                }
                val request = PeriodicWorkRequestBuilder<SocialAlertWorker>(15, TimeUnit.MINUTES)
                    .setInitialDelay(15, TimeUnit.MINUTES)
                    .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                    .build()
                work.enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.KEEP, request)
                // Foreground updates share the existing room inbox request. While Android
                // keeps this process alive, check less often and back off on connection loss.
                lifecycle.currentStateFlow.map { it.isAtLeast(Lifecycle.State.STARTED) }
                    .distinctUntilChanged().collectLatest { active ->
                        if (!active) {
                            delay(12_000)
                            while (true) delay(if (checkBackground()) 20_000L else 90_000L)
                        }
                    }
            }
        }
    }

    internal fun reading(peer: Int) = notices.reading(peer)
    internal fun resolved(room: String) = notices.resolved(room)
    internal fun update(session: Session, inbox: SocialState) {
        if (sessions.current == session) notices.update(session.alertOwner(), inbox)
    }

    internal suspend fun checkBackground(): Boolean = withContext(Dispatchers.IO) {
        sessions.ensureLoaded()
        background.withLock {
            val owner = sessions.current ?: return@withLock false
            if (foreground || !notices.enabled()) return@withLock false
            try {
                val api = factory.puffdeck(owner.baseUrl)
                val result = api.command(SocialCommand("room_inbox"))
                if (sessions.current == owner) {
                    if (!foreground) update(owner, result)
                    api.confirmDelivery(result)
                }
                true
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                false
            }
        }
    }
}

@HiltWorker
class SocialAlertWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val alerts: SocialAlerts,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        alerts.checkBackground()
        return Result.success()
    }
}
