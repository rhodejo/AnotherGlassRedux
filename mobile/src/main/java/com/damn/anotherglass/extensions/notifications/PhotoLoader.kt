package com.damn.anotherglass.extensions.notifications

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Build
import androidx.core.graphics.createBitmap
import androidx.core.graphics.scale
import com.damn.anotherglass.shared.BinaryData
import com.damn.anotherglass.utility.toJpegBinaryData
import kotlin.math.max
import kotlin.math.roundToInt

/** Turns notification photos into small JPEGs: Glass has a 640x360 screen and a slow link. */
internal object PhotoLoader {

    private const val MAX_SIZE_PX = 640
    private const val JPEG_QUALITY = 75

    /** The system lets a notification listener read the uri while the notification is active. */
    fun fromUri(context: Context, uri: Uri): BinaryData? = decode(context, uri)?.let(::fromBitmap)

    fun fromIcon(context: Context, icon: Icon): BinaryData? {
        val drawable = icon.loadDrawable(context) ?: return null
        val (width, height) = drawable.intrinsicWidth to drawable.intrinsicHeight
        if (width <= 0 || height <= 0) return null
        val ratio = ratioFor(width, height)
        val bitmap = createBitmap(scaled(width, ratio), scaled(height, ratio))
        drawable.setBounds(0, 0, bitmap.width, bitmap.height)
        drawable.draw(android.graphics.Canvas(bitmap))
        return bitmap.toJpegBinaryData(JPEG_QUALITY)
    }

    fun fromBitmap(bitmap: Bitmap): BinaryData? {
        if (bitmap.isRecycled) return null
        val ratio = ratioFor(bitmap.width, bitmap.height)
        val small = if (ratio == 1f) bitmap
        else bitmap.scale(scaled(bitmap.width, ratio), scaled(bitmap.height, ratio))
        return small.toJpegBinaryData(JPEG_QUALITY)
    }

    private fun decode(context: Context, uri: Uri): Bitmap? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            // also applies photo rotation
            return ImageDecoder.decodeBitmap(
                ImageDecoder.createSource(context.contentResolver, uri)
            ) { decoder, info, _ ->
                val ratio = ratioFor(info.size.width, info.size.height)
                decoder.setTargetSize(scaled(info.size.width, ratio), scaled(info.size.height, ratio))
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
        }
        return context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
    }

    private fun ratioFor(width: Int, height: Int) =
        (MAX_SIZE_PX.toFloat() / max(width, height)).coerceAtMost(1f)

    private fun scaled(size: Int, ratio: Float) = (size * ratio).roundToInt().coerceAtLeast(1)
}
