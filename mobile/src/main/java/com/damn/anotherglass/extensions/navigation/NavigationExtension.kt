package com.damn.anotherglass.extensions.navigation

import com.damn.xray.core.Logger
import com.damn.anotherglass.core.GlassService
import com.damn.anotherglass.extensions.notifications.NotificationEvent
import com.damn.anotherglass.logging.ALog
import com.damn.anotherglass.shared.navigation.NavigationAPI
import com.damn.anotherglass.shared.navigation.NavigationData
import com.damn.anotherglass.shared.notifications.NotificationData
import com.damn.anotherglass.shared.rpc.RPCMessage
import org.greenrobot.eventbus.EventBus
import org.greenrobot.eventbus.Subscribe
import org.greenrobot.eventbus.ThreadMode

/**
 * Listens to the same notification stream as [com.damn.anotherglass.extensions.notifications.NotificationExtension],
 * picks out Google Maps turn-by-turn updates, and forwards them on their own channel so the
 * Glass side can render a single, in-place-updating navigation live card.
 *
 * Requires notification access (the notification listener feeds this via EventBus).
 */
class NavigationExtension(
    private val service: GlassService,
    private val onNavigating: (Boolean) -> Unit
) {

    private val log = ALog(Logger.get(TAG))
    private var lastFingerprint: String? = null
    private var isNavigating = false

    @Subscribe(threadMode = ThreadMode.MAIN)
    fun onMessageEvent(event: NotificationEvent) {
        val sbn = event.notification
        if (!MapsNavigationParser.isNavigation(sbn)) return

        if (event.action == NotificationData.Action.Removed) {
            sendEndedIfNavigating()
            return
        }

        val data = MapsNavigationParser.parse(service, sbn)
        val fp = fingerprint(data)
        if (fp == lastFingerprint) return // drop frequent identical updates (saves BT bandwidth)
        lastFingerprint = fp
        service.send(RPCMessage(NavigationAPI.ID, data))
        if (!isNavigating) {
            log.i(TAG, "Navigation started, category: ${sbn.notification.category}")
            onNavigating(true) // the map comes after the card that shows it
        }
        isNavigating = true
        log.d(TAG, "Navigation update: ${data.maneuver} / ${data.road}")
    }

    fun start() {
        if (!EventBus.getDefault().isRegistered(this)) {
            EventBus.getDefault().register(this)
        }
        log.i(TAG, "Navigation extension started")
    }

    fun stop() {
        if (EventBus.getDefault().isRegistered(this)) {
            EventBus.getDefault().unregister(this)
        }
        sendEndedIfNavigating()
        log.i(TAG, "Navigation extension stopped")
    }

    private fun sendEndedIfNavigating() {
        if (!isNavigating) return
        isNavigating = false
        lastFingerprint = null
        onNavigating(false)
        try {
            service.send(RPCMessage(NavigationAPI.ID, MapsNavigationParser.ended()))
        } catch (e: Exception) {
            // host may already be gone during teardown; nothing to do
        }
        log.i(TAG, "Navigation ended")
    }

    private fun fingerprint(d: NavigationData): String =
        "${d.maneuver ?: ""}|${d.road ?: ""}|${d.eta ?: ""}"

    companion object {
        private const val TAG = "NavigationExtension"
    }
}
