package com.damn.anotherglass.debug

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Build
import android.util.Log
import androidx.annotation.RequiresApi
import kotlin.concurrent.thread

/**
 * Debug builds only: opens the headset sound link to Glass for a few seconds. Android does it only
 * for an app that uses the sound, so this plays silence. It records nothing.
 */
class ScoProbeReceiver : BroadcastReceiver() {
    @RequiresApi(Build.VERSION_CODES.S)
    override fun onReceive(context: Context, intent: Intent) {
        val audio = context.applicationContext.getSystemService(AudioManager::class.java)
        val result = goAsync()
        val duration = intent.getIntExtra("ms", 3000)
        thread {
            val glass = audio.availableCommunicationDevices
                .firstOrNull { it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO }
            audio.mode = AudioManager.MODE_IN_COMMUNICATION
            Log.i(TAG, "device ${glass?.productName}, requested ${glass?.let(audio::setCommunicationDevice)}")
            val track = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION).build()
                )
                .setAudioFormat(
                    AudioFormat.Builder().setSampleRate(RATE).setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build()
                ).build()
            track.play()
            val silence = ShortArray(RATE / 10)
            repeat(duration / 100) { track.write(silence, 0, silence.size) }
            Log.i(TAG, "played to ${track.routedDevice?.type}, headset is ${AudioDeviceInfo.TYPE_BLUETOOTH_SCO}")
            track.release()
            audio.clearCommunicationDevice()
            audio.mode = AudioManager.MODE_NORMAL
            result.finish()
        }
    }

    private companion object {
        const val TAG = "ScoProbe"
        const val RATE = 16000
    }
}
