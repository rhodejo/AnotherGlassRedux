package com.damn.anotherglass.glass.host.timer

import android.app.Activity
import android.view.Menu
import android.view.MenuItem
import com.damn.anotherglass.glass.host.R

/** Opened with a tap on the card of the timer. */
class TimerMenuActivity : Activity() {

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        openOptionsMenu()
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.timer, menu)
        if (TimerState(this).isPaused) menu.findItem(R.id.timer_pause)
            .setTitle(R.string.timer_resume)
            .setIcon(R.drawable.ic_play)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            R.id.timer_pause -> TimerService.pause(this)
            R.id.timer_add -> TimerService.addMinute(this)
            R.id.timer_cancel -> TimerService.cancel(this)
            else -> return super.onOptionsItemSelected(item)
        }
        return true
    }

    override fun onOptionsMenuClosed(menu: Menu?) {
        super.onOptionsMenuClosed(menu)
        finish()
    }
}
