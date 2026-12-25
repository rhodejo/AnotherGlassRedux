package com.damn.anotherglass.extensions.media

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent
import androidx.core.graphics.scale
import com.damn.xray.core.Logger
import com.damn.anotherglass.core.GlassService
import com.damn.anotherglass.extensions.notifications.NotificationService
import com.damn.anotherglass.logging.ALog
import com.damn.anotherglass.shared.BinaryData
import com.damn.anotherglass.shared.media.MediaAPI
import com.damn.anotherglass.shared.media.MediaCommandData
import com.damn.anotherglass.shared.media.MediaStateData
import com.damn.anotherglass.shared.rpc.RPCMessage
import com.damn.anotherglass.utility.AndroidAppDetailsProvider
import com.damn.anotherglass.utility.toJpegBinaryData
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

class MediaExtension(
    private val service: GlassService,
    private val onMediaStateChanged: (MediaStateData) -> Unit,
) {

    private val log = ALog(Logger.get(TAG))
    private val mediaSessionManager =
        service.getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager
    private val notificationListenerComponent =
        ComponentName(service, NotificationService::class.java)

    private var isStarted = false
    private var activeController: MediaController? = null
    private var lastPayloadFingerprint = ""
    private var lastEmitTimeMs = 0L
    private val mainHandler = Handler(Looper.getMainLooper())
    private val appDetailsProvider = AndroidAppDetailsProvider(service)

    private val activeSessionsListener =
        MediaSessionManager.OnActiveSessionsChangedListener { controllers ->
            selectActiveController(controllers.orEmpty())
        }

    private val controllerCallback = object : MediaController.Callback() {
        override fun onPlaybackStateChanged(state: PlaybackState?) = emitState()

        override fun onMetadataChanged(metadata: MediaMetadata?) = emitState()

        override fun onSessionDestroyed() {
            activeController = null
            selectActiveController(getActiveSessionsSafe())
            emitState()
        }
    }

    fun start() {
        if (isStarted) return
        isStarted = true
        try {
            mediaSessionManager.addOnActiveSessionsChangedListener(
                activeSessionsListener,
                notificationListenerComponent
            )
            selectActiveController(getActiveSessionsSafe())
            emitState(force = true)
            log.i(TAG, "Media extension started")
        } catch (e: SecurityException) {
            log.w(TAG, "Cannot access media sessions: ${e.message}")
            emitEmptyState(force = true)
        }
    }

    fun stop() {
        if (!isStarted) return
        isStarted = false
        mainHandler.removeCallbacksAndMessages(null)
        try {
            mediaSessionManager.removeOnActiveSessionsChangedListener(activeSessionsListener)
        } catch (_: Exception) {
        }
        detachController()
        emitEmptyState(force = true)
        log.i(TAG, "Media extension stopped")
    }

    fun onCommand(command: MediaCommandData) {
        val controller = activeController ?: run {
            log.d(TAG, "Ignoring media command, no active session")
            return
        }
        val controls = controller.transportControls
        when (command.command) {
            MediaCommandData.Command.Play -> controls.play()
            MediaCommandData.Command.Pause -> controls.pause()
            MediaCommandData.Command.TogglePlayPause -> togglePlayPause(controller, controls)
            MediaCommandData.Command.Next -> controls.skipToNext()
            MediaCommandData.Command.Previous -> controls.skipToPrevious()
            MediaCommandData.Command.SeekTo -> controls.seekTo(command.seekToMs)
        }

        // Some players emit delayed/incomplete callbacks for rapid transport commands.
        // Force a short follow-up sync so Glass receives the final track metadata.
        schedulePostCommandSync()
    }

    enum class PlayResult { Played, NotAvailable, NotRunning }

    /**
     * Plays the first of the YouTube video ids that YouTube Music accepts.
     *
     * Its link starts YouTube Music if needed, brings it to the front and plays, also while the
     * phone is locked. That takes [openApp], the permission to open apps from background. The
     * other ids, and all of them without the permission, go to the running player.
     *
     * YouTube Music advertises PLAY_FROM_SEARCH, but its search fails for third party callers
     * ("Requested entity was not found"), and its media browser refuses to connect.
     */
    suspend fun playYouTubeMusic(videoIds: List<String>, openApp: Boolean): PlayResult {
        if (!openApp && youTubeMusic() == null) return PlayResult.NotRunning
        for ((index, videoId) in videoIds.withIndex()) {
            val requestedAt = SystemClock.elapsedRealtime()
            val byLink = openApp && index == 0
            if (byLink) openYouTubeMusic(Intent(Intent.ACTION_VIEW, youTubeMusicUri(videoId)))
            else youTubeMusic()?.transportControls?.playFromUri(youTubeMusicUri(videoId), Bundle())

            if (awaitYouTubeMusic() == null) return PlayResult.NotRunning
            var failed = false
            repeat(PLAY_CHECKS) {
                delay(PLAY_CHECK_INTERVAL_MS)
                val state = youTubeMusic()?.playbackState
                // ignore an error left over from an earlier request
                if (state?.state == PlaybackState.STATE_ERROR &&
                    state.lastPositionUpdateTime >= requestedAt) failed = true
            }
            val controller = youTubeMusic() ?: return PlayResult.NotRunning
            if (!failed) {
                // the app was opened, but didn't start the song on its own
                if (byLink && !controller.isPlaying())
                    controller.transportControls.playFromUri(youTubeMusicUri(videoId), Bundle())
                return PlayResult.Played
            }
            log.w(TAG, "YouTube Music can't play $videoId: ${controller.playbackState?.errorMessage}")
        }
        return PlayResult.NotAvailable
    }

    /** Continues what was playing. If no other player is active, opens YouTube Music for that. */
    suspend fun resumeMusic(openApp: Boolean): PlayResult {
        val current = activeController
        if (current != null && (current.packageName != YOUTUBE_MUSIC_PACKAGE || !openApp)) {
            onCommand(MediaCommandData(MediaCommandData.Command.Play))
            return PlayResult.Played
        }
        val launcher = service.packageManager.getLaunchIntentForPackage(YOUTUBE_MUSIC_PACKAGE)
        if (!openApp || launcher == null) return PlayResult.NotRunning
        openYouTubeMusic(launcher)
        repeat(START_CHECKS) { check ->
            delay(PLAY_CHECK_INTERVAL_MS)
            val controller = youTubeMusic()
            when {
                controller?.isPlaying() == true -> return PlayResult.Played
                // it may take a moment to react
                check % PLAY_RETRY_CHECKS != 1 -> Unit
                controller != null -> controller.transportControls.play()
                // it has no player until it gets something to play
                else -> pressPlay()
            }
        }
        return PlayResult.NotAvailable
    }

    /** What the button of a headset does, reaches YouTube Music while it has no player yet. */
    private fun pressPlay() {
        val receiver = service.packageManager
            .queryBroadcastReceivers(Intent(Intent.ACTION_MEDIA_BUTTON).setPackage(YOUTUBE_MUSIC_PACKAGE), 0)
            .firstOrNull()?.activityInfo ?: return
        log.i(TAG, "Sending the play button to ${receiver.name}")
        for (action in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) service.sendOrderedBroadcast(
            Intent(Intent.ACTION_MEDIA_BUTTON)
                .setClassName(receiver.packageName, receiver.name)
                .putExtra(Intent.EXTRA_KEY_EVENT, KeyEvent(action, KeyEvent.KEYCODE_MEDIA_PLAY)), null
        )
    }

    private fun openYouTubeMusic(intent: Intent) = service.startActivity(
        intent.setPackage(YOUTUBE_MUSIC_PACKAGE).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    )

    private fun youTubeMusic(): MediaController? =
        getActiveSessionsSafe().firstOrNull { it.packageName == YOUTUBE_MUSIC_PACKAGE }

    private suspend fun awaitYouTubeMusic(): MediaController? {
        repeat(START_CHECKS) {
            youTubeMusic()?.let { return it }
            delay(PLAY_CHECK_INTERVAL_MS)
        }
        return youTubeMusic()
    }

    private fun MediaController.isPlaying(): Boolean = when (playbackState?.state) {
        PlaybackState.STATE_PLAYING, PlaybackState.STATE_BUFFERING, PlaybackState.STATE_CONNECTING -> true
        else -> false
    }

    private fun schedulePostCommandSync() {
        emitState(force = true)
        mainHandler.postDelayed({ emitState(force = true) }, POST_COMMAND_SYNC_DELAY_MS)
        mainHandler.postDelayed({ emitState(force = true) }, POST_COMMAND_SYNC_DELAY_LATE_MS)
    }

    private fun togglePlayPause(
        controller: MediaController,
        controls: MediaController.TransportControls,
    ) {
        val state = controller.playbackState?.state
        if (state == PlaybackState.STATE_PLAYING || state == PlaybackState.STATE_BUFFERING) {
            controls.pause()
        } else {
            controls.play()
        }
    }

    private fun selectActiveController(controllers: List<MediaController>) {
        val next = chooseController(controllers)
        if (next?.sessionToken == activeController?.sessionToken) {
            return
        }
        detachController()
        activeController = next
        next?.registerCallback(controllerCallback)
        emitState(force = true)
    }

    private fun chooseController(controllers: List<MediaController>): MediaController? {
        if (controllers.isEmpty()) return null

        controllers.firstOrNull {
            it.playbackState?.state == PlaybackState.STATE_PLAYING
        }?.let { return it }

        controllers.firstOrNull {
            it.playbackState?.state == PlaybackState.STATE_BUFFERING
        }?.let { return it }

        return controllers.firstOrNull()
    }

    private fun detachController() {
        activeController?.unregisterCallback(controllerCallback)
        activeController = null
    }

    private fun emitState(force: Boolean = false) {
        val payload = buildState(activeController)
        val fingerprint = fingerprint(payload)
        val now = SystemClock.elapsedRealtime()
        val shouldThrottle = !force &&
            fingerprint == lastPayloadFingerprint &&
            now - lastEmitTimeMs < POSITION_THROTTLE_MS

        if (shouldThrottle) return

        lastPayloadFingerprint = fingerprint
        lastEmitTimeMs = now
        onMediaStateChanged(payload)
        service.send(RPCMessage(MediaAPI.ID, payload))
    }

    private fun emitEmptyState(force: Boolean = false) {
        val empty = MediaStateData(lastUpdatedMs = System.currentTimeMillis())
        val fingerprint = fingerprint(empty)
        if (!force && fingerprint == lastPayloadFingerprint) return

        lastPayloadFingerprint = fingerprint
        lastEmitTimeMs = SystemClock.elapsedRealtime()
        onMediaStateChanged(empty)
        service.send(RPCMessage(MediaAPI.ID, empty))
    }

    private fun buildState(controller: MediaController?): MediaStateData {
        if (controller == null) {
            return MediaStateData(lastUpdatedMs = System.currentTimeMillis())
        }

        val playbackState = controller.playbackState
        val metadata = controller.metadata
        val artwork = buildArtwork(metadata)
        return MediaStateData(
            playbackState = mapPlaybackState(playbackState?.state),
            title = metadata?.getString(MediaMetadata.METADATA_KEY_TITLE),
            artist = metadata?.getString(MediaMetadata.METADATA_KEY_ARTIST),
            album = metadata?.getString(MediaMetadata.METADATA_KEY_ALBUM),
            artwork = artwork,
            sourceApp = resolveApplicationName(controller.packageName),
            sourcePackage = controller.packageName,
            positionMs = playbackState?.position ?: 0L,
            durationMs = metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L,
            actionsMask = playbackState?.actions ?: 0L,
            lastUpdatedMs = System.currentTimeMillis(),
        )
    }

    private fun mapPlaybackState(state: Int?): MediaStateData.PlaybackStateValue = when (state) {
        PlaybackState.STATE_PLAYING -> MediaStateData.PlaybackStateValue.Playing
        PlaybackState.STATE_PAUSED -> MediaStateData.PlaybackStateValue.Paused
        PlaybackState.STATE_STOPPED -> MediaStateData.PlaybackStateValue.Stopped
        PlaybackState.STATE_BUFFERING,
        PlaybackState.STATE_CONNECTING,
        PlaybackState.STATE_FAST_FORWARDING,
        PlaybackState.STATE_REWINDING,
        PlaybackState.STATE_SKIPPING_TO_NEXT,
        PlaybackState.STATE_SKIPPING_TO_PREVIOUS,
        PlaybackState.STATE_SKIPPING_TO_QUEUE_ITEM -> MediaStateData.PlaybackStateValue.Buffering
        else -> MediaStateData.PlaybackStateValue.None
    }

    private fun resolveApplicationName(packageName: String): String =
        appDetailsProvider.getAppDetails(packageName).appName

    private fun getActiveSessionsSafe(): List<MediaController> {
        if (!NotificationService.isEnabled(service)) {
            log.w(TAG, "Notification listener is disabled, media session list may be empty")
        }
        return try {
            mediaSessionManager.getActiveSessions(notificationListenerComponent)
        } catch (e: SecurityException) {
            log.w(TAG, "Cannot read active sessions: ${e.message}")
            emptyList()
        }
    }

    private fun buildArtwork(metadata: MediaMetadata?): BinaryData? {
        val source = metadata?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: metadata?.getBitmap(MediaMetadata.METADATA_KEY_ART)
            ?: metadata?.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
            ?: return null

        if (source.width <= 0 || source.height <= 0) return null

        var scaled: Bitmap? = null
        var cropped: Bitmap? = null
        return try {
            val scale = maxOf(
                ARTWORK_SIZE_PX.toFloat() / source.width.toFloat(),
                ARTWORK_SIZE_PX.toFloat() / source.height.toFloat(),
            )
            val scaledWidth = (source.width * scale).roundToInt().coerceAtLeast(ARTWORK_SIZE_PX)
            val scaledHeight = (source.height * scale).roundToInt().coerceAtLeast(ARTWORK_SIZE_PX)

            scaled = if (scaledWidth == source.width && scaledHeight == source.height) {
                source
            } else {
                source.scale(scaledWidth, scaledHeight)
            }

            val x = ((scaledWidth - ARTWORK_SIZE_PX) / 2).coerceAtLeast(0)
            val y = ((scaledHeight - ARTWORK_SIZE_PX) / 2).coerceAtLeast(0)
            cropped = Bitmap.createBitmap(scaled, x, y, ARTWORK_SIZE_PX, ARTWORK_SIZE_PX)

            cropped.toJpegBinaryData(ARTWORK_JPEG_QUALITY)
        } catch (_: Throwable) {
            null
        } finally {
            if (cropped != null && cropped !== scaled && !cropped.isRecycled) {
                cropped.recycle()
            }
            if (scaled != null && scaled !== source && !scaled.isRecycled) {
                scaled.recycle()
            }
        }
    }

    private fun fingerprint(payload: MediaStateData): String = buildString {
        append(payload.playbackState.name)
        append('|')
        append(payload.title ?: "")
        append('|')
        append(payload.artist ?: "")
        append('|')
        append(payload.album ?: "")
        append('|')
        append(payload.sourcePackage ?: "")
        append('|')
        append(payload.positionMs / 1000)
        append('|')
        append(payload.durationMs)
        append('|')
        append(payload.actionsMask)
        append('|')
        val artwork = payload.artwork?.bytes
        if (artwork == null) {
            append("none")
        } else {
            append(artwork.size)
            append(':')
            append(artwork.contentHashCode())
        }
    }

    companion object {
        private const val TAG = "MediaExtension"
        private const val PLAY_CHECKS = 6
        private const val PLAY_RETRY_CHECKS = 5
        private const val START_CHECKS = 20 // 10 s, YouTube Music may have to start first
        private const val PLAY_CHECK_INTERVAL_MS = 500L
        const val YOUTUBE_MUSIC_PACKAGE = "com.google.android.apps.youtube.music"

        fun youTubeMusicUri(videoId: String): Uri =
            Uri.parse("https://music.youtube.com/watch").buildUpon()
                .appendQueryParameter("v", videoId).build()

        private const val POSITION_THROTTLE_MS = 1000L
        private const val POST_COMMAND_SYNC_DELAY_MS = 250L
        private const val POST_COMMAND_SYNC_DELAY_LATE_MS = 900L
        // Keep the artwork payload small: it travels as base64 on a single JSON line over
        // Bluetooth, and oversized frames were corrupting/overflowing the link. 200px @ q70
        // is ample for the small Glass media card.
        private const val ARTWORK_SIZE_PX = 200
        private const val ARTWORK_JPEG_QUALITY = 70
    }
}

