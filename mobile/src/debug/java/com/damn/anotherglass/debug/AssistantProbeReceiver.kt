package com.damn.anotherglass.debug

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.IBinder
import com.damn.anotherglass.core.GlassService
import com.damn.anotherglass.shared.rpc.RPCMessage
import com.damn.anotherglass.shared.voice.AssistantAnswerData
import com.damn.anotherglass.shared.voice.VoiceAPI

/** Debug builds only: shows a text on Glass as if the assistant had answered it. Never as a question. */
class AssistantProbeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val text = intent.getStringExtra("text") ?: return
        val app = context.applicationContext
        app.bindService(Intent(app, GlassService::class.java), object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName, binder: IBinder) {
                (binder as GlassService.LocalBinder).service
                    .send(RPCMessage(VoiceAPI.ID, AssistantAnswerData(text, intent.getBooleanExtra("last", false), false)))
                app.unbindService(this)
            }

            override fun onServiceDisconnected(name: ComponentName) = Unit
        }, 0)
    }
}
