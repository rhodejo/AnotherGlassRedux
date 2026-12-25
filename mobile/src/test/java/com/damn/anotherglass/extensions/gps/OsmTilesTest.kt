package com.damn.anotherglass.extensions.gps

import org.junit.Assert.assertEquals
import org.junit.Test

class OsmTilesTest {

    @Test
    fun convertsCoordinatesToMapPixels() {
        val world = 65536 * 256.0
        assertEquals(world / 2, OsmTiles.worldX(0.0, 16), 0.1)
        assertEquals(world / 2, OsmTiles.worldY(0.0, 16), 0.1)
        assertEquals(0.0, OsmTiles.worldX(-180.0, 16), 0.1)
        // Eiffel Tower, calculated separately
        assertEquals(8495539.5, OsmTiles.worldX(2.2945, 16), 0.1)
        assertEquals(5771711.3, OsmTiles.worldY(48.8584, 16), 0.1)
        assertEquals(8495539.5 * 2, OsmTiles.worldX(2.2945, 17), 0.2)
    }
}
