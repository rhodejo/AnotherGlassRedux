package com.damn.anotherglass.extensions.assistant

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothHeadset
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import com.damn.xray.core.Logger
import com.damn.anotherglass.core.GlassService
import com.damn.anotherglass.logging.ALog
import com.damn.anotherglass.shared.rpc.RPCMessage
import com.damn.anotherglass.shared.voice.AssistantSoundFailedData
import com.damn.anotherglass.shared.voice.VoiceAPI

/**
 * Tells Glass when the phone fails to open the sound link to it. Glass can't see that, and pressing
 * its assistant button again would only bring errors, which it shows as failed phone calls.
 */
class SoundMonitor(private val service: GlassService) : BroadcastReceiver() {

    private val log = ALog(Logger.get(TAG))
    private val handler = Handler(Looper.getMainLooper())
    private var isStarted = false
    private var deviceName: String? = null

    /** [deviceName] of Glass, null if it isn't known: the connection of this app can be over WiFi. */
    fun start(deviceName: String?) {
        stop()
        isStarted = true
        this.deviceName = deviceName
        ContextCompat.registerReceiver(
            service, this, IntentFilter(BluetoothHeadset.ACTION_AUDIO_STATE_CHANGED),
            ContextCompat.RECEIVER_EXPORTED // it comes from the system
        )
    }

    fun stop() {
        handler.removeCallbacksAndMessages(null)
        if (isStarted) service.unregisterReceiver(this)
        isStarted = false
    }

    @SuppressLint("MissingPermission") // the service doesn't start without it
    override fun onReceive(context: Context, intent: Intent) {
        val device = IntentCompat.getParcelableExtra(intent, BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
        if (deviceName != null && device?.name != deviceName) return // another headset
        val state = intent.getIntExtra(BluetoothHeadset.EXTRA_STATE, 0)
        val previous = intent.getIntExtra(BluetoothHeadset.EXTRA_PREVIOUS_STATE, 0)
        if (state == BluetoothHeadset.STATE_AUDIO_CONNECTED) handler.removeCallbacksAndMessages(null)
        if (state == BluetoothHeadset.STATE_AUDIO_DISCONNECTED && previous == BluetoothHeadset.STATE_AUDIO_CONNECTING) {
            handler.removeCallbacksAndMessages(null)
            handler.postDelayed({
                log.w(TAG, "The sound link to Glass fails")
                service.send(RPCMessage(VoiceAPI.ID, AssistantSoundFailedData()))
            }, RETRY_MS)
        }
    }

    private companion object {
        const val TAG = "SoundMonitor"
        const val RETRY_MS = 1000L // Android tries a few times on its own
    }
}
