package com.damn.anotherglass.glass.host.translate

import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.util.TypedValue
import android.view.View
import android.widget.TextView
import com.damn.anotherglass.glass.host.R
import com.damn.anotherglass.shared.translate.TranslatedBlock

/** One text in large letters, with the original below it. */
internal class ReaderView(private val view: View) {

    private val text: TextView = view.findViewById(R.id.translate_text)
    private val original: TextView = view.findViewById(R.id.translate_original)
    private val count: TextView = view.findViewById(R.id.translate_count)

    var position = 0
        private set

    fun show(blocks: List<TranslatedBlock>, position: Int) {
        this.position = position
        val block = blocks[position]
        val translated = block.text.orEmpty()
        val size = SIZES.firstOrNull { fits(translated, it, ROOM_WITH_ORIGINAL) }
        text.setTextSize(
            TypedValue.COMPLEX_UNIT_PX, size ?: SIZES.firstOrNull { fits(translated, it, ROOM) } ?: SIZES.last()
        )
        text.text = translated
        original.text = block.original
        original.visibility = if (size != null) View.VISIBLE else View.GONE
        count.text = view.context.getString(R.string.translate_count, position + 1, blocks.size)
        view.visibility = View.VISIBLE
    }

    @Suppress("DEPRECATION") // the replacement is newer than Glass
    private fun fits(value: String, size: Float, room: Int): Boolean {
        val paint = TextPaint(text.paint).apply { textSize = size }
        return StaticLayout(value, paint, WIDTH, Layout.Alignment.ALIGN_NORMAL, 1.1f, 0f, false).height <= room
    }

    fun hide() {
        view.visibility = View.GONE
    }

    // in pixels, the screen is always 640x360 and has a margin of 40
    private companion object {
        val SIZES = floatArrayOf(48f, 42f, 36f, 32f, 28f, 24f)
        const val WIDTH = 560
        const val ROOM = 236
        const val ROOM_WITH_ORIGINAL = 160
    }
}
