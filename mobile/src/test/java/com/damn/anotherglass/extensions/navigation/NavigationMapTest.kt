package com.damn.anotherglass.extensions.navigation

import com.damn.anotherglass.extensions.gps.OsmTiles
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

class NavigationMapTest {

    @Test
    fun turnsTheShortWay() {
        assertEquals(20f, NavigationMap.turn(350f, 10f), 0.01f)
        assertEquals(-20f, NavigationMap.turn(10f, 350f), 0.01f)
        assertEquals(90f, NavigationMap.turn(0f, 90f), 0.01f)
        assertEquals(0f, NavigationMap.turn(123f, 123f), 0.01f)
    }

    @Test
    fun zoomDoesNotFlicker() {
        assertEquals(17, NavigationMap.zoom(5f, null))
        assertEquals(16, NavigationMap.zoom(25f, 17))
        assertEquals(16, NavigationMap.zoom(18f, 16))
        assertEquals(17, NavigationMap.zoom(18f, 17))
        assertEquals(17, NavigationMap.zoom(10f, 16))
    }

    @Test
    fun tilesCoverTheScreenInAnyDirection() {
        val zoom = 17
        val x0 = OsmTiles.worldX(2.2945, zoom)
        val y0 = OsmTiles.worldY(48.8584, zoom)
        for (bearing in 0 until 360 step 15) {
            val tiles = NavigationView(48.8584, 2.2945, bearing.toFloat(), zoom).tiles()
            assertEquals(tiles.size, tiles.toSet().size)
            assertEquals(floor(x0 / 256).toInt() to floor(y0 / 256).toInt(), tiles[0].x to tiles[0].y)
            val angle = Math.toRadians(bearing.toDouble())
            for (sx in 0..640 step 32) for (sy in 0..360 step 30) {
                val dx = sx - NavigationView.CENTER_X.toDouble()
                val dy = sy - NavigationView.CENTER_Y.toDouble()
                val x = floor((x0 + dx * cos(angle) - dy * sin(angle)) / 256).toInt()
                val y = floor((y0 + dx * sin(angle) + dy * cos(angle)) / 256).toInt()
                assertTrue("$bearing $sx $sy", OsmTiles.Tile(zoom, x, y) in tiles)
            }
        }
    }
}
