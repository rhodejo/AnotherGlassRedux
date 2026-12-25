package com.damn.anotherglass.ui.mainscreen

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.damn.anotherglass.R
import com.damn.anotherglass.core.ConnectedDevice
import com.damn.anotherglass.core.Settings
import com.damn.anotherglass.ui.mainscreen.widgets.SectionCard
import com.damn.anotherglass.ui.theme.BrandRed

/** Whether Glass is connected, the main switch, and how to connect. */
@Composable
internal fun ConnectionCard(
    isRunning: Boolean,
    device: ConnectedDevice?,
    hostMode: Settings.HostMode,
    onRunningChange: (Boolean) -> Unit,
    onHostModeChange: (Settings.HostMode) -> Unit
) = SectionCard {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .toggleable(isRunning, role = Role.Switch, onValueChange = onRunningChange)
            .fillMaxWidth()
            .padding(16.dp)
    ) {
        Logo(isActive = isRunning && device != null)
        Column(
            Modifier
                .weight(1f)
                .padding(horizontal = 16.dp)
        ) {
            Text(
                stringResource(
                    when {
                        !isRunning -> R.string.connection_off
                        device == null -> R.string.connection_waiting
                        else -> R.string.connection_connected
                    }
                ), style = MaterialTheme.typography.titleLarge
            )
            Text(
                when {
                    !isRunning -> stringResource(R.string.summary_state_off)
                    device == null -> stringResource(R.string.summary_state_waiting, modeName(hostMode))
                    else -> describe(device)
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(checked = isRunning, onCheckedChange = null) // the whole row does it
    }
    if (!isRunning) SingleChoiceSegmentedButtonRow(
        Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, bottom = 16.dp)
    ) {
        Settings.HostMode.entries.forEachIndexed { index, mode ->
            SegmentedButton(
                selected = hostMode == mode,
                onClick = { onHostModeChange(mode) },
                shape = SegmentedButtonDefaults.itemShape(index, Settings.HostMode.entries.size),
                icon = {},
                label = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(modeIcon(mode), contentDescription = null, Modifier.size(18.dp))
                        Text(modeName(mode))
                    }
                }
            )
        }
    } else if (device == null) Text(
        stringResource(R.string.msg_how_to_connect),
        style = MaterialTheme.typography.bodyMedium,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp)
    )
}

@Composable
private fun Logo(isActive: Boolean) = Box(
    contentAlignment = Alignment.Center,
    modifier = Modifier
        .size(48.dp)
        .clip(CircleShape)
        .background(if (isActive) BrandRed else MaterialTheme.colorScheme.surfaceContainerHighest)
) {
    Icon(
        painterResource(R.drawable.ic_launcher_foreground),
        contentDescription = null,
        tint = if (isActive) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.requiredSize(68.dp) // it has wide margins
    )
}

@Composable
private fun describe(device: ConnectedDevice): String {
    val name by device.name.collectAsState()
    val battery = device.batteryStatus.collectAsState().value ?: return name
    return stringResource(
        if (battery.isCharging) R.string.device_charging else R.string.device_battery, name, battery.level
    )
}

// "when" without "else": a new mode must not be forgotten
private fun modeIcon(mode: Settings.HostMode) = when (mode) {
    Settings.HostMode.WiFi -> Icons.Filled.Wifi
    Settings.HostMode.Bluetooth -> Icons.Filled.Bluetooth
}

@Composable
private fun modeName(mode: Settings.HostMode) = stringResource(
    when (mode) {
        Settings.HostMode.WiFi -> R.string.mode_wifi
        Settings.HostMode.Bluetooth -> R.string.mode_bluetooth
    }
)
