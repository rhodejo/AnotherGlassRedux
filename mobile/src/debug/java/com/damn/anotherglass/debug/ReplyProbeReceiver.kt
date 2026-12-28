package com.damn.anotherglass.debug

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Person
import android.app.RemoteInput
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.util.Log
import com.damn.anotherglass.R

/** Debug builds only: posts a made-up message that takes a reply, and logs the reply. */
@SuppressLint("NewApi") // for testing on recent phones
class ReplyProbeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val manager = context.getSystemService(NotificationManager::class.java)
        RemoteInput.getResultsFromIntent(intent)?.let {
            Log.i(TAG, "Reply: ${it.getCharSequence(KEY)}, source ${RemoteInput.getResultsSource(intent)}")
            return manager.cancel(ID)
        }
        manager.createNotificationChannel(NotificationChannel("probe", "Probe", NotificationManager.IMPORTANCE_HIGH))
        val target = PendingIntent.getBroadcast(
            context, 0, Intent(context, ReplyProbeReceiver::class.java), PendingIntent.FLAG_MUTABLE
        )
        val alice = Person.Builder().setName("Alice").build()
        manager.notify(ID, Notification.Builder(context, "probe")
            .setSmallIcon(R.drawable.ic_stat_glass_24)
            .setStyle(Notification.MessagingStyle(Person.Builder().setName("Me").build())
                .addMessage("Are you free for dinner tonight?", System.currentTimeMillis(), alice))
            .addAction(Notification.Action.Builder(Icon.createWithResource(context, R.drawable.ic_stat_glass_24), "Reply", target)
                .addRemoteInput(RemoteInput.Builder(KEY).setLabel("Reply").build()).build())
            .build())
    }

    private companion object {
        const val TAG = "ReplyProbe"
        const val KEY = "reply"
        const val ID = 4711
    }
}
