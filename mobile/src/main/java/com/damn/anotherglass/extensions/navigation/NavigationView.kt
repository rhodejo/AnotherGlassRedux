package com.damn.anotherglass.extensions.navigation

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import androidx.core.graphics.createBitmap
import com.damn.anotherglass.extensions.gps.OsmTiles
import com.damn.anotherglass.extensions.gps.OsmTiles.Tile
import com.damn.anotherglass.shared.BinaryData
import com.damn.anotherglass.utility.toJpegBinaryData
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.hypot

/** What the map shows. The direction of travel is up. */
internal data class NavigationView(
    val latitude: Double,
    val longitude: Double,
    /** Degrees from north, clockwise */
    val bearing: Float,
    val zoom: Int
) {
    private val worldX = OsmTiles.worldX(longitude, zoom)
    private val worldY = OsmTiles.worldY(latitude, zoom)

    /** What can be seen in any direction, the closest first. */
    fun tiles(): List<Tile> = positions().map { (x, y) -> tile(x, y) }

    private fun tile(x: Int, y: Int) = Tile(zoom, x.mod(OsmTiles.count(zoom)), y)

    private fun positions(): List<Pair<Int, Int>> {
        val size = OsmTiles.SIZE
        fun range(center: Double) =
            floor((center - RADIUS) / size).toInt()..floor((center + RADIUS) / size).toInt()

        // from the position to the closest point of the tile
        fun distance(x: Int, y: Int): Double {
            val dx = (abs(worldX - (x + 0.5) * size) - size / 2).coerceAtLeast(0.0)
            val dy = (abs(worldY - (y + 0.5) * size) - size / 2).coerceAtLeast(0.0)
            return hypot(dx, dy)
        }
        return range(worldX).flatMap { x -> range(worldY).map { y -> x to y } }
            .filter { (x, y) -> y in 0 until OsmTiles.count(zoom) && distance(x, y) < RADIUS }
            .sortedBy { (x, y) -> distance(x, y) }
    }

    /** With the tiles that are loaded, null if there are none here. */
    fun draw(): BinaryData? {
        val positions = positions()
        val center = positions.firstOrNull() ?: return null
        if (OsmTiles.cached(tile(center.first, center.second)) == null) return null

        // drawing rotated tiles one by one would leave gaps between them
        val side = RADIUS * 2
        val square = createBitmap(side, side, Bitmap.Config.RGB_565)
        val squareCanvas = Canvas(square)
        squareCanvas.drawColor(BACKGROUND)
        for ((x, y) in positions) {
            val bitmap = OsmTiles.cached(tile(x, y)) ?: continue
            squareCanvas.drawBitmap(
                bitmap,
                Math.round(x * OsmTiles.SIZE.toDouble() - worldX + RADIUS).toFloat(),
                Math.round(y * OsmTiles.SIZE.toDouble() - worldY + RADIUS).toFloat(),
                null
            )
        }
        val result = createBitmap(WIDTH, HEIGHT, Bitmap.Config.RGB_565)
        val canvas = Canvas(result)
        canvas.save()
        canvas.translate(CENTER_X, CENTER_Y)
        canvas.rotate(-bearing)
        canvas.drawBitmap(square, -RADIUS.toFloat(), -RADIUS.toFloat(), Paint(Paint.FILTER_BITMAP_FLAG))
        canvas.restore()
        drawArrow(canvas)
        OsmTiles.drawAttribution(canvas)
        return result.toJpegBinaryData(JPEG_QUALITY)
    }

    private fun drawArrow(canvas: Canvas) {
        val path = Path().apply {
            moveTo(CENTER_X, CENTER_Y - 24)
            lineTo(CENTER_X + 19, CENTER_Y + 22)
            lineTo(CENTER_X, CENTER_Y + 12)
            lineTo(CENTER_X - 19, CENTER_Y + 22)
            close()
        }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeJoin = Paint.Join.ROUND }
        paint.color = Color.WHITE
        paint.style = Paint.Style.FILL_AND_STROKE
        paint.strokeWidth = 9f
        canvas.drawPath(path, paint)
        paint.color = Color.rgb(26, 115, 232)
        paint.style = Paint.Style.FILL
        canvas.drawPath(path, paint)
    }

    companion object {
        const val WIDTH = 640
        const val HEIGHT = 360
        const val CENTER_X = WIDTH / 2f
        const val CENTER_Y = 262f // the next turn is over the top, and what is ahead matters more

        /** To the farthest corner of the screen, so there is a map there in any direction. */
        const val RADIUS = 415

        private const val JPEG_QUALITY = 70
        private const val BACKGROUND = 0xFFE0DFDF.toInt()
    }
}
