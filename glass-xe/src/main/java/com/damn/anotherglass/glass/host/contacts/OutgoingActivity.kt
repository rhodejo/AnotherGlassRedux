package com.damn.anotherglass.glass.host.contacts

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.media.AudioManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.TypedValue
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.ImageView
import android.widget.TextView
import com.damn.anotherglass.glass.host.R
import com.damn.anotherglass.glass.host.Uninterrupted
import com.damn.anotherglass.glass.host.voice.StatusOverlay
import com.damn.anotherglass.glass.host.voice.VoiceLink
import com.damn.anotherglass.glass.host.voice.VoiceRecorder
import com.damn.anotherglass.shared.BinaryData
import com.damn.anotherglass.shared.contacts.ContactsAPI
import com.damn.anotherglass.shared.contacts.OutgoingAnswerData
import com.damn.anotherglass.shared.contacts.OutgoingData
import com.damn.anotherglass.shared.contacts.OutgoingData.Kind
import com.damn.anotherglass.shared.contacts.OutgoingStatusData
import com.damn.anotherglass.shared.notifications.NotificationReplyData
import com.damn.anotherglass.shared.notifications.NotificationsAPI
import com.damn.anotherglass.shared.rpc.RPCMessage
import com.damn.anotherglass.shared.voice.VoiceStatusData
import com.damn.anotherglass.shared.voice.VoiceStatusData.State
import com.google.android.glass.media.Sounds
import com.google.android.glass.touchpad.Gesture
import com.google.android.glass.touchpad.GestureDetector

/**
 * A call, a message or a reply on its way out. The wearer picks who it is for if there are
 * several, says the message if it is missing, and sees all of it before it is sent.
 *
 * Tap to go on, swipe down to cancel. A call starts by itself after a moment.
 */
class OutgoingActivity : Activity() {

    private enum class Step { Choosing, ChoosingKind, Calling, Listening, Confirming, Sending, Finished }

    private val handler = Handler(Looper.getMainLooper())
    private lateinit var gestureDetector: GestureDetector
    private lateinit var titleView: TextView
    private lateinit var textView: TextView
    private lateinit var photoView: ImageView
    private lateinit var hintView: TextView

    /** null for a reply */
    private var outgoing: OutgoingData? = null
    private var replyKey: String? = null
    private var replyName: String = ""
    private var option = 0
    private var kind: Kind? = null
    private var message: String? = null
    private lateinit var step: Step

    private var id = 0
    private var session = 0
    private var recorder: VoiceRecorder? = null
    private val voiceListener: (VoiceStatusData) -> Unit = ::onSpeech
    private val statusListener: (OutgoingStatusData) -> Unit = ::onAnswer

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        outgoing = intent.getSerializableExtra(EXTRA_DATA) as? OutgoingData
        replyKey = intent.getStringExtra(EXTRA_KEY)
        replyName = intent.getStringExtra(EXTRA_NAME).orEmpty()
        if (outgoing?.options.isNullOrEmpty() && replyKey == null) return finish()
        if (VoiceLink.sender == null) {
            StatusOverlay.flash(this, R.string.voice_not_connected)
            return finish()
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContentView(R.layout.activity_outgoing)
        titleView = findViewById(R.id.outgoing_title)
        textView = findViewById(R.id.outgoing_text)
        photoView = findViewById(R.id.outgoing_photo)
        hintView = findViewById(R.id.outgoing_hint)
        gestureDetector = GestureDetector(this).setBaseListener(::onGesture)
        listener = statusListener
        id = outgoing?.id ?: SystemClock.elapsedRealtime().toInt()
        message = outgoing?.text
        kind = outgoing?.kind
        if (hasChoice) choose(0) else goOn()
    }

    private val options get() = outgoing?.options.orEmpty()
    private val isCall get() = kind == Kind.Call
    private val hasChoice get() = options.size > 1 || outgoing?.pick == true
    private val name get() = options.getOrNull(option)?.name ?: replyName
    /** With the kind of number, there can be more than one */
    private val who
        get() = options.getOrNull(option)?.label.orEmpty().let { if (it.isEmpty()) name else "$name · $it" }

    //region Steps
    private fun choose(position: Int) {
        step = Step.Choosing
        option = position
        val chosen = options[position]
        kind = outgoing?.kind // it can have been chosen for somebody else before
        show(
            if (options.size > 1) getString(R.string.outgoing_who, position + 1, options.size)
            else getString(R.string.outgoing_who_single),
            if (chosen.label.isNullOrEmpty()) chosen.name else "${chosen.name}\n${chosen.label}",
            getString(if (isCall) R.string.outgoing_tap_to_call else R.string.outgoing_tap_to_text),
            chosen.photo
        )
        giveUpAfter(WAITING_MS)
    }

