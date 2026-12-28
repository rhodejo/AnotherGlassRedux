package com.damn.anotherglass.glass.host.media

import android.app.PendingIntent
import android.content.Intent
import com.damn.anotherglass.glass.host.HostService
import com.damn.anotherglass.shared.media.MediaStateData
import com.damn.anotherglass.shared.media.MediaStateData.PlaybackStateValue
import com.damn.glass.shared.media.MediaController.Companion.instance
import com.damn.anotherglass.glass.host.translate.TranslateActivity
import com.google.android.glass.timeline.LiveCard

class MediaCardController(private val service: HostService) {
    private var mediaCard: LiveCard? = null

    fun onServiceConnected() {
        instance.onServiceConnected()
        remove()
    }

    fun onMediaStateUpdate(state: MediaStateData) {
        if (!hasPlayableSession(state)) {
            remove()
            return
        }

        if (mediaCard == null) {
            mediaCard = LiveCard(service, LIVE_CARD_TAG)
        }

        mediaCard!!.setViews(MediaCardViews.build(service, state, false))
        mediaCard!!.setAction(this.playbackPendingIntent)

        if (!mediaCard!!.isPublished) {
            mediaCard!!.publish(
                if (TranslateActivity.isShown) LiveCard.PublishMode.SILENT else LiveCard.PublishMode.REVEAL
            )
        }
    }

    fun remove() {
        if (mediaCard == null) {
            return
        }
        if (mediaCard!!.isPublished) {
            mediaCard!!.unpublish()
        }
        mediaCard = null
    }

    private val playbackPendingIntent: PendingIntent? = PendingIntent.getActivity(
        service,
        System.currentTimeMillis().toInt(),
        Intent(service, MediaPlaybackActivity::class.java),
        0
    )

    private fun hasPlayableSession(state: MediaStateData): Boolean = state.playbackState != PlaybackStateValue.None

    companion object {
        private const val LIVE_CARD_TAG = "MediaPlayback"
    }
}

