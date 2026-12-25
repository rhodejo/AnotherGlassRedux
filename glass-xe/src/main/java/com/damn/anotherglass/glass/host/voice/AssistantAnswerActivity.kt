package com.damn.anotherglass.glass.host.voice

import android.app.Activity
import android.graphics.Color
import android.graphics.Typeface
import android.media.AudioManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.MotionEvent
import android.view.WindowManager
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.damn.anotherglass.glass.host.R
import com.google.android.glass.media.Sounds
import com.google.android.glass.touchpad.Gesture
import com.google.android.glass.touchpad.GestureDetector
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * The whole answer of the assistant. Swipe on the touchpad to scroll, tap to reply, swipe down to
 * close it. It stays in the timeline if the screen just turns off.
 */
class AssistantAnswerActivity : Activity() {

    private val scope = CoroutineScope(Job() + Dispatchers.Main)
    private val handler = Handler(Looper.getMainLooper())
    private var gestureDetector: GestureDetector? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val answerView = textView(R.dimen.text_body, R.color.text_primary)
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(PADDING, PADDING, PADDING, PADDING)
            addView(answerView, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
            addView(
                textView(R.dimen.text_footnote, R.color.text_secondary).apply { setText(R.string.assistant_reply_hint) },
                LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = PADDING / 2 }
            )
        }
        val scrollView = ScrollView(this).apply {
            setBackgroundColor(Color.BLACK)
            addView(container)
        }
        setContentView(scrollView)

        gestureDetector = GestureDetector(this).apply {
            setScrollListener { _, delta, _ ->
                scrollView.scrollBy(0, delta.toInt())
                keepScreenOn()
                true
            }
            setBaseListener { gesture ->
                if (gesture == Gesture.TAP) {
                    play(Sounds.TAP)
                    AssistantCardController.onWearerSpoke()
                    HeadsetAssistant.open(this@AssistantAnswerActivity, true)
                    true
                } else false
            }
        }
        scope.launch {
            AssistantCardController.answer.collect {
                if (it == null) return@collect finish()
                // a new one, not more of the same
                if (!it.startsWith(answerView.text.take(20))) scrollView.scrollTo(0, 0)
                answerView.text = it
                keepScreenOn()
            }
        }
    }

    private fun textView(size: Int, color: Int) = TextView(this).apply {
        setTextSize(TypedValue.COMPLEX_UNIT_PX, resources.getDimension(size))
        @Suppress("DEPRECATION")
        setTextColor(resources.getColor(color))
        typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
        setLineSpacing(0f, 1.15f)
    }

    /** Long enough to read a screen. */
    private fun keepScreenOn() {
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        handler.removeCallbacksAndMessages(null)
        handler.postDelayed(
            { window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }, READING_MS
        )
    }

    private fun play(sound: Int) =
        (getSystemService(AUDIO_SERVICE) as? AudioManager)?.playSoundEffect(sound)

    // Glass reports a swipe down as the back button
    override fun onBackPressed() {
        play(Sounds.DISMISSED)
        finish()
        AssistantCardController.onClosed?.invoke()
    }

    override fun onGenericMotionEvent(event: MotionEvent): Boolean =
        gestureDetector?.onMotionEvent(event) ?: super.onGenericMotionEvent(event)

    override fun onStart() {
        super.onStart()
        AssistantCardController.isShown = true
    }

    override fun onStop() {
        AssistantCardController.isShown = false
        super.onStop()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        scope.cancel()
        super.onDestroy()
    }

    private companion object {
        const val PADDING = 40
        const val READING_MS = 20_000L
    }
}
