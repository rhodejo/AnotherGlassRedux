package com.damn.anotherglass.glass.host.calendar

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import com.damn.anotherglass.glass.host.MessageView
import com.damn.anotherglass.glass.host.R
import com.damn.anotherglass.glass.host.voice.VoiceLink
import com.damn.anotherglass.shared.calendar.AgendaData
import com.damn.anotherglass.shared.calendar.AgendaEvent
import com.damn.anotherglass.shared.calendar.AgendaRequestData
import com.damn.anotherglass.shared.calendar.CalendarAPI
import com.damn.anotherglass.shared.rpc.RPCMessage
import com.google.android.glass.widget.CardScrollAdapter
import com.google.android.glass.widget.CardScrollView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/**
 * Opened from the menu of Glass, or by asking the phone. One card for every event, they
 * come from the phone each time. Swipe down to close.
 */
class AgendaActivity : Activity() {

    private val scope = CoroutineScope(Job() + Dispatchers.Main)
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var scroller: CardScrollView
    private var events: List<AgendaEvent> = emptyList()

    private val adapter = object : CardScrollAdapter() {
        override fun getCount() = events.size
        override fun getItem(position: Int): Any = events[position]
        override fun getPosition(item: Any?): Int = events.indexOf(item) // -1 is INVALID_POSITION

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val view = convertView ?: layoutInflater.inflate(R.layout.layout_agenda_card, parent, false)
            val event = events[position]
            view.findViewById<View>(R.id.agenda_color).setBackgroundColor(event.color or OPAQUE)
            view.findViewById<TextView>(R.id.agenda_day).text = event.day
            view.findViewById<TextView>(R.id.agenda_time).text = event.time
            view.findViewById<TextView>(R.id.agenda_title).text = event.title
            view.findViewById<TextView>(R.id.agenda_location).text = event.location.orEmpty()
            return view
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        scroller = CardScrollView(this)
        scroller.adapter = adapter
        if (intent.getBooleanExtra(EXTRA_IS_LOADED, false)) {
            // the phone has sent it together with the request to open
        } else {
            agenda.value = null
            val sender = VoiceLink.sender ?: return showMessage(R.string.voice_not_connected)
            showMessage(R.string.agenda_loading)
            sender.send(RPCMessage(CalendarAPI.ID, AgendaRequestData()))
            handler.postDelayed({ showMessage(R.string.agenda_no_answer) }, TIMEOUT_MS)
        }
        scope.launch { agenda.collect { if (it != null) show(it) } }
    }

    private fun show(agenda: AgendaData) {
        handler.removeCallbacksAndMessages(null)
        events = agenda.events.orEmpty()
        when {
            !agenda.enabled -> showMessage(R.string.agenda_disabled)
            events.isEmpty() -> showMessage(R.string.agenda_empty)
            else -> {
                adapter.notifyDataSetChanged()
                setContentView(scroller)
                scroller.activate()
                scroller.setSelection(0)
            }
        }
    }

    private fun showMessage(message: Int) =
        setContentView(MessageView(this, getString(message), R.drawable.ic_calendar_large).view)

    override fun onResume() {
        super.onResume()
        scroller.activate()
    }

    override fun onPause() {
        scroller.deactivate()
        super.onPause()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val TIMEOUT_MS = 10_000L
        private const val OPAQUE = 0xFF shl 24
        private const val EXTRA_IS_LOADED = "is_loaded"

        /** null until the phone answers */
        private val agenda = MutableStateFlow<AgendaData?>(null)

        @JvmStatic
        fun onAgenda(context: Context, data: AgendaData) {
            agenda.value = data
            if (data.open) context.startActivity(
                Intent(context, AgendaActivity::class.java)
                    .putExtra(EXTRA_IS_LOADED, true)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            )
        }
    }
}
