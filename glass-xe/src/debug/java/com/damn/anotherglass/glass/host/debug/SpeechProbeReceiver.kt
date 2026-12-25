package com.damn.anotherglass.glass.host.debug

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.util.Log
import com.damn.anotherglass.glass.host.voice.VoiceLink
import com.damn.anotherglass.shared.voice.VoiceAudioData
import java.io.File
import kotlin.concurrent.thread

/** Debug builds only: sends a raw 16 kHz file as if it was spoken to the microphone. */
class SpeechProbeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val file = File(intent.getStringExtra("path") ?: return)
        val session = SystemClock.elapsedRealtime().toInt()
        VoiceLink.listener = { Log.i("SpeechProbe", "${it.state}: ${it.text}") }
        thread {
            val pcm = file.readBytes() + ByteArray(48000)
            for (i in pcm.indices step 3200) {
                VoiceLink.send(VoiceAudioData(session, pcm.copyOfRange(i, minOf(i + 3200, pcm.size)), false, false))
                Thread.sleep(100)
            }
            VoiceLink.send(VoiceAudioData(session, null, true, false))
        }
    }
}
