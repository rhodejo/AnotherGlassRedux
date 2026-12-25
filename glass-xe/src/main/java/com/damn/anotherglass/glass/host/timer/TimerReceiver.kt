package com.damn.anotherglass.glass.host.timer

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import android.util.Log

/** The time is up. */
class TimerReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val state = TimerState(context)
        if (!state.isActive || state.isPaused || state.leftMs > TOLERANCE_MS)
            return Log.w(TAG, "Not the time yet").let {} // it was changed meanwhile
        Log.i(TAG, "Time is up")
        // Glass falls asleep again before the activity can turn the screen on
        @Suppress("DEPRECATION")
        (context.getSystemService(Context.POWER_SERVICE) as PowerManager).newWakeLock(
            PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP, "AnotherGlass:timer"
        ).acquire(WAKE_MS)
        context.startActivity(
            Intent(context, TimerDoneActivity::class.java)
                .putExtra(TimerDoneActivity.EXTRA_DURATION, state.durationMs)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        )
        TimerService.cancel(context)
    }

    private companion object {
        const val TAG = "Timer"
        const val TOLERANCE_MS = 500L
        const val WAKE_MS = 10_000L
    }
}