    private fun chooseKind(value: Kind) {
        step = Step.ChoosingKind
        kind = value
        show(
            name, getString(if (value == Kind.Call) R.string.outgoing_call else R.string.outgoing_text),
            getString(if (value == Kind.Call) R.string.outgoing_swipe_to_text else R.string.outgoing_swipe_to_call),
            options[option].photo
        )
        giveUpAfter(WAITING_MS)
    }

    private fun goOn() {
        if (kind == Kind.Any) return chooseKind(Kind.Call)
        // a tap has chosen this one already
        if (isCall) return if (hasChoice) send() else announceCall()
        if (message.isNullOrBlank()) listen() else confirm()
    }

    /** It was said clearly who to call, so a tap is not needed. There is time to stop it. */
    private fun announceCall() {
        step = Step.Calling
        show(getString(R.string.outgoing_calling), who, getString(R.string.outgoing_cancel_hint))
        handler.removeCallbacksAndMessages(null)
        handler.postDelayed(::send, CALL_DELAY_MS)
    }

    private fun listen() {
        step = Step.Listening
        message = null
        show(getString(R.string.outgoing_to, name), getString(R.string.outgoing_say_message), getString(R.string.voice_listening_hint))
        session = SystemClock.elapsedRealtime().toInt()
        VoiceLink.listener = voiceListener
        recorder?.cancel()
        recorder = VoiceRecorder(session, true).also { it.start() }
        giveUpAfter(LISTENING_MS)
    }

    private fun onSpeech(status: VoiceStatusData) {
        if (status.session != session || step != Step.Listening) return
        when (status.state) {
            State.Partial -> setText(status.text)
            State.Done -> {
                recorder?.finish()
                message = status.text
                play(Sounds.SUCCESS)
                confirm()
            }
            State.Failed -> {
                recorder?.finish()
                play(Sounds.ERROR)
                confirm()
            }
            State.Unsupported -> close(R.string.outgoing_no_speech)
            null -> Unit // a newer version of the phone app
        }
    }

    /** Without a message there is only something to say again. */
    private fun confirm() {
        step = Step.Confirming
        val text = message
        if (text.isNullOrBlank()) show(
            getString(R.string.outgoing_to, name), getString(R.string.voice_not_recognized), getString(R.string.outgoing_again_hint)
        ) else show(getString(R.string.outgoing_to, who), text, getString(R.string.outgoing_send_hint))
        giveUpAfter(WAITING_MS)
    }

    private fun send() {
        val sender = VoiceLink.sender ?: return close(R.string.voice_not_connected)
        step = Step.Sending
        show(getString(if (isCall) R.string.outgoing_calling else R.string.outgoing_sending), if (isCall) who else message, "")
        sender.send(
            if (replyKey != null) RPCMessage(NotificationsAPI.ID, NotificationReplyData(id, replyKey, message))
            else RPCMessage(ContactsAPI.ID, OutgoingAnswerData(id, option, kind, message, isCall && GlassDialer.canDial(this)))
        )
        handler.removeCallbacksAndMessages(null)
        // it can have been sent, so don't say that it wasn't
        handler.postDelayed({ finishWith(getString(R.string.agenda_no_answer), false) }, ANSWER_MS)
    }

    private fun onAnswer(status: OutgoingStatusData) {
        if (status.id != id || step != Step.Sending) return
        if (!status.done) return finishWith(status.error.orEmpty(), false)
        setResult(RESULT_OK)
        status.dial?.let { return dial(it) }
        // Glass shows its own screen for the call
        if (isCall) finish() else finishWith(getString(R.string.outgoing_sent), true)
    }

    private fun dial(number: String) {
        // it would be a second one
        if (GlassDialer.isInCall(this)) return finishWith(getString(R.string.assistant_in_call), false)
        GlassDialer.dial(this, number)
        handler.removeCallbacksAndMessages(null)
        waitForCall(SystemClock.elapsedRealtime() + CALL_START_MS)
    }

    /** Glass shows its own screen once the phone has accepted the number. Never dials twice. */
    private fun waitForCall(deadline: Long) {
        when {
            GlassDialer.isInCall(this) -> finish()
            SystemClock.elapsedRealtime() > deadline -> finishWith(getString(R.string.outgoing_no_call), false)
            else -> handler.postDelayed({ waitForCall(deadline) }, CALL_CHECK_MS)
        }
    }

    private fun finishWith(text: String, isDone: Boolean) {
        step = Step.Finished
        play(if (isDone) Sounds.SUCCESS else Sounds.ERROR)
        show(if (isCall) name else getString(R.string.outgoing_to, name), text, "")
        handler.removeCallbacksAndMessages(null)
        handler.postDelayed(::finish, if (isDone) DONE_MS else ERROR_MS)
    }
    //endregion

