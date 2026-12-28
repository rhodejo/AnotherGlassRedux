package com.damn.anotherglass.glass.host

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.SystemClock
import android.util.Log
import com.damn.anotherglass.glass.host.translate.Frame
import com.damn.anotherglass.glass.host.translate.MotionTracker
import com.damn.anotherglass.glass.host.translate.TranslateActivity
import com.damn.anotherglass.glass.host.voice.VoiceLink
import com.damn.anotherglass.shared.rpc.RPCMessage
import com.damn.anotherglass.shared.translate.TranslateAPI
import com.damn.anotherglass.shared.translate.TranslateFrameData
import com.damn.anotherglass.shared.translate.TranslationData
import java.util.Random
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/** Debug builds only: times translations of a made-up sign over the real connection, without the camera. */
internal object TranslateSpeedProbe {
    private const val TAG = "TranslateSpeed"
    private const val WIDTH = 1024
    private const val HEIGHT = 576
    private const val COUNT = 12

    fun start() {
        val sender = VoiceLink.sender ?: return Unit.also { Log.e(TAG, "Not connected") }
        if (TranslateActivity.listener != null) return Unit.also { Log.e(TAG, "The wearer is translating") }
        val answers = LinkedBlockingQueue<TranslationData>()
        TranslateActivity.listener = { if (it.id != 0) answers.add(it) }
        thread {
            sender.send(RPCMessage(TranslateAPI.ID, TranslateFrameData(0, null, false)))
            val picture = draw()
            for (round in 1..3) { // what every frame of the camera takes
                val started = SystemClock.elapsedRealtime()
                val profiles = List(20) { MotionTracker.profile(picture, WIDTH, HEIGHT) }
                val profiled = SystemClock.elapsedRealtime()
                profiles.forEach { MotionTracker.shift(profiles[0], it) }
                Log.i(TAG, "Profile ${(profiled - started) / 20f} ms, shift ${(SystemClock.elapsedRealtime() - profiled) / 20f} ms")
            }
            for (i in 1..COUNT) {
                val started = SystemClock.elapsedRealtime()
                val jpeg = Frame(picture.copyOf(), WIDTH, HEIGHT).toGray().toJpeg(TranslateActivity.QUALITY_LIVE)
                val encoded = SystemClock.elapsedRealtime()
                sender.send(RPCMessage(TranslateAPI.ID, TranslateFrameData(-i, jpeg, false)))
                val answer = answers.poll(12, TimeUnit.SECONDS)
                Log.i(TAG, "#$i ${answer?.state} encode ${encoded - started} ms, ${jpeg.size} bytes, " +
                        "answer after ${SystemClock.elapsedRealtime() - encoded} ms")
                if (answer == null) break
                Thread.sleep(150L + 37 * i) // not in step with anything else
            }
            TranslateActivity.listener = null
            Log.i(TAG, "Done")
        }
    }

    /** With some noise, as from the camera: it takes as much space as a real picture. */
    private fun draw(): ByteArray {
        val bitmap = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        Canvas(bitmap).apply {
            drawColor(Color.rgb(120, 120, 120))
            paint.color = Color.rgb(230, 230, 230)
            drawRect(80f, 48f, 944f, 528f, paint)
            paint.color = Color.rgb(30, 30, 30)
            listOf("Menú del día", "Sopa de pescado con arroz", "Pollo asado con patatas fritas", "Tarta de manzana casera")
                .forEachIndexed { i, text ->
                    paint.textSize = if (i == 0) 58f else 42f
                    drawText(text, 128f, 136f + i * 108, paint)
                }
        }
        val pixels = IntArray(WIDTH * HEIGHT)
        bitmap.getPixels(pixels, 0, WIDTH, 0, 0, WIDTH, HEIGHT)
        val random = Random(1)
        return ByteArray(WIDTH * HEIGHT * 3 / 2) {
            if (it < pixels.size) ((pixels[it] and 0xFF) + random.nextInt(17) - 8).toByte() else 128.toByte()
        }
    }
}
