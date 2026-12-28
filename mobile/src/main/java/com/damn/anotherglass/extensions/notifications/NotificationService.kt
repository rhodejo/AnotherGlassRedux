package com.damn.anotherglass.extensions.notifications

import android.app.Notification
import android.app.PendingIntent
import android.app.RemoteInput
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.Settings.Secure
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.damn.xray.core.Logger
import com.damn.anotherglass.core.GlassService.Companion.isRunning
import com.damn.anotherglass.core.Settings
import com.damn.anotherglass.extensions.notifications.Converter.convert
import com.damn.anotherglass.extensions.notifications.filter.NotificationHistoryRepository.addNotification
import com.damn.anotherglass.logging.ALog
import com.damn.anotherglass.shared.notifications.NotificationData
import org.greenrobot.eventbus.EventBus

// todo: filter self notifications
// todo: add whitelist
class NotificationService : NotificationListenerService() {

    private lateinit var mSettings: Settings
    private val log = ALog(Logger.get(TAG))

    override fun onCreate() {
        super.onCreate()
        mSettings = Settings(this)
    }

    override fun onListenerConnected() {
        instance = this
    }

    override fun onListenerDisconnected() {
        instance = null
    }

    private fun dismissByKey(key: String) {
        val active = activeNotifications.orEmpty()
        val target = active.firstOrNull { it.key == key }
        log.i(TAG, "Dismissed on Glass: ${target?.packageName ?: "already gone"}")
        if (target == null) return
        val siblings = active.filter { it.groupKey == target.groupKey && it.key != key }
        cancelNotification(key) // for a summary, the system clears its group as well
        // like the system UI, do not leave an empty group behind
        siblings.singleOrNull()?.takeIf { isGroupSummary(it) }?.let { cancelNotification(it.key) }
    }

    private fun replyByKey(key: String, text: String): Boolean {
        val target = activeNotifications.orEmpty().firstOrNull { it.key == key }
        val action = target?.let { findReply(it.notification) }
        if (action == null) {
            log.w(TAG, "Can't reply, the notification is gone")
            return false
        }
        val inputs = action.remoteInputs
        val results = Bundle()
        inputs.filter { it.allowFreeFormInput }.forEach { results.putCharSequence(it.resultKey, text) }
        val intent = Intent().addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
        RemoteInput.addResultsToIntent(inputs, intent, results)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P)
            RemoteInput.setResultsSource(intent, RemoteInput.SOURCE_FREE_FORM_INPUT)
        return try {
            action.actionIntent.send(this, 0, intent)
            log.i(TAG, "Replied with ${target.packageName}")
            true
        } catch (e: PendingIntent.CanceledException) {
            log.w(TAG, "The app doesn't take the reply anymore")
            false
        }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) =
        emit(sbn, NotificationData.Action.Posted)

    override fun onNotificationRemoved(sbn: StatusBarNotification) =
        emit(sbn, NotificationData.Action.Removed)

    private fun emit(sbn: StatusBarNotification, posted: NotificationData.Action) {
        if (mSettings.isNotificationsEnabled &&
            !(mSettings.isMediaNotificationsIgnored && isMediaNotification(sbn)) &&
            isRunning(this)
        ) {
            log.d(TAG, "Notification received")
            // do not convert notification yet, send as is
            EventBus.getDefault().post(NotificationEvent(sbn, posted))

            val convert = convert(this, posted, sbn, withPhotos = false)
            addNotification(convert)
        }
    }

    companion object {
        private const val TAG = "NotificationService"

        @Volatile
        private var instance: NotificationService? = null

        fun isGroupSummary(sbn: StatusBarNotification) =
            sbn.isGroup && sbn.notification.flags and Notification.FLAG_GROUP_SUMMARY != 0

        /** Whether a summary only repeats notifications that are shown on their own. */
        fun hasGroupMembers(summary: StatusBarNotification): Boolean =
            instance?.activeNotifications.orEmpty()
                .any { it.groupKey == summary.groupKey && !isGroupSummary(it) }

        /** Clears a notification on the phone; the system ignores it for ongoing ones. */
        fun dismiss(key: String) {
            instance?.dismissByKey(key)
        }

        /** Answers as if it was typed into the notification. False if that is not possible anymore. */
        fun reply(key: String?, text: String): Boolean =
            key != null && instance?.replyByKey(key, text) == true

        /** The one that takes any text, null if there is none. */
        fun findReply(notification: Notification): Notification.Action? =
            notification.actions.orEmpty().firstOrNull { action ->
                action.actionIntent != null && action.remoteInputs.orEmpty().any { it.allowFreeFormInput }
            }

        // https://stackoverflow.com/a/51724784
        fun isEnabled(context: Context): Boolean {
            val contentResolver = context.contentResolver
            val enabledNotificationListeners = Secure.getString(
                contentResolver,
                "enabled_notification_listeners"
            )
            if (enabledNotificationListeners.isNullOrEmpty()) return false
            val packageName = context.packageName
            return enabledNotificationListeners.contains(packageName)
        }

        fun isMediaNotification(sbn: StatusBarNotification): Boolean {
            val notification = sbn.notification ?: return false
            val extras = notification.extras ?: return false

            // 1. Check for MediaSession Token (The most reliable indicator)
            val hasMediaSession = extras.get(Notification.EXTRA_MEDIA_SESSION) != null

            // 2. Check for MediaStyle Template
            val template = extras.getString(Notification.EXTRA_TEMPLATE)
            val isMediaStyle = template == $$"android.app.Notification$MediaStyle"

            // 3. Check Category (Optional fallback/verification)
            val isTransportCategory = notification.category == Notification.CATEGORY_TRANSPORT

            return hasMediaSession || isMediaStyle || isTransportCategory
        }
    }
}
