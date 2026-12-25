package com.damn.anotherglass.glass.host.timer

import android.app.AlarmManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.util.Log
import android.widget.RemoteViews
import com.damn.anotherglass.glass.host.R
import com.damn.anotherglass.glass.host.voice.StatusOverlay
import com.damn.anotherglass.shared.timer.TimerData
import com.google.android.glass.timeline.LiveCard

/** Counts down on a card. The end comes from an alarm, it also works while Glass sleeps. */
class TimerService : Service() {

    private val handler = Handler(Looper.getMainLooper())
    private lateinit var state: TimerState
    private lateinit var alarm: PendingIntent
    private var card: LiveCard? = null

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = update()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        state = TimerState(this)
        alarm = PendingIntent.getBroadcast(this, 0, Intent(this, TimerReceiver::class.java), 0)
        registerReceiver(screenReceiver, IntentFilter(Intent.ACTION_SCREEN_ON))
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        Log.i(TAG, "${intent?.action ?: "Restarted"}, active: ${state.isActive}")
        when (intent?.action) {
            ACTION_START -> state.start(intent.getLongExtra(EXTRA_DURATION, 0))
            ACTION_PAUSE -> if (state.isPaused) state.resume() else state.pause()
            ACTION_ADD -> state.add(MINUTE_MS)
            ACTION_CANCEL -> state.clear()
        }
        val alarms = getSystemService(ALARM_SERVICE) as AlarmManager
        if (!state.isActive) {
            alarms.cancel(alarm)
            stopSelf()
            return START_NOT_STICKY
        }
        if (state.isPaused) alarms.cancel(alarm)
        else alarms.setExact(AlarmManager.ELAPSED_REALTIME_WAKEUP, state.endsAt, alarm)

        val isNew = card == null
        update()
        // the wearer has just started it
        if (!isNew && intent?.action == ACTION_START) card?.navigate()
        return START_STICKY
    }

    private fun update() {
        handler.removeCallbacksAndMessages(null)
        if (!state.isActive) return
        val left = state.leftMs
        val views = RemoteViews(packageName, R.layout.layout_timer_card)
        views.setTextViewText(R.id.timer_left, TimerState.format(left))
        views.setTextViewText(R.id.timer_status, 
            if (state.isPaused) getString(R.string.timer_paused)
            else getString(R.string.timer_of, TimerState.format(state.durationMs)))
        views.setProgressBar(R.id.timer_progress, 1000, (left * 1000 / state.durationMs).toInt(), false)
        val card = card ?: LiveCard(this, TAG).also {
            it.setAction(PendingIntent.getActivity(this, 0, Intent(this, TimerMenuActivity::class.java), 0))
            card = it
        }
        card.setViews(views)
        if (!card.isPublished) card.publish(LiveCard.PublishMode.REVEAL)

        @Suppress("DEPRECATION")
        val isVisible = (getSystemService(POWER_SERVICE) as PowerManager).isScreenOn
        // right after the seconds change
        if (!state.isPaused && isVisible && left > 0) handler.postDelayed(::update, (left - 1) % 1000 + 1)
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        unregisterReceiver(screenReceiver)
        card?.let { if (it.isPublished) it.unpublish() }
        card = null
        super.onDestroy()
    }

    companion object {
        private const val TAG = "Timer"
        private const val MINUTE_MS = 60_000L

        private const val ACTION_START = "start"
        private const val ACTION_PAUSE = "pause"
        private const val ACTION_ADD = "add"
        private const val ACTION_CANCEL = "cancel"
        private const val EXTRA_DURATION = "duration"

        fun start(context: Context, durationMs: Long) {
            if (durationMs <= 0) return
            context.startService(intent(context, ACTION_START).putExtra(EXTRA_DURATION, durationMs))
        }

        /** Or continues */
        fun pause(context: Context) = send(context, ACTION_PAUSE)
        fun addMinute(context: Context) = send(context, ACTION_ADD)
        fun cancel(context: Context) = send(context, ACTION_CANCEL)

        /** Asked for by voice on the phone. */
        @JvmStatic
        fun handle(context: Context, data: TimerData) {
            when (data.action) {
                TimerData.Action.Start -> start(context, data.durationMs)
                TimerData.Action.Cancel ->
                    if (TimerState(context).isActive) cancel(context)
                    else StatusOverlay.flash(context, R.string.timer_none)
                TimerData.Action.Pick -> context.startActivity(
                    Intent(context, TimerPickerActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
                null -> Unit // a newer version of the phone app
            }
        }

        private fun intent(context: Context, action: String) =
            Intent(context, TimerService::class.java).setAction(action)

        private fun send(context: Context, action: String) {
            context.startService(intent(context, action))
        }
    }
}
