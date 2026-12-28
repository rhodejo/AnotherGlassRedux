package com.damn.anotherglass.glass.host.translate

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.util.AttributeSet
import android.view.View
import com.damn.anotherglass.shared.translate.TranslatedBlock

/** Draws translations over the original texts, on top of the picture of the camera. */
internal class TranslationView @JvmOverloads constructor(
    context: Context, attributes: AttributeSet? = null
) : View(context, attributes) {

    private class Label(val box: RectF, val text: StaticLayout)

    private val background = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF000000.toInt() }
    private var labels: List<Label> = emptyList()
    private var shiftX = 0f
    private var shiftY = 0f

    var blocks: List<TranslatedBlock> = emptyList()
        set(value) {
            field = value
            arrange()
        }

    val isEmpty get() = blocks.isEmpty()

    /** How far the picture has moved since then, in parts of it. */
    fun moveTo(x: Float, y: Float) {
        if (x == shiftX && y == shiftY) return
        shiftX = x
        shiftY = y
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) = arrange()

    private fun arrange() {
        val placed = ArrayList<Label>()
        if (width > 0) for (block in blocks.sortedBy { it.top }) placed += place(block, placed)
        labels = placed
        invalidate()
    }

    /** As large as the original if possible, but always large enough to read. */
    private fun place(block: TranslatedBlock, others: List<Label>): Label {
        val left = block.left * width
        val top = block.top * height
        val original = RectF(left, top, block.right * width, block.bottom * height)
        val lineHeight = original.height() / block.lines.coerceAtLeast(1)

        var size = (lineHeight * 0.85f).coerceIn(MIN_TEXT, MAX_TEXT)
        var boxWidth = original.width().coerceAtLeast(MIN_WIDTH)
        var text = layout(block.text, size, boxWidth)
        while (text.height > original.height() * 1.1f && size > MIN_TEXT) {
            size = (size - 2).coerceAtLeast(MIN_TEXT)
            text = layout(block.text, size, boxWidth)
        }
        // there is more room to the right than between the lines
        val widest = (width - MARGIN * 2).coerceAtMost(boxWidth * 1.6f)
        while (text.height > original.height() * 1.1f && boxWidth < widest) {
            boxWidth = (boxWidth + 20).coerceAtMost(widest)
            text = layout(block.text, size, boxWidth)
        }

        val used = (0 until text.lineCount).maxOf { text.getLineWidth(it) }
        // nothing of the original sticks out
        val box = RectF(
            0f, 0f, maxOf(used, original.width()) + PADDING_X * 2, maxOf(text.height.toFloat(), original.height()) + PADDING_Y * 2
        )
        box.offsetTo(
            (left - PADDING_X).coerceIn(0f, (width - box.width()).coerceAtLeast(0f)),
            original.centerY() - box.height() / 2
        )
        if (box.top < 0) box.offset(0f, -box.top)
        others.forEach { // they are sorted, so nothing has to go up
            if (RectF.intersects(it.box, box)) box.offset(0f, it.box.bottom + GAP - box.top)
        }
        return Label(box, text)
    }

    @Suppress("DEPRECATION") // the replacement is newer than Glass
    private fun layout(text: String?, size: Float, width: Float): StaticLayout {
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFFFFFFF.toInt()
            textSize = size
            typeface = Typeface.SANS_SERIF
        }
        return StaticLayout(
            text.orEmpty(), paint, width.toInt().coerceAtLeast(1), Layout.Alignment.ALIGN_NORMAL, 1f, 0f, false
        )
    }

    override fun onDraw(canvas: Canvas) {
        canvas.save()
        canvas.translate(shiftX * width, shiftY * height)
        for (label in labels) {
            canvas.drawRoundRect(label.box, RADIUS, RADIUS, background)
            canvas.save()
            canvas.translate(label.box.left + PADDING_X, label.box.centerY() - label.text.height / 2f)
            label.text.draw(canvas)
            canvas.restore()
        }
        canvas.restore()
    }

    // in pixels, the screen is always 640x360
    private companion object {
        const val MIN_TEXT = 22f
        const val MAX_TEXT = 64f
        const val MIN_WIDTH = 120f
        const val MARGIN = 10f
        const val PADDING_X = 8f
        const val PADDING_Y = 4f
        const val GAP = 4f
        const val RADIUS = 6f
    }
}