    private fun onGesture(gesture: Gesture): Boolean {
        when (gesture) {
            Gesture.TAP -> when (step) {
                Step.Choosing, Step.ChoosingKind -> goOn()
                Step.Calling -> send()
                Step.Listening -> recorder?.finish()
                Step.Confirming -> if (message.isNullOrBlank()) listen() else send()
                Step.Sending, Step.Finished -> return true
            }
            Gesture.SWIPE_RIGHT, Gesture.SWIPE_LEFT -> when {
                step == Step.Choosing -> {
                    val next = option + if (gesture == Gesture.SWIPE_RIGHT) 1 else -1
                    if (next in options.indices) choose(next) else play(Sounds.DISALLOWED)
                    return true
                }
                step == Step.ChoosingKind -> {
                    chooseKind(if (isCall) Kind.Text else Kind.Call)
                    return true
                }
                step == Step.Confirming && gesture == Gesture.SWIPE_RIGHT -> listen()
                else -> return true
            }
            else -> return false
        }
        play(Sounds.TAP)
        return true
    }

    override fun onGenericMotionEvent(event: MotionEvent): Boolean =
        if (::gestureDetector.isInitialized) gestureDetector.onMotionEvent(event)
        else super.onGenericMotionEvent(event)

    // Glass reports a swipe down as the back button
    override fun onBackPressed() {
        // too late to stop it, and it must not look as if it was
        if (::step.isInitialized && step == Step.Sending) return play(Sounds.DISALLOWED)
        play(Sounds.DISMISSED)
        if (::step.isInitialized && step == Step.ChoosingKind) return choose(option)
        super.onBackPressed()
    }

    //region View
    private fun show(title: String, text: String?, hint: String, photo: BinaryData? = null) {
        titleView.text = title
        val bitmap = photo?.bytes?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }
        photoView.setImageBitmap(bitmap)
        photoView.visibility = if (bitmap != null) View.VISIBLE else View.GONE
        setText(text)
        hintView.text = hint
        hintView.visibility = if (hint.isEmpty()) View.GONE else View.VISIBLE
    }

    private fun setText(text: String?) {
        val length = text.orEmpty().length
        textView.setTextSize(TypedValue.COMPLEX_UNIT_PX, if (length < 50) 48f else if (length < 130) 36f else 28f)
        textView.text = text
    }

    private fun giveUpAfter(delay: Long) {
        handler.removeCallbacksAndMessages(null)
        handler.postDelayed({ close(R.string.outgoing_not_sent) }, delay)
    }

    private fun close(reason: Int) {
        play(Sounds.ERROR)
        StatusOverlay.flash(this, reason)
        finish()
    }

    private fun play(sound: Int) {
        (getSystemService(AUDIO_SERVICE) as? AudioManager)?.playSoundEffect(sound)
    }
    //endregion

    override fun onResume() {
        super.onResume()
        Uninterrupted.isShown = true
    }

    override fun onPause() {
        Uninterrupted.isShown = false
        super.onPause()
    }

    /** The screen is off, or something else came up: nothing may be sent unseen. */
    override fun onStop() {
        super.onStop()
        finish()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        recorder?.let { if (step == Step.Listening) it.cancel() else it.finish() }
        // Glass can destroy this one long after it was closed, when the next one is open already
        if (VoiceLink.listener === voiceListener) VoiceLink.listener = null
        if (listener === statusListener) listener = null
        super.onDestroy()
    }

    companion object {
        private const val EXTRA_DATA = "data"
        private const val EXTRA_KEY = "key"
        private const val EXTRA_NAME = "name"

        private const val CALL_DELAY_MS = 3000L
        private const val WAITING_MS = 60_000L
        private const val LISTENING_MS = 30_000L
        private const val ANSWER_MS = 25_000L
        private const val CALL_START_MS = 8000L
        private const val CALL_CHECK_MS = 250L
        private const val DONE_MS = 1500L
        private const val ERROR_MS = 4000L

        internal var listener: ((OutgoingStatusData) -> Unit)? = null

        @JvmStatic
        fun start(context: Context, data: OutgoingData) = context.startActivity(
            Intent(context, OutgoingActivity::class.java)
                .putExtra(EXTRA_DATA, data)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )

        /** Its result is RESULT_OK once the phone has passed it on. */
        fun reply(context: Context, key: String, name: String): Intent =
            Intent(context, OutgoingActivity::class.java).putExtra(EXTRA_KEY, key).putExtra(EXTRA_NAME, name)

        @JvmStatic
        fun onStatus(status: OutgoingStatusData) {
            listener?.invoke(status)
        }
    }
}
