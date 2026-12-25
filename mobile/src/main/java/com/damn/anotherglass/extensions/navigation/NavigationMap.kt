package com.damn.anotherglass.extensions.navigation

import android.content.Context
import android.location.Location
import com.damn.anotherglass.extensions.gps.OsmTiles
import com.damn.anotherglass.logging.ALog
import com.damn.anotherglass.shared.BinaryData
import com.damn.xray.core.Logger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.yield
import kotlin.math.abs

/**
 * Follows the phone on a map during navigation. Draws with the tiles that are there, others are
 * loaded meanwhile: a slow network must not hold up the map.
 */
class NavigationMap(
    private val context: Context,
    /** null if the map is out of date */
    private val send: (BinaryData?) -> Unit
) {
    private val log = ALog(Logger.get(TAG))
    private val scope = CoroutineScope(Dispatchers.IO)
    private val locations = Channel<Location>(Channel.CONFLATED) // only the last one matters
    private val wanted = MutableStateFlow<List<OsmTiles.Tile>>(emptyList())

    fun start() {
        scope.launch { drawMaps() }
        scope.launch { wanted.collectLatest { loadTiles(it) } }
    }

    fun stop() = scope.cancel()

    fun onLocationChanged(location: Location) {
        locations.trySend(location)
    }

    private suspend fun drawMaps() {
        var shown: NavigationView? = null
        var shownAt: Location? = null
        var shownTiles = 0
        while (scope.isActive) {
            val location = withTimeoutOrNull(OUTDATED_MS) { locations.receive() }
            if (location == null) {
                // a parked phone doesn't need to report its position, a moving one is somewhere else
                if (shown != null && shownAt!!.speed >= MIN_MOVING_SPEED) {
                    send(null)
                    shown = null
                }
                continue
            }
            val view = NavigationView(
                location.latitude, location.longitude,
                bearing(location, shown?.bearing), zoom(location.speed, shown?.zoom)
            )
            val tiles = view.tiles()
            wanted.value = tiles
            val loadedTiles = tiles.count { OsmTiles.cached(it) != null }
            val last = shown
            if (last != null && last.zoom == view.zoom && loadedTiles <= shownTiles &&
                shownAt!!.distanceTo(location) < MIN_DISTANCE_M &&
                abs(turn(last.bearing, view.bearing)) < MIN_TURN
            ) continue

            val map = view.draw() ?: continue // the tiles are not there yet
            yield() // it could be stopped by now
            send(map)
            log.d(TAG, "Map sent, ${map.bytes.size} bytes, $loadedTiles of ${tiles.size} tiles")
            shown = view
            shownAt = location
            shownTiles = loadedTiles
            delay(FRAME_INTERVAL_MS)
        }
    }

    private suspend fun loadTiles(tiles: List<OsmTiles.Tile>) {
        for (tile in tiles) {
            while (OsmTiles.cached(tile) == null) {
                yield() // others could be needed by now
                try {
                    OsmTiles.load(context, tile)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) { // a missing map must never stop the whole service
                    log.w(TAG, "Can't load the map: $e")
                    delay(OFFLINE_RETRY_MS)
                }
            }
        }
    }

    companion object {
        private const val TAG = "NavigationMap"
        private const val FRAME_INTERVAL_MS = 1500L
        private const val OFFLINE_RETRY_MS = 5000L
        private const val OUTDATED_MS = 20_000L
        private const val MIN_DISTANCE_M = 4f
        private const val MIN_TURN = 5f

        private const val MIN_MOVING_SPEED = 1f // m/s, the direction is random when standing
        private const val ZOOM_NEAR = 17
        private const val ZOOM_FAR = 16
        private const val FAST = 20f // m/s
        private const val SLOW = 16f

        /** Shortest way from one bearing to another, in degrees. */
        internal fun turn(from: Float, to: Float): Float = (to - from + 540).mod(360f) - 180

        internal fun bearing(location: Location, last: Float?): Float =
            if (location.hasBearing() && (last == null || location.speed >= MIN_MOVING_SPEED)) location.bearing
            else last ?: 0f

        /** Shows more when driving fast. Between the two speeds it stays as it is. */
        internal fun zoom(speed: Float, last: Int?): Int = when {
            speed > FAST -> ZOOM_FAR
            speed < SLOW -> ZOOM_NEAR
            else -> last ?: ZOOM_NEAR
        }
    }
}
