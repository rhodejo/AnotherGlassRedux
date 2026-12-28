package com.damn.anotherglass.glass.host.translate

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import kotlin.random.Random

class MotionTrackerTest {

    /** Dark blocks on a bright background, as letters on a sign. The camera looks at a part of it. */
    private class Scene(seed: Int) {
        private val pixels = ByteArray(WIDTH * HEIGHT) { 200.toByte() }

        init {
            val random = Random(seed)
            repeat(60) {
                val left = random.nextInt(WIDTH - 200)
                val top = random.nextInt(HEIGHT - 80)
                for (y in top until top + 20 + random.nextInt(60))
                    pixels.fill(40, y * WIDTH + left, y * WIDTH + left + 30 + random.nextInt(170))
            }
        }

        fun look(x: Int, y: Int, brightness: Int = 0): MotionTracker.Profile {
            val view = ByteArray(1024 * 576 * 3 / 2) // with colors, as from the camera
            for (row in 0 until 576) for (column in 0 until 1024)
                view[row * 1024 + column] =
                    ((pixels[(y + row) * WIDTH + x + column].toInt() and 0xFF) + brightness).toByte()
            return MotionTracker.profile(view, 1024, 576)
        }

        private companion object {
            const val WIDTH = 2000
            const val HEIGHT = 1200
        }
    }

    private val scene = Scene(1)

    @Test
    fun `follows the picture`() {
        val start = scene.look(300, 200)
        // the text goes left when the head turns right
        for ((x, y) in listOf(0 to 0, 64 to 0, -128 to 40, 16 to -64)) {
            val shift = MotionTracker.shift(start, scene.look(300 + x, 200 + y))
            assertNotNull("$x, $y", shift)
            assertEquals(-x / 1024f, shift!!.x, 0.01f)
            assertEquals(-y / 576f, shift.y, 0.015f)
        }
    }

    @Test
    fun `exposure does not matter`() {
        val shift = MotionTracker.shift(scene.look(300, 200), scene.look(364, 200, 30))!!
        assertEquals(-64 / 1024f, shift.x, 0.01f)
        assertEquals(0f, shift.y, 0.01f)
    }

    @Test
    fun `notices another picture`() {
        assertNull(MotionTracker.shift(scene.look(300, 200), Scene(2).look(300, 200)))
    }

    @Test
    fun `a blank wall does not move`() {
        val wall = MotionTracker.profile(ByteArray(1024 * 576 * 3 / 2) { 120 }, 1024, 576)
        val shift = MotionTracker.shift(wall, wall)!!
        assertEquals(0f, shift.x, 0f)
        assertEquals(0f, shift.y, 0f)
    }
}
