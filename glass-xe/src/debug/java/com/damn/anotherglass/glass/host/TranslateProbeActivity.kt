package com.damn.anotherglass.glass.host

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.Bundle
import android.view.View
import android.view.WindowManager
import android.widget.ImageView
import android.widget.TextView
import com.damn.anotherglass.glass.host.translate.ReaderView
import com.damn.anotherglass.glass.host.translate.TranslationView
import com.damn.anotherglass.shared.translate.TranslatedBlock

/** Debug builds only: a translation over a made-up picture, without the camera and a phone. */
class TranslateProbeActivity : Activity() {

    private val menu = listOf(
        block(.15f, .15f, .39f, .23f, 1, "Menú del día", "Day menu"),
        block(.14f, .31f, .54f, .37f, 1, "Sopa de pescado con arroz", "Fish soup with rice"),
        block(.13f, .46f, .57f, .51f, 1, "Pollo asado con patatas fritas", "Grilled chicken with chips"),
        block(.12f, .59f, .51f, .64f, 1, "Tarta de manzana casera", "Homemade Apple Pie")
    )
    private val sign = listOf(
        block(.16f, .19f, .9f, .28f, 1, "SORTIE DE SECOURS", "EMERGENCY EXIT"),
        block(.16f, .47f, .64f, .64f, 2, "Ne pas ouvrir cette porte sauf en cas d'urgence.",
            "Do not open this door except in case of emergency.")
    )

    private val long = block(0f, 0f, 1f, 1f, 5, "Mentions légales",
        "Guests are kindly asked to leave their keys at the reception. Breakfast is served from 7 to " +
                "10 in the morning in the large hall on the ground floor. The pool is closed at night, and " +
                "children need to be accompanied by an adult at all times. Please keep quiet after 10 PM.")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        // as on Glass, if this runs on a phone
        actionBar?.hide()
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_FULLSCREEN or
                View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
        setContentView(R.layout.activity_translate)
        val screen = intent.getStringExtra("screen").orEmpty()
        val blocks = if ("menu" in screen) menu else sign
        findViewById<View>(R.id.translate_camera).visibility = View.GONE
        findViewById<ImageView>(R.id.translate_picture).apply {
            setImageBitmap(draw(blocks))
            visibility = View.VISIBLE
        }
        findViewById<TranslationView>(R.id.translate_texts).apply {
            if ("original" !in screen) this.blocks = blocks
            if ("moved" in screen) moveTo(-0.1f, 0.05f)
        }
        findViewById<TextView>(R.id.translate_status).text = getString(R.string.translate_from_still, "French")
        if ("read" in screen) ReaderView(findViewById(R.id.translate_reader))
            .show(if ("long" in screen) listOf(long) else blocks, if ("long" in screen) 0 else 1)
    }

    private fun draw(blocks: List<TranslatedBlock>): Bitmap {
        val bitmap = Bitmap.createBitmap(640, 360, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.rgb(120, 130, 140))
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.color = Color.rgb(235, 230, 215)
        canvas.drawRect(45f, 30f, 595f, 330f, paint)
        paint.color = Color.rgb(30, 30, 40)
        for (block in blocks) {
            paint.textSize = 40f
            paint.textSize = 40f * (block.right - block.left) * 640 / paint.measureText(block.original) * block.lines
            canvas.drawText(block.original, block.left * 640, block.bottom * 360, paint)
        }
        return bitmap
    }

    private fun block(
        left: Float, top: Float, right: Float, bottom: Float, lines: Int, original: String, text: String
    ) = TranslatedBlock().also {
        it.left = left
        it.top = top
        it.right = right
        it.bottom = bottom
        it.lines = lines
        it.original = original
        it.text = text
    }
}
