package com.damn.anotherglass.debug

import android.app.Notification
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Process
import android.service.notification.StatusBarNotification
import com.damn.anotherglass.R
import com.damn.anotherglass.core.GlassService
import com.damn.anotherglass.extensions.navigation.MapsNavigationParser
import com.damn.anotherglass.extensions.notifications.NotificationEvent
import com.damn.anotherglass.shared.notifications.NotificationData.Action
import org.greenrobot.eventbus.EventBus

/** Debug builds only: pretends that Google Maps starts or (--ez end true) ends navigation. */
@android.annotation.SuppressLint("NewApi", "InlinedApi")
class NavigationEventProbeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val notification = Notification.Builder(context, GlassService.sCHANNEL_DEFAULT)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setCategory(Notification.CATEGORY_NAVIGATION)
            .setContentTitle("500 ft")
            .setContentText("Test, not a real route")
            .setSubText("12 min")
            .build()
        @Suppress("DEPRECATION")
        val sbn = StatusBarNotification(
            MapsNavigationParser.MAPS_PACKAGE, MapsNavigationParser.MAPS_PACKAGE, 1, null, 0, 0, 0,
            notification, Process.myUserHandle(), System.currentTimeMillis()
        )
        val action = if (intent.getBooleanExtra("end", false)) Action.Removed else Action.Posted
        EventBus.getDefault().post(NotificationEvent(sbn, action))
    }
}
