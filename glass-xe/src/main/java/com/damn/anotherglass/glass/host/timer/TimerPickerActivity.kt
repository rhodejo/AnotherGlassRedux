package com.damn.anotherglass.glass.host.timer

import android.app.Activity
import android.media.AudioManager
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import com.damn.anotherglass.glass.host.R
import com.google.android.glass.media.Sounds
import com.google.android.glass.widget.CardBuilder
import com.google.android.glass.widget.CardScrollAdapter
import com.google.android.glass.widget.CardScrollView

/** Opened with "ok glass, start a timer". Swipe to choose how long, tap to start. */
class TimerPickerActivity : Activity() {

    private lateinit var scroller: CardScrollView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        scroller = CardScrollView(this)
        scroller.adapter = object : CardScrollAdapter() {
            override fun getCount() = MINUTES.size
            override fun getItem(position: Int): Any = MINUTES[position]
            override fun getPosition(item: Any?): Int = MINUTES.indexOf(item) // -1 is INVALID_POSITION
            override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
                val minutes = MINUTES[position]
                return CardBuilder(this@TimerPickerActivity, CardBuilder.Layout.MENU)
                    .setText(resources.getQuantityString(R.plurals.timer_minutes, minutes, minutes))
                    .setIcon(R.drawable.ic_timer_large)
                    .setFootnote(R.string.timer_tap_to_start)
                    .getView(convertView, parent)
            }
        }
        scroller.onItemClickListener = AdapterView.OnItemClickListener { _, _, position, _ ->
            (getSystemService(AUDIO_SERVICE) as? AudioManager)?.playSoundEffect(Sounds.SUCCESS)
            TimerService.start(this, MINUTES[position] * 60_000L)
            finish()
        }
        setContentView(scroller)
    }

    override fun onResume() {
        super.onResume()
        scroller.activate()
        scroller.setSelection(MINUTES.indexOf(DEFAULT_MINUTES))
    }

    override fun onPause() {
        scroller.deactivate()
        super.onPause()
    }

    private companion object {
        val MINUTES = listOf(1, 2, 3, 5, 10, 15, 20, 30, 45, 60)
        const val DEFAULT_MINUTES = 5
    }
}
