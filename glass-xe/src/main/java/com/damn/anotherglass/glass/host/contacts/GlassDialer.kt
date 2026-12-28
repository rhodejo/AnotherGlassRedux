package com.damn.anotherglass.glass.host.contacts

import android.content.Context
import android.content.Intent
import com.damn.anotherglass.glass.host.voice.HeadsetAssistant

/**
 * Dials as a Bluetooth headset does, and the phone places the call. Glass only takes the sound of
 * a call at once if it was dialed or answered here. It closes the sound of other calls until they
 * have been going on for 2 s, and the phone doesn't offer it again then.
 */
internal object GlassDialer {

    // of com.google.glass.bluetooth
    private const val ACTION_DIAL = "com.google.glass.action.CALL_DIAL"
    private const val EXTRA_NUMBER = "com.google.glass.extra.PHONE_NUMBER"

    /** Glass has no sound at all while it isn't worn. The phone knows if it is connected as a headset. */
    fun canDial(context: Context) = HeadsetAssistant.isWorn(context)

    fun dial(context: Context, number: String) =
        context.sendBroadcast(Intent(ACTION_DIAL).putExtra(EXTRA_NUMBER, number))

    fun isInCall(context: Context) = HeadsetAssistant.isInCall(context)
}
