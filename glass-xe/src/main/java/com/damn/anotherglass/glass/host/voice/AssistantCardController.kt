package com.damn.anotherglass.glass.host.voice

import android.app.PendingIntent
import android.content.Intent
import android.util.Log
import com.damn.anotherglass.glass.host.HostService
import com.damn.anotherglass.glass.host.R
import com.damn.anotherglass.shared.voice.AssistantAnswerData
import com.google.android.glass.timeline.LiveCard
import com.google.android.glass.widget.CardBuilder
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Shows what the assistant of the phone answers, and lets the wearer reply if it asks something.
 * The answer stays in the timeline as a card until it is closed.
 */
class AssistantCardController(private val service: HostService) {

    private var card: LiveCard? = null

    init {
        onClosed = ::remove
    }

    fun onAnswer(data: AssistantAnswerData) {
        val text = data.text ?: return
        Log.i(TAG, "Answer, ${text.length} characters, last: ${data.last}, question: ${data.question}")
        val isNew = answer.value == null || !isShown
        answer.value = text
        showCard(text)
        if (isNew) service.startActivity(answerIntent())
        if (data.last && data.question) followUp(text)
    }

    /** It could go on forever if nobody is there: the assistant asks again if it hears nothing. */
    private fun followUp(text: String) {
        if (replies >= MAX_REPLIES || text == lastQuestion) return Log.i(TAG, "Not listening again").let {}
        replies++
        lastQuestion = text
        HeadsetAssistant.followUp(service)
    }

    private fun showCard(text: String) {
        val card = card ?: LiveCard(service, TAG).also {
            it.setAction(PendingIntent.getActivity(service, 0, answerIntent(), 0))
            card = it
        }
        card.setViews(
            CardBuilder(service.applicationContext, CardBuilder.Layout.TEXT)
                .setText(text).setFootnote(R.string.assistant_answer_title).remoteViews
        )
        // the whole answer is opened over it
        if (!card.isPublished) card.publish(LiveCard.PublishMode.SILENT)
    }

    private fun answerIntent() = Intent(service, AssistantAnswerActivity::class.java)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun remove() {
        card?.let { if (it.isPublished) it.unpublish() }
        card = null
        answer.value = null
    }

    companion object {
        private const val TAG = "Assistant"
        private const val MAX_REPLIES = 5

        private var replies = 0
        private var lastQuestion: String? = null

        /** null if there is none */
        val answer = MutableStateFlow<String?>(null)
        var isShown = false
        var onClosed: (() -> Unit)? = null

        /** The wearer is there. */
        fun onWearerSpoke() {
            replies = 0
            lastQuestion = null
        }
    }
}
