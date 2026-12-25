package com.damn.anotherglass.debug

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.IBinder
import com.damn.anotherglass.core.GlassService
import com.damn.anotherglass.extensions.gps.OsmMap
import com.damn.anotherglass.shared.gps.GPSServiceAPI
import com.damn.anotherglass.shared.gps.MapImage
import com.damn.anotherglass.shared.rpc.RPCMessage
import kotlin.concurrent.thread

/** Debug builds only: shows the map of the Eiffel Tower on Glass, to check it without a real location. */
class MapProbeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext
        app.bindService(Intent(app, GlassService::class.java), object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName, binder: IBinder) {
                val service = (binder as GlassService.LocalBinder).service
                thread {
                    service.send(RPCMessage(GPSServiceAPI.ID, MapImage(OsmMap.draw(app, 48.8584, 2.2945))))
                }
                app.unbindService(this)
            }

            override fun onServiceDisconnected(name: ComponentName) = Unit
        }, 0)
    }
}
