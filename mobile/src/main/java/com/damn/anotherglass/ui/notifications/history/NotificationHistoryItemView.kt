package com.damn.anotherglass.ui.notifications.history

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.damn.anotherglass.R
import com.damn.anotherglass.shared.notifications.NotificationData
import com.damn.anotherglass.ui.mainscreen.widgets.SectionCard
import com.damn.anotherglass.ui.notifications.AppIcon
import com.damn.anotherglass.ui.theme.AnotherGlassTheme
import com.damn.anotherglass.utility.AppDetails
import com.damn.anotherglass.utility.toBitmap
import com.google.accompanist.drawablepainter.rememberDrawablePainter

@Composable
fun NotificationHistoryItemView(
    notification: NotificationData,
    appDetails: AppDetails?,
    formattedTime: String,
    onCreateFilter: () -> Unit
) = SectionCard {
    val name = appName(notification, appDetails)
    val typography = MaterialTheme.typography
    val secondary = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 16.dp)
    ) {
        val iconBitmap = remember(notification.icon) { notification.icon.toBitmap() }
        AppIcon(
            when {
                appDetails?.icon != null -> rememberDrawablePainter(drawable = appDetails.icon)
                iconBitmap != null -> remember(iconBitmap) { BitmapPainter(iconBitmap.asImageBitmap()) }
                else -> null
            }, name, 24.dp
        )
        Line(name, typography.labelLarge, secondary, modifier = Modifier
            .weight(1f)
            .padding(horizontal = 12.dp))
        Text(formattedTime, style = typography.labelMedium, color = secondary)
    }

    Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp)) {
        Line(notification.title, typography.titleMedium, maxLines = 2)
        Line(notification.text, typography.bodyMedium, maxLines = 3)
        val ticker = notification.tickerText
        if (!ticker.isNullOrBlank() && ticker != notification.title && ticker != notification.text)
            Line(stringResource(R.string.notification_ticker, ticker), typography.bodySmall, secondary)
        if (notification.isOngoing)
            Line(stringResource(R.string.notification_ongoing), typography.labelMedium, MaterialTheme.colorScheme.tertiary)
    }

    TextButton(
        onClick = onCreateFilter,
        modifier = Modifier
            .align(Alignment.End)
            .padding(end = 8.dp, bottom = 4.dp)
    ) { Text(stringResource(R.string.btn_create_filter)) }
}

@Composable
private fun Line(
    text: String?,
    style: TextStyle,
    color: Color = Color.Unspecified,
    modifier: Modifier = Modifier,
    maxLines: Int = 1
) {
    if (!text.isNullOrBlank())
        Text(text, modifier, color, style = style, maxLines = maxLines, overflow = TextOverflow.Ellipsis)
}

@Composable
private fun appName(notification: NotificationData, appDetails: AppDetails?): String {
    val names = listOf(appDetails?.appName, notification.appName).filterNot { it.isNullOrBlank() }
    return names.firstOrNull { it != notification.packageName } // a real name
        ?: names.firstOrNull()
        ?: notification.packageName?.takeIf { it.isNotBlank() }
        ?: stringResource(R.string.unknown_app)
}

@Preview(showBackground = true)
@Composable
fun NotificationHistoryItemPreview() {
    val sampleNotification = createNotificationData(
        NotificationData.Action.Posted,
        123,
        "com.sample.app",
        System.currentTimeMillis(),
        true,
        "Sample Notification Title - Very Long Title That Will Likely Overflow",
        "This is the main text of the notification, it can also be quite long and might need to be truncated after a few lines to keep the UI clean and readable.",
        "Ticker: Short summary"
    )
    AnotherGlassTheme {
        NotificationHistoryItemView(
            notification = sampleNotification,
            appDetails = AppDetails("Sample App", null),
            formattedTime = "Jan 1, 12:00",
            onCreateFilter = {}
        )
    }
}