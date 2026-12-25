package com.damn.anotherglass.debug

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.IBinder
import com.damn.anotherglass.core.GlassService
import com.damn.anotherglass.extensions.voice.VoiceCommandParser

/** Debug builds only: runs a phrase as if it had been spoken to Glass. See src/debug manifest. */
class VoiceProbeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val phrase = intent.getStringExtra("phrase") ?: return
        val app = context.applicationContext
        app.bindService(Intent(app, GlassService::class.java), object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName, binder: IBinder) {
                VoiceCommandParser.handle((binder as GlassService.LocalBinder).service, phrase)
                app.unbindService(this)
            }

            override fun onServiceDisconnected(name: ComponentName) = Unit
        }, 0) // no BIND_AUTO_CREATE: only useful while the service is already running
    }
}
