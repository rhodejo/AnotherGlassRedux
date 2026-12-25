package com.damn.anotherglass.extensions.gps

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.http.HttpResponseCache
import android.util.LruCache
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.PI
import kotlin.math.asinh
import kotlin.math.tan

/**
 * OpenStreetMap tiles.
 * See https://operations.osmfoundation.org/policies/tiles/: identify the app, cache the tiles as
 * the server says, show the attribution.
 */
internal object OsmTiles {

    data class Tile(val zoom: Int, val x: Int, val y: Int)

    const val SIZE = 256 // pixels

    private const val USER_AGENT = "AnotherGlass/1.0 (Android; com.damn.anotherglass.phone)"
    private const val ATTRIBUTION = "\u00a9 OpenStreetMap contributors"
    private const val TIMEOUT_MS = 10_000
    private const val DISK_CACHE_BYTES = 20L * 1024 * 1024
    private const val MEMORY_CACHE_TILES = 48 // 128 KB each

    private val memory = LruCache<Tile, Bitmap>(MEMORY_CACHE_TILES)

    /** Tiles per side of the whole world. */
    fun count(zoom: Int) = 1 shl zoom

    /** Position on the map of the whole world, in pixels. */
    fun worldX(longitude: Double, zoom: Int) = (longitude + 180) / 360 * count(zoom) * SIZE

    fun worldY(latitude: Double, zoom: Int) =
        (1 - asinh(tan(Math.toRadians(latitude))) / PI) / 2 * count(zoom) * SIZE

    /** Only if it was loaded before. */
    fun cached(tile: Tile): Bitmap? = memory.get(tile)

    /** Downloads it if it is not cached yet. Blocking. */
    @Throws(IOException::class)
    fun load(context: Context, tile: Tile): Bitmap {
        cached(tile)?.let { return it }
        if (HttpResponseCache.getInstalled() == null)
            HttpResponseCache.install(File(context.cacheDir, "map_tiles"), DISK_CACHE_BYTES)
        val connection = URL("https://tile.openstreetmap.org/${tile.zoom}/${tile.x}/${tile.y}.png")
            .openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = TIMEOUT_MS
            connection.readTimeout = TIMEOUT_MS
            connection.setRequestProperty("User-Agent", USER_AGENT)
            if (connection.responseCode != HttpURLConnection.HTTP_OK)
                throw IOException("Map server: HTTP ${connection.responseCode}")
            val bytes = connection.inputStream.use { it.readBytes() }
            val options = BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.RGB_565 }
            val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
                ?: throw IOException("Map server: not an image")
            memory.put(tile, bitmap)
            return bitmap
        } finally {
            connection.disconnect()
        }
    }

    fun drawAttribution(canvas: Canvas) {
        val right = canvas.width.toFloat()
        val bottom = canvas.height.toFloat()
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 16f }
        val width = paint.measureText(ATTRIBUTION)
        paint.color = Color.argb(200, 255, 255, 255)
        canvas.drawRect(right - width - 12, bottom - 24, right, bottom, paint)
        paint.color = Color.DKGRAY
        canvas.drawText(ATTRIBUTION, right - width - 6, bottom - 7, paint)
    }
}
