package com.damn.anotherglass.extensions.voice

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.WindowManager
import com.damn.anotherglass.logging.ALog
import com.damn.xray.core.Logger

/**
 * Opens another app on a locked phone. Android doesn't start apps while the screen is off, and
 * Maps doesn't start a route behind the lock screen, so this turns the screen on and asks to
 * unlock. If the phone trusts Glass (Extend Unlock), it unlocks without asking for anything.
 */
class WakeUpActivity : Activity() {

    private val handler = Handler(Looper.getMainLooper())
    private var isStarted = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                        WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON or
                        WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD
            )
        }
    }

    override fun onResume() {
        super.onResume()
        if (isStarted) return
        isStarted = true
        handler.postDelayed(::unlock, SCREEN_ON_DELAY_MS)
    }

    private fun unlock() {
        val keyguard = getSystemService(KeyguardManager::class.java)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || !keyguard.isKeyguardLocked)
            return openTarget()
        keyguard.requestDismissKeyguard(this, object : KeyguardManager.KeyguardDismissCallback() {
            override fun onDismissSucceeded() = openTarget()

            // it is then the first thing to be seen after unlocking
            override fun onDismissCancelled() = openTarget()
            override fun onDismissError() = openTarget()
        })
    }

    private fun openTarget() {
        if (isFinishing) return
        log.i(TAG, "Opening the app")
        try {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra<Intent>(EXTRA_TARGET)?.let(::startActivity)
        } catch (e: Exception) {
            log.e(TAG, "Can't open the app", e)
        }
        finish()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    companion object {
        private const val TAG = "WakeUpActivity"
        private const val EXTRA_TARGET = "target"
        private const val SCREEN_ON_DELAY_MS = 300L
        private val log = ALog(Logger.get(TAG))

        fun open(context: Context, target: Intent) = context.startActivity(
            Intent(context, WakeUpActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_MULTIPLE_TASK)
                .putExtra(EXTRA_TARGET, target)
        )
    }
}
