package com.damn.anotherglass.glass.host.translate

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.AudioManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.MotionEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.View
import android.view.WindowManager
import android.widget.ImageView
import android.widget.TextView
import com.damn.anotherglass.glass.host.R
import com.damn.anotherglass.glass.host.voice.StatusOverlay
import com.damn.anotherglass.glass.host.voice.VoiceLink
import com.damn.anotherglass.shared.rpc.RPCMessage
import com.damn.anotherglass.shared.translate.TranslateAPI
import com.damn.anotherglass.shared.translate.TranslateFrameData
import com.damn.anotherglass.shared.translate.TranslationData
import com.damn.anotherglass.shared.translate.TranslationData.State
import com.google.android.glass.media.Sounds
import com.google.android.glass.touchpad.Gesture
import com.google.android.glass.touchpad.GestureDetector
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs

/**
 * Opened with "ok glass, translate this". Shows what the camera sees, with the translation over
 * the texts. The phone reads and translates them, one picture after another.
 *
 * Swipe to zoom, tap to stop the picture. Then swipe to read the texts one by one, and tap to go
 * on. Swipe down to go back.
 */
class TranslateActivity : Activity(), SurfaceHolder.Callback {

    private enum class Mode { Live, Still, Reading }

    /** A picture that the phone has, or is working on. */
    private class Sent(val id: Int, val profile: MotionTracker.Profile, val time: Long)

    private val scope = CoroutineScope(Job() + Dispatchers.Main)
    private val handler = Handler(Looper.getMainLooper())
    private val camera = PreviewCamera(::onFrame)
    private lateinit var surface: SurfaceView
    private lateinit var picture: ImageView
    private lateinit var translation: TranslationView
    private lateinit var status: TextView
    private lateinit var reader: ReaderView
    private lateinit var gestureDetector: GestureDetector

    private var mode = Mode.Live
    private var isResumed = false
    private var hasSurface = false
    private var attempts = 0
    private var zoom = 0

