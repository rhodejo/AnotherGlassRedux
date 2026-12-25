package com.damn.anotherglass.debug

import android.app.NotificationManager
import android.content.Context
import androidx.core.app.NotificationCompat
import com.damn.anotherglass.R
import com.damn.anotherglass.core.GlassService
import com.damn.anotherglass.utility.getService

/** Shows whether notifications get to Glass. */
object DbgNotifications {

    fun postNotification(context: Context) {
        GlassService.createChannels(context)
        ++notificationId
        val title = context.getString(R.string.test_notification_title, notificationId)
        val notification = NotificationCompat
            .Builder(context, GlassService.sCHANNEL_DEFAULT)
            .setContentTitle(title)
            .setContentText(context.getString(R.string.test_notification_text))
            .setTicker(title)
            .setSmallIcon(R.drawable.ic_stat_glass_24)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setVibrate(longArrayOf(0))
            .setSound(null)
            .build()

        context.getService<NotificationManager>(Context.NOTIFICATION_SERVICE)
            .notify(NOTIFICATION_BASE_ID + notificationId, notification)
    }

    private var notificationId: Int = 0

    private const val NOTIFICATION_BASE_ID: Int = 10101 + 100
}
