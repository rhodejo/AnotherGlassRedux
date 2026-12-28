package com.damn.anotherglass.glass.host.translate

import kotlin.math.abs

/**
 * Finds how far the picture of the camera has moved, so that a translation can stay on its text
 * until the next one arrives. Compares the brightness of columns and rows, which is fast enough
 * for every frame on Glass.
 */
internal object MotionTracker {

    /** Average brightness of each column and row. Both without their mean, as the exposure changes. */
    class Profile(val columns: FloatArray, val rows: FloatArray)

    /** In parts of the picture. */
    class Shift(val x: Float, val y: Float)

    private const val COLUMNS = 160
    private const val ROWS = 90
    private const val MAX_SHIFT = 0.3f
    /** Compared to the contrast of the picture: more is a different picture */
    private const val MAX_DIFFERENCE = 0.6f
    /** There is nothing to follow on a blank wall */
    private const val MIN_CONTRAST = 1f

    /** [luma] is one byte per pixel. More data can follow, as in the frames of the camera. */
    fun profile(luma: ByteArray, width: Int, height: Int): Profile {
        val columns = IntArray(COLUMNS)
        val rows = IntArray(ROWS)
        // one sample for each, more take too long for every frame
        val step = (width shl 16) / COLUMNS // it doesn't have to be a whole number of pixels
        for (y in 0 until ROWS) {
            val line = (y * height + height / 2) / ROWS * width
            var i = step / 2
            var sum = 0
            for (x in 0 until COLUMNS) {
                val value = luma[line + (i shr 16)].toInt() and 0xFF
                columns[x] += value
                sum += value
                i += step
            }
            rows[y] = sum
        }
        return Profile(center(columns, ROWS), center(rows, COLUMNS))
    }

    private fun center(sums: IntArray, samples: Int): FloatArray {
        val mean = sums.sum().toFloat() / sums.size
        return FloatArray(sums.size) { (sums[it] - mean) / samples }
    }

    /** null if they have too little in common. */
    fun shift(from: Profile, to: Profile): Shift? {
        val x = shift(from.columns, to.columns) ?: return null
        val y = shift(from.rows, to.rows) ?: return null
        return Shift(x, y)
    }

    private fun shift(from: FloatArray, to: FloatArray): Float? {
        val contrast = from.sumOf { abs(it).toDouble() }.toFloat() / from.size
        if (contrast < MIN_CONTRAST) return 0f
        var best = Float.MAX_VALUE
        var bestShift = 0
        val limit = (from.size * MAX_SHIFT).toInt()
        for (shift in -limit..limit) {
            val difference = difference(from, to, shift)
            // the smallest move that explains it
            if (difference < best || difference == best && abs(shift) < abs(bestShift)) {
                best = difference
                bestShift = shift
            }
        }
        return if (best > contrast * MAX_DIFFERENCE) null else bestShift.toFloat() / from.size
    }

    private fun difference(from: FloatArray, to: FloatArray, shift: Int): Float {
        val first = maxOf(0, -shift)
        val end = minOf(from.size, from.size - shift)
        var sum = 0f
        for (i in first until end) sum += abs(from[i] - to[i + shift])
        return sum / (end - first)
    }
}
