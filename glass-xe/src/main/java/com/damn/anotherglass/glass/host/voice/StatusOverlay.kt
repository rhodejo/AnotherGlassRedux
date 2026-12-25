package com.damn.anotherglass.glass.host.voice

import android.content.Context
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.WindowManager
import com.damn.anotherglass.glass.host.MessageView

/**
 * A message that covers the whole screen, including the cards that other apps bring up meanwhile.
 * It doesn't take any input. A small one leaves room for what is below it.
 */
class StatusOverlay(anyContext: Context) {

    private val context = anyContext.applicationContext
    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val handler = Handler(Looper.getMainLooper())
    private var message: MessageView? = null
    private var isSmall = false

    /** Stays for [durationMs], so nothing can leave it there forever. */
    fun show(text: CharSequence, durationMs: Long, small: Boolean = false, icon: Int = 0) {
        if (small != isSmall) hide()
        isSmall = small
        val message = message ?: create() ?: return
        message.textView.text = text
        if (!small) message.setIcon(icon)
        handler.removeCallbacksAndMessages(null)
        handler.postDelayed(::hide, durationMs)
    }

    fun hide() {
        handler.removeCallbacksAndMessages(null)
        message?.let { windowManager.removeView(it.view) }
        message = null
    }

    private fun create(): MessageView? {
        val message = MessageView(context, "")
        if (isSmall) {
            message.view.setPadding(40, 12, 40, 16)
            message.textView.setTextSize(TypedValue.COMPLEX_UNIT_PX, SMALL_TEXT)
        }
        @Suppress("DEPRECATION") // the replacement is newer than Glass
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            if (isSmall) WindowManager.LayoutParams.WRAP_CONTENT else WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_SYSTEM_ERROR,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_FULLSCREEN or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON,
            PixelFormat.OPAQUE
        ).apply { gravity = Gravity.BOTTOM }
        try {
            windowManager.addView(message.view, params)
        } catch (e: RuntimeException) {
            Log.e(TAG, "Can't show the message", e)
            return null
        }
        this.message = message
        return message
    }

    companion object {
        private const val TAG = "StatusOverlay"
        private const val SMALL_TEXT = 36f
        private const val FLASH_MS = 2500L

        /** Tells the wearer something and goes away, wherever they are. */
        @JvmStatic
        fun flash(context: Context, text: CharSequence) = StatusOverlay(context).show(text, FLASH_MS)

        @JvmStatic
        fun flash(context: Context, text: Int) = flash(context, context.getString(text))
    }
}
