package com.damn.anotherglass.ui.mainscreen

import android.graphics.BitmapFactory
import android.media.session.PlaybackState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.damn.anotherglass.R
import com.damn.anotherglass.shared.BinaryData
import com.damn.anotherglass.shared.media.MediaCommandData
import com.damn.anotherglass.shared.media.MediaStateData
import com.damn.anotherglass.ui.mainscreen.widgets.SectionCard
import com.damn.anotherglass.ui.theme.AnotherGlassTheme

/** What plays on the phone, the same as Glass shows. */
@Composable
internal fun MediaStatusCard(
    mediaState: MediaStateData,
    serviceController: IServiceController?,
) = SectionCard {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, top = 12.dp, end = 4.dp, bottom = 12.dp)
    ) {
        Artwork(mediaState.artwork)
        Column(
            Modifier
                .weight(1f)
                .padding(horizontal = 16.dp)
        ) {
            Text(
                mediaState.title ?: stringResource(R.string.media_unknown_title),
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val source = mediaState.sourceApp ?: mediaState.sourcePackage
            Text(
                listOfNotNull(mediaState.artist, source).filter { it.isNotBlank() }.joinToString(" · "),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        @Composable
        fun Control(
            icon: ImageVector, label: Int, command: MediaCommandData.Command, vararg actions: Long
        ) = IconButton(
            enabled = actions.any { mediaState.actionsMask.hasMediaAction(it) },
            onClick = { serviceController?.sendMediaCommand(MediaCommandData(command)) }
        ) { Icon(icon, contentDescription = stringResource(label)) }

        Control(
            Icons.Filled.SkipPrevious, R.string.media_previous,
            MediaCommandData.Command.Previous, PlaybackState.ACTION_SKIP_TO_PREVIOUS
        )
        val isPlaying = mediaState.playbackState == MediaStateData.PlaybackStateValue.Playing
        Control(
            if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
            if (isPlaying) R.string.media_pause else R.string.media_play,
            MediaCommandData.Command.TogglePlayPause,
            PlaybackState.ACTION_PLAY_PAUSE, PlaybackState.ACTION_PLAY, PlaybackState.ACTION_PAUSE
        )
        Control(
            Icons.Filled.SkipNext, R.string.media_next,
            MediaCommandData.Command.Next, PlaybackState.ACTION_SKIP_TO_NEXT
        )
    }
}

@Composable
private fun Artwork(artwork: BinaryData?) = Box(
    contentAlignment = Alignment.Center,
    modifier = Modifier
        .size(48.dp)
        .clip(MaterialTheme.shapes.small)
        .background(MaterialTheme.colorScheme.surfaceContainerHighest)
) {
    val image = remember(artwork) {
        artwork?.bytes?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }?.asImageBitmap()
    }
    if (image != null) Image(
        image, contentDescription = null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop
    ) else Icon(
        Icons.Filled.MusicNote,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

internal fun Long.hasMediaAction(action: Long): Boolean = this and action == action

@Preview(showBackground = true)
@Composable
private fun MediaStatusCardPreview() = AnotherGlassTheme {
    MediaStatusCard(mediaState = mockMediaState(), serviceController = null)
}

fun mockMediaState(): MediaStateData = MediaStateData(
    playbackState = MediaStateData.PlaybackStateValue.Playing,
    title = "Preview song",
    artist = "Preview artist",
    sourceApp = "Preview app",
    actionsMask = PlaybackState.ACTION_PLAY_PAUSE or
            PlaybackState.ACTION_SKIP_TO_PREVIOUS or
            PlaybackState.ACTION_SKIP_TO_NEXT,
)
