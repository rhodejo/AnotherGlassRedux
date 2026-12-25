package com.damn.anotherglass.debug

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.location.Location
import android.os.IBinder
import androidx.core.graphics.createBitmap
import com.damn.anotherglass.core.GlassService
import com.damn.anotherglass.extensions.navigation.NavigationMap
import com.damn.anotherglass.shared.gps.MapImage
import com.damn.anotherglass.shared.navigation.NavigationAPI
import com.damn.anotherglass.shared.navigation.NavigationData
import com.damn.anotherglass.shared.rpc.RPCMessage
import com.damn.anotherglass.utility.toPngBinaryData
import kotlin.concurrent.thread

/**
 * Debug builds only: a drive in Paris, to see the navigation card without a real location.
 * Along the Champs-Élysées to the southeast, then left.
 */
class NavigationProbeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext
        val seconds = intent.getIntExtra("seconds", 30)
        app.bindService(Intent(app, GlassService::class.java), object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName, binder: IBinder) {
                val service = (binder as GlassService.LocalBinder).service
                thread { drive(service, seconds) }
                app.unbindService(this)
            }

            override fun onServiceDisconnected(name: ComponentName) = Unit
        }, 0)
    }

    private fun drive(service: GlassService, seconds: Int) {
        val map = NavigationMap(service) { service.send(RPCMessage(NavigationAPI.ID, MapImage(it))) }
        val icon = arrow().toPngBinaryData()
        val position = Location("probe").apply {
            latitude = 48.87237
            longitude = 2.29945
        }
        map.start()
        for (second in 0 until seconds) {
            val hasTurned = second >= seconds * 2 / 3
            if (second % 5 == 0) service.send(RPCMessage(NavigationAPI.ID, NavigationData().apply {
                isNavigating = true
                maneuver = if (hasTurned) "0.4 mi" else "${(seconds * 2 / 3 - second) * 40} ft"
                road = if (hasTurned) "Rue de Berri" else "Turn left onto Rue de Berri"
                eta = "12 min \u00b7 3.4 mi \u00b7 5:42 PM"
                this.icon = icon
                timestamp = System.currentTimeMillis()
            }))
            map.onLocationChanged(Location(position).apply {
                speed = SPEED
                bearing = if (hasTurned) 28f else 118f
            }.also {
                // 1 second further
                val angle = Math.toRadians(it.bearing.toDouble())
                position.latitude += Math.cos(angle) * SPEED / 111_320
                position.longitude += Math.sin(angle) * SPEED / 73_240
            })
            Thread.sleep(1000)
        }
        map.stop()
        service.send(RPCMessage(NavigationAPI.ID, NavigationData()))
    }

    private fun arrow(): Bitmap = createBitmap(144, 144).also {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.STROKE
            strokeWidth = 16f
        }
        Canvas(it).drawPath(Path().apply {
            moveTo(100f, 130f); lineTo(100f, 60f); lineTo(30f, 60f)
            moveTo(60f, 25f); lineTo(25f, 60f); lineTo(60f, 95f)
        }, paint)
    }

    private companion object {
        const val SPEED = 12f // m/s
    }
}
