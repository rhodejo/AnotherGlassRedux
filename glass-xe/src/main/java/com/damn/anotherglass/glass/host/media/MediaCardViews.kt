package com.damn.anotherglass.glass.host.media

import android.content.Context
import android.graphics.BitmapFactory
import android.view.View
import android.widget.RemoteViews
import com.damn.anotherglass.glass.host.R
import com.damn.anotherglass.shared.media.MediaStateData
import com.damn.anotherglass.shared.media.MediaStateData.PlaybackStateValue

/** What plays now, for the card in the timeline and for the controls. */
internal object MediaCardViews {

    /** Shows what a tap does if [isControl], the state and the name of the app otherwise. */
    fun build(context: Context, state: MediaStateData, isControl: Boolean): RemoteViews {
        val isPlaying = state.playbackState == PlaybackStateValue.Playing
        val source = state.sourceApp ?: state.sourcePackage
        val views = RemoteViews(context.packageName, R.layout.layout_media_card)
        views.setTextViewText(
            R.id.media_title, state.title ?: source ?: context.getString(R.string.media_no_playback)
        )
        views.setTextViewText(R.id.media_artist, state.artist.orEmpty())
        views.setViewVisibility(R.id.media_artist, if (state.artist.isNullOrBlank()) View.GONE else View.VISIBLE)
        views.setTextViewText(R.id.media_footer, 
            if (isControl) context.getString(if (isPlaying) R.string.media_tap_to_pause else R.string.media_tap_to_play)
            else source.orEmpty())
        views.setImageViewResource(
            R.id.media_state,
            if (isPlaying != isControl) R.drawable.ic_play else R.drawable.ic_pause
        )
        val artwork = state.artwork?.bytes?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }
        if (artwork != null) views.setImageViewBitmap(R.id.media_artwork, artwork)
        views.setViewVisibility(R.id.media_artwork, if (artwork != null) View.VISIBLE else View.GONE)
        return views
    }
}
