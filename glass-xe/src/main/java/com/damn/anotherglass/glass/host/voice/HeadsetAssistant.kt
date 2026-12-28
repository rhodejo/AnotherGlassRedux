package com.damn.anotherglass.glass.host.voice

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import com.damn.anotherglass.glass.host.R
import com.damn.anotherglass.glass.host.bluetooth.BluetoothRestarter
import com.damn.anotherglass.shared.rpc.RPCMessage
import com.damn.anotherglass.shared.voice.AssistantSessionData
import com.damn.anotherglass.shared.voice.VoiceAPI

/**
 * Does what the assistant button of a Bluetooth headset does: the phone opens its assistant, which
 * listens and speaks through Glass. Glass has that button built in, but nothing to press it with.
 *
 * Glass only carries the sound while it is worn, and ignores a session started by the phone.
 *
 * Glass takes every error of the phone for a phone call: it shows "Call failed", and leaves an
 * "Unknown" call in the timeline that apps can't remove. So this presses the button only when the
 * phone is ready for it, and never twice at once.
 */
object HeadsetAssistant {

    private const val TAG = "HeadsetAssistant"
    private const val CHECK_INTERVAL_MS = 250L
    private const val AUDIO_TIMEOUT_MS = 6000L // takes up to 3 s
    private const val BLUETOOTH_TIMEOUT_MS = 30_000L
    private const val CONNECT_TIMEOUT_MS = 35_000L // most of the time HostService tries for
    private const val SHOW_RESULT_MS = 3000L
    private const val STARTED_MS = 1500L // it listens for at least 3 s

    // The phone refuses at once if it is busy with another session. It takes 2 s to find out that
    // the sound doesn't work.
    private const val BUSY_MS = 1000L
    private const val SETTLE_MS = 1500L // it is still closing the previous session
    private const val INTERRUPT_TIMEOUT_MS = 2000L

    // of com.google.glass.bluetooth
    private const val ACTION_VOICE_RECOGNITION = "com.google.glass.action.BLUETOOTH_VOICE_RECOGNITION"
    private const val EXTRA_ENABLE = "com.google.glass.extra.ENABLE_VOICE_RECOGNITION"
    private const val ACTION_CALL_STATE = "com.google.glass.action.PHONE_CALL_STATE_CHANGED"
    private const val EXTRA_IN_CALL = "call_state"

    private const val ACTION_ON_HEAD = "com.google.android.glass.action.ON_HEAD_STATE_CHANGED"
    private const val EXTRA_ON_HEAD = "is_on_head"

    private val handler = Handler(Looper.getMainLooper())
    private var receiver: BroadcastReceiver? = null
    private var overlay: StatusOverlay? = null
    @JvmStatic
    var isReconnecting = false
        private set
    private var isPressing = false // until there is sound, or an error
    private var isReply = false // the answer is on the screen, don't cover it

    /** [reply] continues the conversation, the assistant remembers what it was about. */
    @JvmStatic
    @JvmOverloads
    fun open(anyContext: Context, reply: Boolean = false) {
        if (isReconnecting || isPressing) return // it is on the screen
        val context = anyContext.applicationContext
        if (!isWorn(context))
            return StatusOverlay.flash(context, R.string.assistant_not_worn)
        // the phone would refuse, and restarting Bluetooth would cut off the call
        if (isInCall(context))
            return StatusOverlay.flash(context, R.string.assistant_in_call)
        isReply = reply
        if (!reply) AssistantCardController.onWearerSpoke()
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        if (!audio.isBluetoothScoOn) return press(context, 1)
        Log.i(TAG, "Interrupting the assistant")
        stopWaiting(context)
        isPressing = true
        show(context, R.string.assistant_opening, AUDIO_TIMEOUT_MS)
        // only while there is sound: it is an error if there is nothing to stop
        context.sendBroadcast(Intent(ACTION_VOICE_RECOGNITION).putExtra(EXTRA_ENABLE, false))
        waitUntil(INTERRUPT_TIMEOUT_MS, { !audio.isBluetoothScoOn }) {
            handler.postDelayed({ press(context, 1) }, SETTLE_MS)
        }
    }

    /** The assistant has just asked something, and closed the sound. */
    fun followUp(context: Context) {
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        handler.postDelayed({
            if (!audio.isBluetoothScoOn) open(context, true) // it isn't listening already
        }, SETTLE_MS)
    }

    /** The phone is trying to open the sound, and can't. */
    @JvmStatic
    fun onSoundFailed(context: Context) {
        if (!isPressing) return
        Log.w(TAG, "The phone can't open the sound")
        restartBluetooth(context.applicationContext)
    }