    private var lastId = 0
    private var lastStill = 0
    private var waitingFor: Sent? = null
    private var answered: Sent? = null
    private var checkAgainAt = 0L
    private var previous: MotionTracker.Profile? = null
    private var movingSince = 0L
    private var isOdd = false
    private var isStopping = false
    private var stillJpeg: ByteArray? = null
    private val answerListener: (TranslationData) -> Unit = ::onAnswer
    private var stillProfile: MotionTracker.Profile? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val sender = VoiceLink.sender ?: return close(R.string.voice_not_connected)
        // the phone needs some time to get ready, and the camera as well
        sender.send(RPCMessage(TranslateAPI.ID, TranslateFrameData(0, null, false)))
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContentView(R.layout.activity_translate)
        surface = findViewById(R.id.translate_camera)
        picture = findViewById(R.id.translate_picture)
        translation = findViewById(R.id.translate_texts)
        status = findViewById(R.id.translate_status)
        reader = ReaderView(findViewById(R.id.translate_reader))
        surface.holder.addCallback(this)
        listener = answerListener
        gestureDetector = GestureDetector(this).setBaseListener(::onGesture)
        showStatus(getString(R.string.translate_hint))
        keepOpen()
    }

    //region Input
    private fun onGesture(gesture: Gesture): Boolean {
        keepOpen()
        when (gesture) {
            Gesture.TAP -> {
                play(Sounds.TAP)
                if (mode == Mode.Live) isStopping = camera.isOpen // with the next frame
                else goLive()
            }
            Gesture.SWIPE_RIGHT -> swipe(1)
            Gesture.SWIPE_LEFT -> swipe(-1)
            else -> return false
        }
        return true
    }

    private fun swipe(step: Int) {
        when (mode) {
            Mode.Live -> {
                val next = zoom + step
                if (next !in ZOOMS.indices) return play(Sounds.DISALLOWED)
                zoom = next
                camera.setZoom(ZOOMS[zoom])
                forget() // it is another picture now
                showStatus(getString(R.string.translate_zoom, ZOOMS[zoom]))
            }
            Mode.Still -> {
                if (step < 0 || translation.isEmpty) return play(Sounds.DISALLOWED)
                mode = Mode.Reading
                reader.show(translation.blocks, 0)
            }
            Mode.Reading -> when (val next = reader.position + step) {
                -1 -> showPicture()
                in translation.blocks.indices -> reader.show(translation.blocks, next)
                else -> play(Sounds.DISALLOWED)
            }
        }
    }

    // Glass reports a swipe down as the back button
    override fun onBackPressed() {
        keepOpen()
        when (mode) {
            Mode.Reading -> showPicture()
            Mode.Still -> goLive()
            Mode.Live -> {
                play(Sounds.DISMISSED)
                super.onBackPressed()
            }
        }
    }

    override fun onGenericMotionEvent(event: MotionEvent): Boolean =
        if (::gestureDetector.isInitialized) gestureDetector.onMotionEvent(event)
        else super.onGenericMotionEvent(event)

    private fun play(sound: Int) {
        (getSystemService(AUDIO_SERVICE) as? AudioManager)?.playSoundEffect(sound)
    }
    //endregion

    //region Modes
    private fun showPicture() {
        mode = Mode.Still
        reader.hide()
    }

    private fun goLive() {
        mode = Mode.Live
        stillJpeg = null
        stillProfile = null
        reader.hide()
        picture.visibility = View.GONE
        picture.setImageBitmap(null)
        forget()
        showStatus(getString(R.string.translate_searching))
        startCamera()
    }

    /** Stops at this frame. The translation of the last one stays until its own arrives. */
    private fun stop(frame: Frame, profile: MotionTracker.Profile) {
        isStopping = false
        mode = Mode.Still
        // the last picture stays on the surface for the moment
        camera.close()
        showStatus(getString(R.string.translate_working))
        val id = ++lastId
        lastStill = id
        val sent = Sent(id, profile, now())
        waitingFor = sent
        scope.launch {
            // there is time to read small letters now
            val jpeg = withContext(Dispatchers.Default) { frame.toGray().toJpeg(QUALITY_STILL) }
            if (waitingFor === sent) {
                stillJpeg = jpeg
                stillProfile = profile
                send(sent, jpeg, true)
            }
            val bitmap = withContext(Dispatchers.Default) {
                val color = frame.toJpeg(QUALITY_SHOWN)
                BitmapFactory.decodeByteArray(color, 0, color.size, BitmapFactory.Options().apply {
                    inPreferredConfig = Bitmap.Config.RGB_565
                })
            }
            // it can be live again, or even another picture
            if (mode == Mode.Live || lastStill != id) return@launch
            picture.setImageBitmap(bitmap)
            picture.visibility = View.VISIBLE
        }
    }

    private fun forget() {
        waitingFor = null
        answered = null
        previous = null
        translation.blocks = emptyList()
        handler.removeCallbacks(onNoAnswer)
        handler.removeCallbacks(askAgain)
    }

    private fun showStatus(text: CharSequence) {
        status.text = text
        status.visibility = View.VISIBLE
    }

    private fun close(reason: Int) {
        play(Sounds.ERROR)
        StatusOverlay.flash(this, reason)
        finish()
    }

    /** The camera takes a lot of power, so it doesn't run forever if Glass is put away. */
    private fun keepOpen() {
        handler.removeCallbacks(onUnused)
        handler.postDelayed(onUnused, UNUSED_MS)
    }

    private val onUnused = Runnable { close(R.string.translate_stopped) }
    //endregion

    //region Pictures
    private fun onFrame(data: ByteArray, width: Int, height: Int) {
        if (mode != Mode.Live) return
        // half of them is smooth enough, and leaves time for the rest
        isOdd = !isOdd
        if (isOdd && !isStopping) return
        val profile = MotionTracker.profile(data, width, height)
        if (isStopping) {
            follow(profile)
            return stop(Frame(data.copyOf(), width, height), profile)
        }
        val moved = previous?.let { MotionTracker.shift(it, profile) }
        previous = profile
        val shift = follow(profile)

        if (waitingFor != null) return
        val now = now()
        // it is blurred while the head turns
        if (moved == null || maxOf(abs(moved.x), abs(moved.y)) > STEADY) {
            if (movingSince == 0L) movingSince = now
            if (now - movingSince < MAX_MOVING_MS) return
        }
        movingSince = 0
        val isSame = shift != null && maxOf(abs(shift.x), abs(shift.y)) < SAME
        if (isSame && now < checkAgainAt) return

        val sent = Sent(++lastId, profile, now)
        waitingFor = sent
        val frame = Frame(data.copyOf(), width, height)
        scope.launch {
            val jpeg = withContext(Dispatchers.Default) { frame.toGray().toJpeg(QUALITY_LIVE) }
            if (waitingFor === sent) send(sent, jpeg, false)
        }
    }

    /** Keeps the translation on its text. null if that is not in the picture anymore. */
    private fun follow(profile: MotionTracker.Profile): MotionTracker.Shift? {
        val shift = answered?.let { MotionTracker.shift(it.profile, profile) }
        if (shift != null) translation.moveTo(shift.x, shift.y)
        translation.visibility = if (shift != null) View.VISIBLE else View.INVISIBLE
        return shift
    }

    private fun send(sent: Sent, jpeg: ByteArray, still: Boolean) {
        val sender = VoiceLink.sender ?: return close(R.string.voice_not_connected)
        sender.send(RPCMessage(TranslateAPI.ID, TranslateFrameData(sent.id, jpeg, still)))
        handler.removeCallbacks(onNoAnswer)
        handler.postDelayed(onNoAnswer, NO_ANSWER_MS)
    }

    private val onNoAnswer = Runnable {
        if (VoiceLink.sender == null) return@Runnable close(R.string.voice_not_connected)
        waitingFor = null
        showStatus(getString(R.string.agenda_no_answer))
        if (mode != Mode.Live) sendStill()
    }

    private val askAgain = Runnable { sendStill() }

    /** Once more the same picture, the phone was not ready for it. */
    private fun sendStill() {
        val jpeg = stillJpeg ?: return
        val profile = stillProfile ?: return
        val sent = Sent(++lastId, profile, now())
        waitingFor = sent
        send(sent, jpeg, true)
    }
    //endregion

    private fun onAnswer(data: TranslationData) {
        val sent = waitingFor
        if (sent == null || sent.id != data.id) return // too late
        handler.removeCallbacks(onNoAnswer)
        Log.d(TAG, "${data.state} after ${now() - sent.time} ms")
        waitingFor = null
        answered = sent
        checkAgainAt = now() + when (data.state) {
            State.Detecting -> 0 // it needs more pictures for that
            State.Downloading, State.NeedsDownload -> ASK_AGAIN_MS
            else -> CHECK_AGAIN_MS
        }
        if (data.state == State.Translated && data.blocks.map { it.text } != translation.blocks.map { it.text })
            keepOpen()
        translation.blocks = if (data.state == State.Translated) data.blocks.sortedBy { it.top } else emptyList()
        if (mode == Mode.Live) {
            translation.moveTo(0f, 0f)
            previous?.let(::follow)
        } else {
            translation.moveTo(0f, 0f)
            translation.visibility = View.VISIBLE
            if (data.state == State.Downloading || data.state == State.NeedsDownload || data.state == State.Detecting)
                handler.postDelayed(askAgain, ASK_AGAIN_MS)
        }
        showStatus(describe(data))
    }

    private fun describe(data: TranslationData): String {
        val language = data.language
        return when (data.state) {
            State.Translated ->
                if (mode == Mode.Live) getString(R.string.translate_from, language)
                else getString(R.string.translate_from_still, language)
            State.NoText -> getString(if (mode == Mode.Live) R.string.translate_searching else R.string.translate_nothing)
            State.SameLanguage -> getString(R.string.translate_same, language)
            State.Detecting -> getString(R.string.translate_detecting)
            State.Downloading ->
                if (language == null) getString(R.string.translate_preparing)
                else getString(R.string.translate_downloading, language)
            State.NeedsDownload -> getString(R.string.translate_needs_download, language)
            State.Unsupported, null -> getString(R.string.translate_unsupported)
        }
    }

    //region Camera
    override fun surfaceCreated(holder: SurfaceHolder) {
        hasSurface = true
        startCamera()
    }

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) = Unit

    override fun surfaceDestroyed(holder: SurfaceHolder) {
        hasSurface = false
        camera.close()
    }

    override fun onResume() {
        super.onResume()
        isResumed = true
        isShown = true
        startCamera()
    }

    override fun onPause() {
        isResumed = false
        isShown = false
        camera.close() // others need it, such as the camera button
        super.onPause()
    }

    /** The screen is off, or the wearer went somewhere else. */
    override fun onStop() {
        super.onStop()
        finish()
    }

    private fun startCamera() {
        if (!isResumed || !hasSurface || mode != Mode.Live) return
        handler.removeCallbacks(openAgain)
        camera.open(surface.holder, ZOOMS[zoom]) { isOpen ->
            when {
                isOpen -> {
                    attempts = 0
                    camera.setZoom(ZOOMS[zoom]) // it can be another one by now
                }
                // Glass can still be closing it, after a photo for example
                ++attempts < CAMERA_ATTEMPTS -> handler.postDelayed(openAgain, CAMERA_RETRY_MS)
                else -> close(R.string.translate_camera_busy)
            }
        }
    }

    private val openAgain = Runnable { startCamera() }
    //endregion

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        scope.cancel()
        // Glass can destroy this one long after it was closed, when the next one is open already
        if (listener === answerListener) listener = null
        super.onDestroy()
    }

    private fun now() = SystemClock.elapsedRealtime()

    companion object {
        private const val TAG = "TranslateActivity"
        private val ZOOMS = floatArrayOf(1f, 1.5f, 2f, 3f, 4f)
        internal const val QUALITY_LIVE = 35
        private const val QUALITY_STILL = 60
        private const val QUALITY_SHOWN = 75

        // in parts of the picture
        private const val STEADY = 0.02f // from one frame to the next
        private const val SAME = 0.02f

        private const val MAX_MOVING_MS = 1000L
        private const val CHECK_AGAIN_MS = 3000L
        private const val NO_ANSWER_MS = 12_000L
        private const val ASK_AGAIN_MS = 2000L
        private const val UNUSED_MS = 3 * 60_000L
        private const val CAMERA_ATTEMPTS = 3 // each can take a second
        private const val CAMERA_RETRY_MS = 700L

        /** Cards that can wait must not come up now: that would close the camera. */
        @JvmStatic
        var isShown = false
            private set

        internal var listener: ((TranslationData) -> Unit)? = null

        @JvmStatic
        fun onTranslation(data: TranslationData) {
            listener?.invoke(data)
        }
    }
}
