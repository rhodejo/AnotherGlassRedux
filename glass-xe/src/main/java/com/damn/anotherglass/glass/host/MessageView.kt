package com.damn.anotherglass.glass.host

import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.widget.ImageView
import android.widget.TextView

/** A short message on an empty screen, with an icon above it and a hint below, 0 for none. */
class MessageView @JvmOverloads constructor(
    context: Context, text: CharSequence, icon: Int = 0, hint: Int = 0
) {
    val view: View = LayoutInflater.from(context).inflate(R.layout.layout_message, null)
    val textView: TextView = view.findViewById(R.id.message_text)
    private val iconView: ImageView = view.findViewById(R.id.message_icon)
    private val hintView: TextView = view.findViewById(R.id.message_hint)

    init {
        textView.text = text
        setIcon(icon)
        setHint(hint)
    }

    fun setIcon(icon: Int) {
        if (icon != 0) iconView.setImageResource(icon)
        iconView.visibility = if (icon != 0) View.VISIBLE else View.GONE
    }

    fun setHint(hint: Int) {
        if (hint != 0) hintView.setText(hint)
        hintView.visibility = if (hint != 0) View.VISIBLE else View.GONE
    }
}