    /** Glass shows "Call failed" below the message of this app if there is an error. */
    private fun press(context: Context, retries: Int) {
        stopWaiting(context)
        isPressing = true
        show(context, R.string.assistant_opening, AUDIO_TIMEOUT_MS + SHOW_RESULT_MS)
        val pressedAt = SystemClock.uptimeMillis()
        listen(context, ACTION_CALL_STATE) {
            val isInCall = it.getBooleanExtra(EXTRA_IN_CALL, false)
            val isBusy = SystemClock.uptimeMillis() - pressedAt < BUSY_MS
            when {
                isInCall -> onCall(context)
                // it would refuse again for the next 5 s
                isBusy -> fail(context, R.string.assistant_busy)
                else -> restartBluetooth(context)
            }
        }
        Log.i(TAG, "Pressing the assistant button")
        context.sendBroadcast(Intent(ACTION_VOICE_RECOGNITION).putExtra(EXTRA_ENABLE, true))
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        waitUntil(AUDIO_TIMEOUT_MS, { audio.isBluetoothScoOn }) { isConnected ->
            if (!isConnected) return@waitUntil fail(context, R.string.assistant_not_connected)
            Log.i(TAG, "The phone uses the sound of Glass")
            stopWaiting(context)
            // the phone sends the answer then, if it can read it
            VoiceLink.sender?.send(RPCMessage(VoiceAPI.ID, AssistantSessionData()))
            show(context, R.string.assistant_listening, SHOW_RESULT_MS)
            waitUntil(STARTED_MS, { !audio.isBluetoothScoOn }) { isGone ->
                if (!isGone) return@waitUntil
                // the screen saver of the phone can start at the same moment and close the assistant
                Log.i(TAG, "The assistant has closed at once")
                if (retries == 0) return@waitUntil overlay?.hide() ?: Unit
                show(context, R.string.assistant_opening, AUDIO_TIMEOUT_MS)
                handler.postDelayed({ press(context, retries - 1) }, SETTLE_MS)
            }
        }
    }

    private fun onCall(context: Context) {
        Log.i(TAG, "There is a call now")
        stopWaiting(context)
        overlay?.hide()
    }

    /** Something else than a broken link: it was busy, or it didn't open the assistant. */
    private fun fail(context: Context, message: Int) {
        Log.i(TAG, "Failed: ${context.resources.getResourceEntryName(message)}")
        stopWaiting(context)
        show(context, message, SHOW_RESULT_MS)
    }

    /**
     * The Bluetooth link can get into a state where everything works except for sound: the phone
     * tries to open it and fails with a "transaction collision" until the link is a new one.
     */
    private fun restartBluetooth(context: Context) {
        stopWaiting(context)
        // without the connection the phone is probably just not here
        if (VoiceLink.sender == null) return fail(context, R.string.assistant_not_connected)
        isReconnecting = true
        show(context, R.string.assistant_reconnecting, BLUETOOTH_TIMEOUT_MS + CONNECT_TIMEOUT_MS)
        BluetoothRestarter.start(context)
        waitUntil(BLUETOOTH_TIMEOUT_MS, { !BluetoothRestarter.isPending(context) }) { isDone ->
            if (!isDone) BluetoothRestarter.giveUp(context)
            waitUntil(CONNECT_TIMEOUT_MS, { VoiceLink.sender != null }) { isConnected ->
                Log.i(TAG, "Connected again: $isConnected")
                isReconnecting = false
                show(
                    context,
                    if (isConnected) R.string.assistant_reconnected else R.string.voice_not_connected,
                    SHOW_RESULT_MS
                )
            }
        }
    }

    private fun show(context: Context, message: Int, durationMs: Long) =
        (overlay ?: StatusOverlay(context).also { overlay = it })
            .show(context.getString(message), durationMs, isReply && !isReconnecting, R.drawable.ic_assistant_large)

    private fun waitUntil(timeoutMs: Long, condition: () -> Boolean, onDone: (Boolean) -> Unit) {
        val deadline = SystemClock.uptimeMillis() + timeoutMs
        fun check() {
            val isMet = condition()
            if (isMet || SystemClock.uptimeMillis() >= deadline) onDone(isMet)
            else handler.postDelayed(::check, CHECK_INTERVAL_MS)
        }
        check()
    }

    private fun listen(context: Context, action: String, onReceive: (Intent) -> Unit) {
        receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                if (!isInitialStickyBroadcast && receiver === this) onReceive(intent)
            }
        }.also { context.registerReceiver(it, IntentFilter(action)) }
    }

    private fun stopWaiting(context: Context) {
        handler.removeCallbacksAndMessages(null)
        receiver?.let(context::unregisterReceiver)
        receiver = null
        isPressing = false
    }

    internal fun isInCall(context: Context): Boolean = // sticky
        context.registerReceiver(null, IntentFilter(ACTION_CALL_STATE))
            ?.getBooleanExtra(EXTRA_IN_CALL, false) ?: false

    // sticky, worn if Glass doesn't detect it
    internal fun isWorn(context: Context): Boolean =
        context.registerReceiver(null, IntentFilter(ACTION_ON_HEAD))
            ?.getBooleanExtra(EXTRA_ON_HEAD, true) ?: true
}
