@file:Suppress("DEPRECATION") // the replacement is newer than Glass

package com.damn.anotherglass.glass.host.translate

import android.graphics.ImageFormat
import android.graphics.Rect
import android.graphics.YuvImage
import android.hardware.Camera
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.SurfaceHolder
import java.io.ByteArrayOutputStream
import java.util.Arrays
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import kotlin.math.abs

/** A frame of the camera, in NV21: brightness first, then colors. */
internal class Frame(val data: ByteArray, val width: Int, val height: Int) {

    /** Colors don't help to read a text, and take longer to send. */
    fun toGray() = Frame(ByteArray(data.size), width, height).also {
        System.arraycopy(data, 0, it.data, 0, width * height)
        Arrays.fill(it.data, width * height, data.size, NO_COLOR)
    }

    fun toJpeg(quality: Int): ByteArray {
        val stream = ByteArrayOutputStream(96 * 1024)
        YuvImage(data, ImageFormat.NV21, width, height, null)
            .compressToJpeg(Rect(0, 0, width, height), quality, stream)
        return stream.toByteArray()
    }

    private companion object {
        const val NO_COLOR: Byte = 128.toByte()
    }
}

/**
 * The camera of Glass. Main thread only, but it is opened on another one: that takes half a second.
 * [onFrame] must not keep the data, it is used again.
 */
internal class PreviewCamera(private val onFrame: (data: ByteArray, width: Int, height: Int) -> Unit) {

    private class Opened(val camera: Camera, val zoomRatios: List<Int>)

    private val handler = Handler(Looper.getMainLooper())
    @Volatile
    private var opened: Opened? = null
    private val camera get() = opened?.camera
    private val zoomRatios get() = opened?.zoomRatios.orEmpty()

    /** Changes when it is closed, so that one that is still opening is not used anymore. */
    @Volatile
    private var session = 0
    private var isOpening = false

    val isOpen get() = opened != null

    /** [onOpened] gets false if something else is using it, and nothing if it is closed meanwhile. */
    fun open(holder: SurfaceHolder, zoom: Float, onOpened: (Boolean) -> Unit) {
        if (isOpen || isOpening) return
        isOpening = true
        val current = session
        opener.execute {
            // the frames still arrive on the main thread, as this one has no looper
            val result = if (current == session) tryOpen(holder, zoom) else null
            handler.post {
                if (current != session) {
                    result?.let(::release)
                    return@post
                }
                isOpening = false
                opened = result
                onOpened(result != null)
            }
        }
    }

    private fun tryOpen(holder: SurfaceHolder, zoom: Float): Opened? {
        var camera: Camera? = null
        return try {
            camera = Camera.open()
            camera?.let { start(it, holder, zoom) }
        } catch (e: Exception) {
            Log.e(TAG, "Can't start the camera", e)
            camera?.release()
            null
        }
    }

    private fun start(camera: Camera, holder: SurfaceHolder, zoom: Float): Opened {
        val parameters = camera.parameters
        parameters.supportedPreviewSizes
            .filter { it.width * 9 == it.height * 16 && it.width <= MAX_WIDTH }
            .maxByOrNull { it.width }
            ?.let { parameters.setPreviewSize(it.width, it.height) }
        // the picture of Glass is distorted with the default one
        parameters.supportedPreviewFpsRange
            .firstOrNull { it[1] == FPS && it[0] == FPS }
            ?.let { parameters.setPreviewFpsRange(it[0], it[1]) }
        val zoomRatios = if (parameters.isZoomSupported) parameters.zoomRatios.orEmpty() else emptyList()
        zoomIndex(zoomRatios, zoom)?.let { parameters.zoom = it }
        camera.parameters = parameters
        camera.setPreviewDisplay(holder)

        val size = camera.parameters.previewSize
        repeat(2) { camera.addCallbackBuffer(ByteArray(size.width * size.height * 3 / 2)) }
        camera.setPreviewCallbackWithBuffer { data, source ->
            if (data == null) return@setPreviewCallbackWithBuffer
            // the first one can be faster than the message that it is open
            if (this.camera === source) onFrame(data, size.width, size.height)
            try {
                source.addCallbackBuffer(data)
            } catch (e: RuntimeException) {
                Log.d(TAG, "Closed meanwhile")
            }
        }
        camera.startPreview()
        Log.i(TAG, "Preview ${size.width}x${size.height}, zoom up to ${zoomRatios.lastOrNull()}%")
        return Opened(camera, zoomRatios)
    }

    private fun zoomIndex(ratios: List<Int>, zoom: Float): Int? =
        ratios.indices.minByOrNull { abs(ratios[it] - zoom * 100) }

    fun setZoom(zoom: Float) {
        val camera = camera ?: return
        val index = zoomIndex(zoomRatios, zoom) ?: return
        try {
            camera.parameters = camera.parameters.apply { this.zoom = index }
        } catch (e: RuntimeException) {
            Log.w(TAG, "Can't zoom", e)
        }
    }

    fun close() {
        session++
        isOpening = false
        opened?.let(::release)
        opened = null
    }

    private fun release(opened: Opened) {
        try {
            opened.camera.setPreviewCallbackWithBuffer(null)
            opened.camera.stopPreview()
        } catch (e: RuntimeException) {
            Log.w(TAG, "Can't stop the camera", e)
        }
        opened.camera.release()
    }

    private companion object {
        const val TAG = "PreviewCamera"
        // letters are read as well as in 1280, and it takes half as long to send over Bluetooth
        const val MAX_WIDTH = 1024
        const val FPS = 30_000
        val opener: Executor = Executors.newSingleThreadExecutor()
    }
}
