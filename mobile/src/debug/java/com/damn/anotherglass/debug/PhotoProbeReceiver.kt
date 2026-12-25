package com.damn.anotherglass.debug

import android.annotation.SuppressLint
import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.net.Uri
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.Person
import androidx.core.content.FileProvider
import androidx.core.graphics.createBitmap
import com.damn.anotherglass.R
import java.io.File
import kotlin.random.Random

/**
 * Debug builds only: posts a message the way Signal does, first the text and then, with
 * "--ez photo true", an update with the photo attached by uri. "--ez group true" adds a summary.
 * See src/debug manifest.
 */
class PhotoProbeReceiver : BroadcastReceiver() {

    @SuppressLint("MissingPermission")
    override fun onReceive(context: Context, intent: Intent) {
        val manager = NotificationManagerCompat.from(context)
        manager.createNotificationChannel(
            NotificationChannelCompat.Builder(CHANNEL, NotificationManager.IMPORTANCE_LOW)
                .setName("Debug messages").build()
        )
        val sender = Person.Builder().setName("Photo Test").build()
        val message = NotificationCompat.MessagingStyle.Message(
            "Here is the photo", System.currentTimeMillis(), sender
        )
        if (intent.getBooleanExtra("photo", false)) message.setData("image/jpeg", testPhoto(context))
        val group = if (intent.getBooleanExtra("group", false)) "debug_group" else null
        if (group != null) manager.notify(
            TAG, ID - 1, NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_launcher_foreground)
                .setContentTitle("Debug summary").setGroup(group).setGroupSummary(true)
                .build()
        )
        manager.notify(
            TAG, ID, NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_launcher_foreground)
                .setGroup(group)
                .setStyle(NotificationCompat.MessagingStyle(sender).addMessage(message))
                .build()
        )
    }

    private fun testPhoto(context: Context): Uri {
        val file = File(context.cacheDir, "debug/photo_detailed.jpg")
        if (!file.exists()) {
            file.parentFile?.mkdirs()
            val bitmap = createBitmap(4000, 3000)
            Canvas(bitmap).apply {
                drawPaint(Paint().apply {
                    shader = LinearGradient(
                        0f, 0f, 4000f, 3000f,
                        intArrayOf(Color.RED, Color.YELLOW, Color.GREEN, Color.BLUE), null,
                        Shader.TileMode.CLAMP
                    )
                })
                // fine detail, to get a worst case JPEG size after scaling
                val random = Random(1)
                val paint = Paint()
                for (x in 0 until 4000 step 12) for (y in 0 until 3000 step 12) {
                    paint.color = Color.argb(150, random.nextInt(256), random.nextInt(256), random.nextInt(256))
                    drawRect(x.toFloat(), y.toFloat(), x + 12f, y + 12f, paint)
                }
                drawText("PHOTO 4000x3000", 300f, 1650f, Paint().apply {
                    color = Color.WHITE
                    textSize = 420f
                })
            }
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        }
        return FileProvider.getUriForFile(context, "com.damn.anotherglass.debug.files", file)
    }

    companion object {
        private const val CHANNEL = "debug_messages"
        private const val TAG = "debug"
        private const val ID = -4242 // negative on purpose, some apps use such ids
    }
}
