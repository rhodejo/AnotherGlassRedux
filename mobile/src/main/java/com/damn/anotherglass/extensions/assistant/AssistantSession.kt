package com.damn.anotherglass.extensions.assistant

import android.bluetooth.BluetoothHeadset
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.os.SystemClock
import androidx.core.content.ContextCompat
import com.damn.anotherglass.core.GlassService
import com.damn.anotherglass.logging.ALog
import com.damn.anotherglass.shared.rpc.RPCMessage
import com.damn.anotherglass.shared.voice.AssistantAnswerData
import com.damn.anotherglass.shared.voice.VoiceAPI
import com.damn.xray.core.Logger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Follows the wearer talking to the assistant through Glass, and sends its answer there.
 *
 * The assistant tells nobody what it does, but it uses the sound of Glass while it listens, then
 * not while it thinks, then again while it speaks.
 */
class AssistantSession(private val service: GlassService, private val scope: CoroutineScope) {

    private val log = ALog(Logger.get(TAG))
    private val audio = service.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private var job: Job? = null

    fun start() {
        // Glass can't tell the sound of the answer from the one for listening
        if (job?.isActive == true && !isRecording()) return log.i(TAG, "Still answering")
        job?.cancel()
        if (AssistantReader.instance == null) return log.i(TAG, "Reading of answers is turned off")
        service.keepAwake()
        job = scope.launch { follow() }
    }

    fun stop() {
        job?.cancel()
        job = null
    }

    // of any app, Android doesn't tell which one
    private fun isRecording() = audio.activeRecordingConfigurations.isNotEmpty()

    private suspend fun follow() {
        var isSpeaking = false // or listening, the headset is in use
        var hasSpoken = false
        var isListening = true
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                when (intent.getIntExtra(BluetoothHeadset.EXTRA_STATE, 0)) {
                    BluetoothHeadset.STATE_AUDIO_CONNECTED -> isSpeaking = !isListening
                    BluetoothHeadset.STATE_AUDIO_DISCONNECTED -> {
                        if (isSpeaking) hasSpoken = true
                        isSpeaking = false
                    }
                }
            }
        }
        ContextCompat.registerReceiver(
            service, receiver, IntentFilter(BluetoothHeadset.ACTION_AUDIO_STATE_CHANGED),
            ContextCompat.RECEIVER_EXPORTED // it comes from the system
        )
        try {
            val finder = AnswerFinder()
            finder.onStarted(read("started"))
            val startedAt = SystemClock.elapsedRealtime()
            var hasRecorded = false
            while (isListening) {
                if (isRecording()) hasRecorded = true
                else if (hasRecorded || SystemClock.elapsedRealtime() - startedAt > NO_RECORDING_MS)
                    isListening = false
                finder.onListening(read("listening"))
                if (SystemClock.elapsedRealtime() - startedAt > MAX_LISTENING_MS) return
                delay(INTERVAL_MS)
            }
            log.i(TAG, "The assistant has heard something")
            service.keepAwake()

            var sent = ""
            var previous = ""
            var changedAt = SystemClock.elapsedRealtime()
            while (scope.isActive) {
                val now = SystemClock.elapsedRealtime()
                val answer = finder.answer(read("answering"))
                if (answer != previous) changedAt = now
                previous = answer
                val quietFor = now - changedAt
                val isAnswer = isSpeaking || hasSpoken || !AnswerFinder.canBeStatus(answer)
                // it writes the answer bit by bit
                if (answer.isNotEmpty() && isAnswer && answer != sent && quietFor >= STEADY_MS) {
                    sent = answer
                    send(answer, false)
                }
                val isDone = hasSpoken && !isSpeaking && quietFor >= STEADY_MS ||
                        !isSpeaking && quietFor > (if (sent.isEmpty()) NO_ANSWER_MS else NOT_SPOKEN_MS)
                if (isDone) {
                    // the window can close together with the sound
                    if (sent.isNotEmpty()) send(answer.ifEmpty { sent }, true)
                    log.i(TAG, "Finished, spoken: $hasSpoken, ${sent.length} characters")
                    return
                }
                delay(INTERVAL_MS)
            }
        } finally {
            service.unregisterReceiver(receiver)
        }
    }

    private suspend fun read(phase: String): List<ScreenText> = withContext(Dispatchers.Default) {
        val screen = try {
            AssistantReader.instance?.read().orEmpty()
        } catch (e: RuntimeException) { // the window has changed meanwhile
            log.w(TAG, "Can't read the window: ${e.message}")
            emptyList()
        }
        AssistantRecorder.record(service, phase, screen)
        screen
    }

    private fun send(text: String, isLast: Boolean) = service.send(
        RPCMessage(
            VoiceAPI.ID,
            AssistantAnswerData(text.take(MAX_LENGTH), isLast, isLast && AnswerFinder.isQuestion(text))
        )
    )

    companion object {
        private const val TAG = "AssistantSession"
        private const val INTERVAL_MS = 300L
        private const val STEADY_MS = 600L
        private const val NO_RECORDING_MS = 5_000L
        private const val MAX_LISTENING_MS = 60_000L
        private const val NO_ANSWER_MS = 45_000L // it can search the web, or use another app
        private const val NOT_SPOKEN_MS = 8_000L
        private const val MAX_LENGTH = 6000
    }
}
