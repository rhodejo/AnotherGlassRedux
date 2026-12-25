package com.damn.anotherglass.extensions.gps

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.core.graphics.createBitmap
import com.damn.anotherglass.extensions.gps.OsmTiles.Tile
import com.damn.anotherglass.shared.BinaryData
import com.damn.anotherglass.utility.toJpegBinaryData
import java.io.IOException
import kotlin.math.floor

/** Draws a map around a place for the Glass screen, north is up. */
object OsmMap {

    private const val WIDTH = 640
    private const val HEIGHT = 360
    private const val ZOOM = 16
    private const val JPEG_QUALITY = 80

    /** Downloads what is not cached yet. Blocking. */
    @Throws(IOException::class)
    fun draw(context: Context, latitude: Double, longitude: Double): BinaryData? {
        val left = floor(OsmTiles.worldX(longitude, ZOOM) - WIDTH / 2).toInt()
        val top = floor(OsmTiles.worldY(latitude, ZOOM) - HEIGHT / 2).toInt()
        val bitmap = createBitmap(WIDTH, HEIGHT, Bitmap.Config.RGB_565)
        val canvas = Canvas(bitmap)
        val size = OsmTiles.SIZE
        for (x in left.floorDiv(size)..(left + WIDTH - 1).floorDiv(size)) {
            for (y in top.floorDiv(size)..(top + HEIGHT - 1).floorDiv(size)) {
                if (y !in 0 until OsmTiles.count(ZOOM)) continue // beyond the poles
                val tile = OsmTiles.load(context, Tile(ZOOM, x.mod(OsmTiles.count(ZOOM)), y))
                canvas.drawBitmap(tile, (x * size - left).toFloat(), (y * size - top).toFloat(), null)
            }
        }
        drawMarker(canvas)
        OsmTiles.drawAttribution(canvas)
        return bitmap.toJpegBinaryData(JPEG_QUALITY)
    }

    private fun drawMarker(canvas: Canvas) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.color = Color.WHITE
        canvas.drawCircle(WIDTH / 2f, HEIGHT / 2f, 15f, paint)
        paint.color = Color.rgb(26, 115, 232)
        canvas.drawCircle(WIDTH / 2f, HEIGHT / 2f, 11f, paint)
    }
}
