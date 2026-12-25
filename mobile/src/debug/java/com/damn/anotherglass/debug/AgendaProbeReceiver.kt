package com.damn.anotherglass.debug

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.IBinder
import com.damn.anotherglass.core.GlassService
import com.damn.anotherglass.shared.calendar.AgendaData
import com.damn.anotherglass.shared.calendar.AgendaEvent
import com.damn.anotherglass.shared.calendar.CalendarAPI
import com.damn.anotherglass.shared.rpc.RPCMessage

/** Debug builds only: shows made-up events on Glass, to check it without a real calendar. */
class AgendaProbeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext
        app.bindService(Intent(app, GlassService::class.java), object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName, binder: IBinder) {
                (binder as GlassService.LocalBinder).service.send(RPCMessage(CalendarAPI.ID, AgendaData().apply {
                    enabled = true
                    open = true
                    events = mutableListOf(
                        event("Today", "Now, until 10:00 AM", "Team meeting", "Room 4", 0x4285F4),
                        event("Tomorrow", "All day", "Birthday of a friend with quite a long name to see how it fits", null, 0x0B8043),
                        event("Saturday, Dec 26", "6:30 PM \u2013 9:00 PM", "Dinner", "Eiffel Tower, 5 Avenue Anatole France, Paris", 0xD50000)
                    )
                }))
                app.unbindService(this)
            }

            override fun onServiceDisconnected(name: ComponentName) = Unit
        }, 0)
    }

    private fun event(day: String, time: String, title: String, location: String?, color: Int) =
        AgendaEvent().also {
            it.day = day
            it.time = time
            it.title = title
            it.location = location
            it.color = color
        }
}
