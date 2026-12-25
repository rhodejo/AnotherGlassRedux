package com.damn.anotherglass.extensions

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.location.LocationRequest
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import com.damn.xray.core.Logger
import com.damn.anotherglass.R
import com.damn.anotherglass.core.GlassService
import com.damn.anotherglass.logging.ALog
import com.damn.anotherglass.extensions.gps.OsmMap
import com.damn.anotherglass.extensions.navigation.NavigationMap
import com.damn.anotherglass.shared.gps.GPSServiceAPI
import com.damn.anotherglass.shared.gps.MapImage
import com.damn.anotherglass.shared.navigation.NavigationAPI
import com.damn.anotherglass.shared.rpc.RPCMessage
import com.damn.anotherglass.utility.getService
import com.damn.anotherglass.utility.hasPermission
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

@SuppressLint("MissingPermission")
class GPSExtension(private val service: GlassService) : LocationListener {
    private val locationManager =
        service.getService<LocationManager>(Context.LOCATION_SERVICE)

    private val log = ALog(Logger.get(TAG))

    private var scope: CoroutineScope? = null // while started
    @Volatile
    private var mapCenter: Location? = null

    private var navigationMap: NavigationMap? = null // while navigating
    private var isNavigating = false

    fun start() {
        if(!hasGeoPermission(service)) {
            log.w(TAG, "Permission not granted, cannot start GPS")
            service.settings.isGPSEnabled = false
            Toast.makeText(service, R.string.msg_no_gps_permission, Toast.LENGTH_LONG).show()
            return
        }
        if (scope != null) return
        scope = CoroutineScope(Dispatchers.IO.limitedParallelism(1))
        requestUpdates()
        log.i(TAG, "GPS extension started")
    }

    /** Follows the phone closely, and sends the map for the navigation card instead. */
    fun setNavigating(isNavigating: Boolean) {
        if (this.isNavigating == isNavigating) return
        this.isNavigating = isNavigating
        if (scope != null) requestUpdates()
    }

    private fun requestUpdates() {
        locationManager.removeUpdates(this)
        navigationMap?.stop()
        navigationMap = if (!isNavigating) null else NavigationMap(service) {
            service.send(RPCMessage(NavigationAPI.ID, MapImage(it)))
        }.also { it.start() }

        val provider = provider()
        locationManager.getLastKnownLocation(provider)
            ?.takeIf { System.currentTimeMillis() - it.time < MAX_AGE_MS }
            ?.let(::onLocationChanged)
        if (isNavigating && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)
            locationManager.requestLocationUpdates(
                provider,
                LocationRequest.Builder(NAVIGATION_UPDATES_MS)
                    .setQuality(LocationRequest.QUALITY_HIGH_ACCURACY).build(),
                service.mainExecutor, this
            )
        else locationManager.requestLocationUpdates(
            provider, if (isNavigating) NAVIGATION_UPDATES_MS else MIN_TIME_BW_UPDATES, 0f, this
        )
        log.i(TAG, "Navigating: $isNavigating")
    }

    fun stop() {
        locationManager.removeUpdates(this)
        scope?.let {
            it.cancel()
            service.send(RPCMessage(GPSServiceAPI.ID, MapImage(null)))
        }
        scope = null
        mapCenter = null
        navigationMap?.stop()
        navigationMap = null
        log.i(TAG, "GPS extension stopped")
    }

    override fun onLocationChanged(location: Location) {
        log.d(TAG, "GPS extension received location update")
        val loc = com.damn.anotherglass.shared.gps.Location().apply {
            accuracy = location.accuracy
            latitude = location.latitude
            longitude = location.longitude
            altitude = location.altitude
            bearing = location.bearing
            speed = location.speed
        }
        val rpcMessage = RPCMessage(GPSServiceAPI.ID, loc)
        service.send(rpcMessage)
        navigationMap?.onLocationChanged(location) ?: updateMap(location)
    }

    // GPS alone often finds nothing indoors
    private fun provider(): String =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            locationManager.hasProvider(LocationManager.FUSED_PROVIDER)
        ) LocationManager.FUSED_PROVIDER
        else LocationManager.GPS_PROVIDER

    private fun updateMap(location: Location) {
        mapCenter?.let { if (it.distanceTo(location) < MAP_UPDATE_DISTANCE_M) return }
        mapCenter = location
        scope?.launch {
            try {
                val map = OsmMap.draw(service, location.latitude, location.longitude)
                ensureActive()
                service.send(RPCMessage(GPSServiceAPI.ID, MapImage(map)))
                log.i(TAG, "Map sent, ${map?.bytes?.size} bytes")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) { // a missing map must never stop the whole service
                log.w(TAG, "Can't load the map: $e")
                mapCenter = null // try again with the next location
            }
        }
    }

    override fun onStatusChanged(s: String, i: Int, bundle: Bundle) {}
    override fun onProviderEnabled(s: String) {}
    override fun onProviderDisabled(s: String) {}

    companion object {
        private const val TAG = "GPSExtension"
        private const val MAX_AGE_MS = 10 * 60 * 1000L
        private const val MAP_UPDATE_DISTANCE_M = 30f
        private const val MIN_TIME_BW_UPDATES = 30 * 1000L // 30 seconds
        private const val NAVIGATION_UPDATES_MS = 1000L

        @JvmStatic
        fun hasGeoPermission(context: Context): Boolean =
            gpsPermissions.all { context.hasPermission(it) }

        @JvmStatic
        val gpsPermissions =
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q)
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                )
            else
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION,
                    Manifest.permission.ACCESS_BACKGROUND_LOCATION
                )
    }
}