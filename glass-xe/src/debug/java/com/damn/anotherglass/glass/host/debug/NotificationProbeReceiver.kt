package com.damn.anotherglass.glass.host.debug

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.damn.anotherglass.glass.host.notifications.NotificationDetailActivity
import com.damn.glass.shared.notifications.NotificationController
import com.damn.glass.shared.notifications.NotificationId

/** Debug builds only: opens or dismisses the notification with a message from "--es sender", from adb. */
class NotificationProbeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val sender = intent.getStringExtra("sender")
        val data = NotificationController.instance.notifications.value
            .lastOrNull { n -> n.messages.orEmpty().any { it.sender == sender } }
        val photo = data?.messages?.lastOrNull()?.image?.bytes?.size
        Log.i("NotificationProbe", "found=${data != null} photoBytes=$photo")
        if (data == null) return
        when (intent.getStringExtra("do")) {
            "open" -> context.startActivity(
                Intent(context, NotificationDetailActivity::class.java)
                    .putExtra(NotificationDetailActivity.EXTRA_ID, NotificationId(data))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            "dismiss" -> NotificationController.instance.dismissByUser(NotificationId(data))
        }
    }
}
