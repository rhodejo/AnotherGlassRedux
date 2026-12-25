package com.damn.anotherglass.glass.host.bluetooth

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.damn.anotherglass.glass.host.HostService
import com.damn.anotherglass.glass.host.voice.VoiceLink

/**
 * Turns Bluetooth off and on again. Glass stays without Bluetooth, even after a reboot, if that
 * stops halfway, and nothing on it tells why the phone can't be reached. So this is saved, and
 * this receiver is in the manifest: it finishes also after this app was killed.
 */
class BluetoothRestarter : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (!isPending(context)) return
        val bluetooth = BluetoothAdapter.getDefaultAdapter() ?: return
        Log.i(TAG, "${intent.action}, state ${bluetooth.state}")
        when (bluetooth.state) {
            BluetoothAdapter.STATE_OFF -> bluetooth.enable()
            BluetoothAdapter.STATE_ON -> {
                setPending(context, false)
                // it stops when the connection is lost
                if (VoiceLink.sender == null)
                    context.startService(Intent(context, HostService::class.java))
            }
        }
    }

    companion object {
        private const val TAG = "BluetoothRestarter"
        private const val PREFS_NAME = "bluetooth_restarter"
        private const val PREF_PENDING = "pending"

        fun start(context: Context) {
            val bluetooth = BluetoothAdapter.getDefaultAdapter() ?: return
            Log.w(TAG, "Restarting Bluetooth")
            setPending(context, true)
            if (bluetooth.disable()) return
            setPending(context, false)
            bluetooth.enable() // it is off already
        }

        fun isPending(context: Context) = prefs(context).getBoolean(PREF_PENDING, false)

        /** It takes too long, never leave it off. */
        fun giveUp(context: Context) {
            Log.w(TAG, "Bluetooth didn't restart in time")
            BluetoothAdapter.getDefaultAdapter()?.enable()
        }

        @SuppressLint("ApplySharedPref") // it has to be there before Bluetooth is off
        private fun setPending(context: Context, isPending: Boolean) {
            prefs(context).edit().putBoolean(PREF_PENDING, isPending).commit()
        }

        private fun prefs(context: Context) =
            context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }
}
