package com.damn.anotherglass.glass.host.voice

import com.damn.anotherglass.shared.rpc.RPCMessage
import com.damn.anotherglass.shared.voice.VoiceAPI
import com.damn.anotherglass.shared.voice.VoiceAudioData
import com.damn.anotherglass.shared.voice.VoiceStatusData

/** Connects the voice command screen to the service, which owns the connection. */
object VoiceLink {

    fun interface Sender {
        fun send(message: RPCMessage)
    }

    /** null if not connected to the phone */
    @JvmStatic
    @Volatile
    var sender: Sender? = null

    @JvmStatic
    var listener: ((VoiceStatusData) -> Unit)? = null

    fun send(data: VoiceAudioData) {
        sender?.send(RPCMessage(VoiceAPI.ID, data))
    }
}
