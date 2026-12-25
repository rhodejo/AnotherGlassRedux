package com.damn.anotherglass.extensions.notifications

import com.damn.xray.core.Logger
import com.damn.anotherglass.core.GlassService
import com.damn.anotherglass.extensions.navigation.MapsNavigationParser
import com.damn.anotherglass.extensions.notifications.filter.FilterAction
import com.damn.anotherglass.extensions.notifications.filter.NotificationFilterChecker
import com.damn.anotherglass.extensions.notifications.filter.NotificationHistoryRepository
import com.damn.anotherglass.shared.notifications.NotificationData
import com.damn.anotherglass.shared.notifications.NotificationData.DeliveryMode
import com.damn.anotherglass.shared.notifications.NotificationsAPI
import com.damn.anotherglass.shared.rpc.RPCMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.greenrobot.eventbus.EventBus
import org.greenrobot.eventbus.Subscribe
import org.greenrobot.eventbus.ThreadMode

class NotificationExtension(private val service: GlassService) {

    private val log = Logger.get(TAG)
    private val filterChecker = NotificationFilterChecker(service)
    private var events: Channel<NotificationEvent>? = null // main thread only

    @Subscribe(threadMode = ThreadMode.MAIN)
    fun onMessageEvent(event: NotificationEvent) {
        // Maps turn-by-turn notifications are handled by NavigationExtension as a dedicated
        // live card, so skip them here to avoid a duplicate (and constantly-updating) card.
        if (MapsNavigationParser.isNavigation(event.notification)) return

        // The status of this app is of no use on Glass
        if (event.notification.packageName == service.packageName && event.notification.isOngoing)
            return

        events?.trySend(event)
    }

    // Loads photos, so it must not run on the main thread. One at a time, to keep the order:
    // Signal posts a message first, then updates it with the photo.
    private suspend fun forward(event: NotificationEvent) {
        if (event.action == NotificationData.Action.Posted &&
            NotificationService.isGroupSummary(event.notification)) {
            delay(GROUP_SETTLE_MS) // apps often post the summary before its notifications
            // The phone does not show such summary as a notification either
            if (NotificationService.hasGroupMembers(event.notification)) return
        }

        val notificationData = Converter.convert(service, event.action, event.notification)
        val action = filterChecker.filter(notificationData) ?: FilterAction.ALLOW_WITH_NOTIFICATION
        if (action == FilterAction.BLOCK) {
            log.d {
                data(logDetails(notificationData))
                "Notification was blocked by a filter"
            }
        } else {
            notificationData.deliveryMode = deliveryModeFromAction(action)
            service.send(RPCMessage(NotificationsAPI.ID, notificationData))
            log.d {
                data(logDetails(notificationData))
                "Notification was forwarded to the service"
            }
        }
        // Always add to history, even if blocked, so user can see what was blocked.
        NotificationHistoryRepository.addNotification(notificationData)
    }

    fun start() {
        if (events == null) {
            val channel = Channel<NotificationEvent>(Channel.UNLIMITED)
            events = channel
            CoroutineScope(Dispatchers.IO).launch {
                for (event in channel) {
                    try {
                        forward(event)
                    } catch (e: Exception) {
                        log.e { "Failed to forward a notification: $e" }
                    }
                }
            }
        }
        if (!EventBus.getDefault().isRegistered(this)) {
            EventBus.getDefault().register(this)
        }
        log.i { "Notification extension started" }
    }

    fun stop() {
        if (EventBus.getDefault().isRegistered(this)) {
            EventBus.getDefault().unregister(this)
        }
        events?.cancel()
        events = null
        log.i { "Notification extension stopped" }
    }

    companion object {
        private const val TAG = "NotificationExtension"
        private const val GROUP_SETTLE_MS = 500L

        private fun deliveryModeFromAction(action: FilterAction): DeliveryMode = when (action) {
            FilterAction.ALLOW_SILENTLY -> DeliveryMode.Silent
            FilterAction.ALLOW_WITH_NOTIFICATION -> DeliveryMode.Sound
            FilterAction.BLOCK -> throw IllegalArgumentException("Cannot convert BLOCK action to delivery mode")
        }

        private fun logDetails(notificationData: NotificationData): Map<String, Any?> = mapOf(
            "packageName" to notificationData.packageName,
            "id" to notificationData.id,
            "action" to notificationData.action.name,
            "isOngoing" to notificationData.isOngoing
        )
    }

}
