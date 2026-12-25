package com.damn.anotherglass.glass.host.timer

import android.content.Context
import android.os.SystemClock

/**
 * The timer, there is one at most. It is saved: Glass can stop this app at any moment, and the
 * alarm has to know what it is for. The clock counts since Glass has started, so nothing is left
 * of the timer after a restart.
 */
class TimerState(context: Context) {

    private val preferences = context.applicationContext.getSharedPreferences("timer", Context.MODE_PRIVATE)

    /** 0 if there is no timer */
    val durationMs: Long get() = preferences.getLong(DURATION, 0)

    /** On the clock of [SystemClock.elapsedRealtime], 0 if it is paused */
    val endsAt: Long get() = preferences.getLong(ENDS_AT, 0)

    val isActive: Boolean get() = durationMs > 0
    val isPaused: Boolean get() = isActive && endsAt == 0L

    val leftMs: Long
        get() = if (isPaused) preferences.getLong(LEFT, 0)
        else (endsAt - SystemClock.elapsedRealtime()).coerceAtLeast(0)

    fun start(durationMs: Long) = save(durationMs, SystemClock.elapsedRealtime() + durationMs, 0)

    fun pause() {
        if (isActive && !isPaused) save(durationMs, 0, leftMs)
    }

    fun resume() {
        if (isPaused) save(durationMs, SystemClock.elapsedRealtime() + leftMs, 0)
    }

    fun add(ms: Long) {
        if (!isActive) return
        if (isPaused) save(durationMs + ms, 0, leftMs + ms)
        else save(durationMs + ms, endsAt + ms, 0)
    }

    fun clear() {
        preferences.edit().clear().apply()
    }

    private fun save(durationMs: Long, endsAt: Long, leftMs: Long) = preferences.edit()
        .putLong(DURATION, durationMs).putLong(ENDS_AT, endsAt).putLong(LEFT, leftMs).apply()

    companion object {
        private const val DURATION = "duration"
        private const val ENDS_AT = "ends_at"
        private const val LEFT = "left"

        /** "4:05" or "1:04:05", 0 only when it is over. */
        fun format(ms: Long): String {
            val seconds = (ms + 999) / 1000
            val minutes = seconds / 60 % 60
            return if (seconds < 3600) String.format("%d:%02d", minutes, seconds % 60)
            else String.format("%d:%02d:%02d", seconds / 3600, minutes, seconds % 60)
        }
    }
}
