package com.damn.anotherglass.glass.host.timer

import android.app.Activity
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.util.TypedValue
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.widget.TextView
import com.damn.anotherglass.glass.host.R
import com.google.android.glass.media.Sounds

/** Beeps until the wearer taps or swipes down, but not forever. */
class TimerDoneActivity : Activity() {

    private val handler = Handler(Looper.getMainLooper())
    private var tone: ToneGenerator? = null
    private var beeps = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(
            WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON or
                    WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED
        )
        setContentView(R.layout.layout_timer_card)
        findViewById<TextView>(R.id.timer_left).apply {
            setText(R.string.timer_done)
            setTextSize(TypedValue.COMPLEX_UNIT_PX, TEXT_SIZE)
        }
        findViewById<View>(R.id.timer_progress).visibility = View.INVISIBLE
        findViewById<TextView>(R.id.timer_status).text = getString(
            R.string.timer_done_hint, TimerState.format(intent.getLongExtra(EXTRA_DURATION, 0))
        )
        try {
            tone = ToneGenerator(AudioManager.STREAM_MUSIC, ToneGenerator.MAX_VOLUME)
        } catch (e: RuntimeException) { // all of them are in use
            Log.e(TAG, "Can't beep", e)
        }
        beep()
    }

    private fun beep() {
        if (beeps++ == MAX_BEEPS) return finish()
        tone?.startTone(ToneGenerator.TONE_PROP_BEEP2)
        handler.postDelayed(::beep, INTERVAL_MS)
    }

    // Glass reports a tap as this key
    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode != KeyEvent.KEYCODE_DPAD_CENTER) return super.onKeyDown(keyCode, event)
        (getSystemService(AUDIO_SERVICE) as? AudioManager)?.playSoundEffect(Sounds.DISMISSED)
        finish()
        return true
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        tone?.release()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "Timer"
        private const val INTERVAL_MS = 1500L
        private const val TEXT_SIZE = 96f
        private const val MAX_BEEPS = 40 // 1 minute
        const val EXTRA_DURATION = "duration"
    }
}
