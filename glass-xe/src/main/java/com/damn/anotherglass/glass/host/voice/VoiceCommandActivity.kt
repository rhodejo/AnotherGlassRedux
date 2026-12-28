package com.damn.anotherglass.glass.host.voice

import android.app.Activity
import android.content.Intent
import android.media.AudioManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.speech.RecognizerIntent
import android.util.Log
import android.view.KeyEvent
import android.view.WindowManager
import com.damn.anotherglass.glass.host.HostService
import com.damn.anotherglass.glass.host.MessageView
import com.damn.anotherglass.glass.host.R
import com.damn.anotherglass.shared.voice.VoiceStatusData
import com.damn.anotherglass.shared.voice.VoiceStatusData.State
import com.google.android.glass.media.Sounds

/**
 * Opened with "ok glass, make a request". Sends what is said to the phone, which recognizes it and
 * carries it out, and shows the text meanwhile. Tap when done speaking, swipe down to cancel.
 *
 * If the phone can't recognize speech, uses the recognizer of Glass, that needs WiFi.
 */
class VoiceCommandActivity : Activity() {

    private val handler = Handler(Looper.getMainLooper())
    private val session = SystemClock.elapsedRealtime().toInt()

    private lateinit var message: MessageView
    private var recorder: VoiceRecorder? = null
    private var isClosing = false
    private val statusListener: (VoiceStatusData) -> Unit = ::onStatus

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (VoiceLink.sender == null) {
            close(R.string.voice_not_connected)
            return
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        message = MessageView(
            this, getString(R.string.voice_listening), R.drawable.ic_mic_large, R.string.voice_listening_hint
        )
        setContentView(message.view)

        VoiceLink.listener = statusListener
        recorder = VoiceRecorder(session).also { it.start() }
        handler.postDelayed({ close(R.string.voice_not_recognized) }, TIMEOUT_MS)
    }

    private fun onStatus(status: VoiceStatusData) {
        if (status.session != session || isClosing) return
        when (status.state) {
            State.Partial -> show(status.text)
            State.Done -> {
                Log.i(TAG, "Recognized by the phone")
                isClosing = true
                recorder?.finish()
                show(status.text)
                message.setHint(0)
                play(Sounds.SUCCESS)
                handler.removeCallbacksAndMessages(null)
                handler.postDelayed(::finish, SHOW_RESULT_MS)
            }
            State.Failed -> close(R.string.voice_not_recognized)
            State.Unsupported -> recognizeOnGlass()
            null -> Unit // a newer version of the phone app
        }
    }

    private fun show(text: String?) {
        message.textView.text = text
    }

    private fun close(reason: Int) {
        play(Sounds.ERROR)
        StatusOverlay.flash(this, reason)
        finish()
    }

    private fun play(sound: Int) =
        (getSystemService(AUDIO_SERVICE) as? AudioManager)?.playSoundEffect(sound)

    // Glass reports a tap as this key
    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode != KeyEvent.KEYCODE_DPAD_CENTER) return super.onKeyDown(keyCode, event)
        recorder?.finish()
        return true
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        // Glass can destroy this one long after it was closed, when the next one is open already
        if (VoiceLink.listener === statusListener) VoiceLink.listener = null
        if (!isClosing) recorder?.cancel()
        super.onDestroy()
    }

    override fun onStop() {
        super.onStop()
        if (!isRecognizingOnGlass) finish()
    }

    //region Recognizer of Glass
    private var isRecognizingOnGlass = false

    private fun recognizeOnGlass() {
        handler.removeCallbacksAndMessages(null)
        recorder?.cancel()
        isRecognizingOnGlass = true
        try {
            startActivityForResult(
                Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(
                    RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                    RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
                ), REQUEST_SPEECH
            )
        } catch (e: Exception) {
            Log.e(TAG, "Speech recognizer unavailable", e)
            close(R.string.voice_not_recognized)
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        val phrase = data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (requestCode == REQUEST_SPEECH && resultCode == RESULT_OK && !phrase.isNullOrEmpty())
            startService(
                Intent(this, HostService::class.java)
                    .putExtra(HostService.EXTRA_VOICE_COMMAND, phrase)
            )
        finish()
    }
    //endregion

    companion object {
        private const val TAG = "VoiceCommandActivity"
        private const val REQUEST_SPEECH = 1001
        private const val TIMEOUT_MS = 16_000L
        private const val SHOW_RESULT_MS = 1500L
    }
}
