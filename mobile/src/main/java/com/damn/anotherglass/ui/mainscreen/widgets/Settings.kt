package com.damn.anotherglass.ui.mainscreen.widgets

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.damn.anotherglass.ui.theme.AnotherGlassTheme

/** Settings that belong together, on one card. */
@Composable
fun SettingsGroup(
    title: String,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(modifier.fillMaxWidth()) {
        Text(
            title,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier
                .padding(start = 16.dp, bottom = 8.dp)
                .semantics { heading() }
        )
        SectionCard(content = content)
    }
}

@Composable
fun SectionCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) = Card(
    modifier = modifier.fillMaxWidth(),
    shape = MaterialTheme.shapes.large,
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    content = content
)

@Composable
fun SwitchRow(
    icon: ImageVector,
    label: String,
    summary: String? = null,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) = SettingsRow(
    icon, label, summary,
    Modifier.toggleable(checked, role = Role.Switch, onValueChange = onCheckedChange)
) {
    Switch(checked = checked, onCheckedChange = null) // the whole row does it
}

/** Opens something. */
@Composable
fun ActionRow(
    icon: ImageVector,
    label: String,
    summary: String? = null,
    enabled: Boolean = true,
    onClick: () -> Unit
) = SettingsRow(
    icon, label, summary,
    Modifier
        .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
        .alpha(if (enabled) 1f else 0.5f)
) {
    Icon(
        Icons.AutoMirrored.Filled.KeyboardArrowRight,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

@Composable
private fun SettingsRow(
    icon: ImageVector,
    label: String,
    summary: String?,
    modifier: Modifier,
    control: @Composable () -> Unit
) = Row(
    verticalAlignment = Alignment.CenterVertically,
    modifier = modifier
        .fillMaxWidth()
        .heightIn(min = 64.dp)
        .padding(horizontal = 16.dp, vertical = 12.dp)
) {
    Icon(
        icon,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.size(24.dp)
    )
    Column(
        Modifier
            .weight(1f)
            .padding(horizontal = 16.dp)
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge)
        if (summary != null) Text(
            summary,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
    control()
}

@Preview(showBackground = true)
@Composable
private fun SettingsPreview() = AnotherGlassTheme {
    SettingsGroup("Show on Glass") {
        SwitchRow(Icons.Outlined.Notifications, "Notifications", "From the apps on this phone", true) {}
        ActionRow(Icons.Outlined.Tune, "Notification filters") {}
    }
}
