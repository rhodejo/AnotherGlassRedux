package com.damn.anotherglass.glass.host.contacts

import android.app.Activity
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import com.damn.anotherglass.glass.host.MessageView
import com.damn.anotherglass.glass.host.R
import com.damn.anotherglass.glass.host.voice.VoiceLink
import com.damn.anotherglass.shared.contacts.ContactsAPI
import com.damn.anotherglass.shared.contacts.ContactsRequestData
import com.damn.anotherglass.shared.rpc.RPCMessage

/**
 * Opened from the menu of Glass. Asks the phone for the starred contacts, [OutgoingActivity]
 * shows them when they arrive.
 */
class ContactsActivity : Activity() {

    private val handler = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val sender = VoiceLink.sender ?: return show(R.string.voice_not_connected)
        show(R.string.agenda_loading)
        sender.send(RPCMessage(ContactsAPI.ID, ContactsRequestData()))
        handler.postDelayed({ show(R.string.agenda_no_answer) }, TIMEOUT_MS)
    }

    private fun show(message: Int) =
        setContentView(MessageView(this, getString(message), R.drawable.ic_contacts_large).view)

    /** The contacts are there, or a card that tells why not. */
    override fun onStop() {
        super.onStop()
        finish()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    private companion object {
        const val TIMEOUT_MS = 10_000L
    }
}
