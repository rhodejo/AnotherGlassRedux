package com.damn.anotherglass.extensions.voice

import android.annotation.SuppressLint
import android.content.Intent
import android.media.AudioFormat
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.annotation.RequiresApi
import com.damn.anotherglass.core.GlassService
import com.damn.anotherglass.logging.ALog
import com.damn.anotherglass.shared.rpc.RPCMessage
import com.damn.anotherglass.shared.voice.VoiceAPI
import com.damn.anotherglass.shared.voice.VoiceAudioData
import com.damn.anotherglass.shared.voice.VoiceStatusData
import com.damn.anotherglass.shared.voice.VoiceStatusData.State
import com.damn.xray.core.Logger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import java.io.IOException
import java.util.Locale

/**
 * Recognizes what is said to Glass. Glass itself needs WiFi for that, so it sends the sound here,
 * and it is recognized on the phone, without internet or access to the phone's microphone.
 *
 * Use on the main thread only.
 */
class SpeechExtension(private val service: GlassService) {

    private val log = ALog(Logger.get(TAG))
    private val handler = Handler(Looper.getMainLooper())

    private var sessionId = 0
    private var session: Session? = null

    fun onAudio(data: VoiceAudioData) {
        if (data.session != sessionId) {
            stop()
            sessionId = data.session
            service.keepAwake()
            if (data.cancelled) return
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                !SpeechRecognizer.isOnDeviceRecognitionAvailable(service)
            ) {
                log.w(TAG, "On-device speech recognition is not available")
                reply(State.Unsupported, null)
                return
            }
            session = Session(data.session, data.dictation).also { it.start() }
        }
        val current = session ?: return // already finished
        if (data.cancelled) return stop()
        data.pcm?.let { current.audio.trySend(it) }
        if (data.last) current.audio.close()
    }

    @SuppressLint("NewApi") // older versions never have a session
    fun stop() {
        session?.release()
        session = null
    }

    private fun reply(state: State, text: String?) =
        service.send(RPCMessage(VoiceAPI.ID, VoiceStatusData(sessionId, state, text)))

    private fun finish(finished: Session, state: State, text: String?) {
        if (session !== finished) return // only the first result counts
        stop()
        log.i(TAG, "Finished: $state")
        reply(state, text)
        // a message is confirmed on Glass first, it comes back from there
        if (state == State.Done && !finished.isDictation) VoiceCommandParser.handle(service, text)
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private inner class Session(private val id: Int, val isDictation: Boolean) : RecognitionListener {

        val audio = Channel<ByteArray>(Channel.UNLIMITED)

        private val recognizer = SpeechRecognizer.createOnDeviceSpeechRecognizer(service)
        private val timeout = Runnable { finishWithLastText() }
        private var lastText = ""
        private lateinit var intent: Intent

        fun start() {
            val (input, output) = ParcelFileDescriptor.createPipe()
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    ParcelFileDescriptor.AutoCloseOutputStream(output).use {
                        for (chunk in audio) it.write(chunk)
                        it.write(ByteArray(VoiceAudioData.SAMPLE_RATE)) // half a second of silence
                    }
                } catch (_: IOException) {
                    // the recognizer has heard enough
                }
            }
            intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(
                    RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                    RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
                )
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag())
                .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                .putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE, input)
                .putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_CHANNEL_COUNT, 1)
                .putExtra(
                    RecognizerIntent.EXTRA_AUDIO_SOURCE_ENCODING, AudioFormat.ENCODING_PCM_16BIT
                )
                .putExtra(
                    RecognizerIntent.EXTRA_AUDIO_SOURCE_SAMPLING_RATE, VoiceAudioData.SAMPLE_RATE
                )
            if (isDictation) intent.putExtra(
                RecognizerIntent.EXTRA_ENABLE_FORMATTING, RecognizerIntent.FORMATTING_OPTIMIZE_QUALITY
            )
            recognizer.setRecognitionListener(this)
            recognizer.startListening(intent)
            handler.postDelayed(timeout, if (isDictation) DICTATION_TIMEOUT_MS else TIMEOUT_MS)
            log.i(TAG, "Listening, session $id")
        }

        fun release() {
            handler.removeCallbacks(timeout)
            audio.cancel()
            recognizer.destroy()
        }

        override fun onPartialResults(results: Bundle) {
            val text = textOf(results)
            // The final text comes here, onResults is empty on Pixel phones. It is empty after a
            // pause before the wearer starts to speak, keep listening then.
            if (results.getBoolean(KEY_FINAL_RESULT)) {
                if (text.isNotEmpty()) lastText = text
                if (lastText.isNotEmpty()) finishWithLastText()
            } else if (text.isNotEmpty() && text != lastText) {
                lastText = text
                reply(State.Partial, text)
            }
        }

        override fun onResults(results: Bundle) {
            textOf(results).let { if (it.isNotEmpty()) lastText = it }
            finishWithLastText()
        }

        override fun onError(error: Int) {
            log.w(TAG, "Recognition error $error")
            if (error == SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED ||
                error == SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE
            ) {
                recognizer.triggerModelDownload(intent) // for the next time
                finish(this, State.Unsupported, null)
            } else {
                finishWithLastText()
            }
        }

        private fun finishWithLastText() =
            if (lastText.isEmpty()) finish(this, State.Failed, null)
            else finish(this, State.Done, lastText)

        private fun textOf(results: Bundle) =
            results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull().orEmpty().trim()
                .let { if (isDictation) it.replaceFirstChar(Char::uppercase) else it.trimEnd('.', '?', '!', ',') }

        override fun onReadyForSpeech(params: Bundle?) = Unit
        override fun onBeginningOfSpeech() = Unit
        override fun onRmsChanged(rmsdB: Float) = Unit
        override fun onBufferReceived(buffer: ByteArray?) = Unit
        override fun onEndOfSpeech() = Unit
        override fun onEvent(eventType: Int, params: Bundle?) = Unit
    }

    companion object {
        private const val TAG = "SpeechExtension"
        private const val KEY_FINAL_RESULT = "final_result"
        private const val TIMEOUT_MS = 15_000L
        private const val DICTATION_TIMEOUT_MS = 28_000L
    }
}
