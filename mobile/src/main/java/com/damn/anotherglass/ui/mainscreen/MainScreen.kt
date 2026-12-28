package com.damn.anotherglass.ui.mainscreen

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.QrCode2
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.navigation.NavHostController
import com.damn.anotherglass.R
import com.damn.anotherglass.core.ConnectedDevice
import com.damn.anotherglass.core.Settings
import com.damn.anotherglass.debug.DbgNotifications
import com.damn.anotherglass.logging.LogActivity
import com.damn.anotherglass.shared.device.BatteryStatusData
import com.damn.anotherglass.shared.media.MediaCommandData
import com.damn.anotherglass.shared.media.MediaStateData
import com.damn.anotherglass.shared.rpc.RPCMessage
import com.damn.anotherglass.shared.wifi.WiFiAPI
import com.damn.anotherglass.ui.AppRoute
import com.damn.anotherglass.ui.mainscreen.widgets.ActionRow
import com.damn.anotherglass.ui.mainscreen.widgets.DropDownMenuItem
import com.damn.anotherglass.ui.mainscreen.widgets.SettingsGroup
import com.damn.anotherglass.ui.mainscreen.widgets.SwitchRow
import com.damn.anotherglass.ui.mainscreen.widgets.TopAppBarDropdownMenu
import com.damn.anotherglass.ui.theme.AnotherGlassTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

private enum class Dialog { YouTubeKey, GlassWiFi, QrCode }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(
    navController: NavHostController?,
    settings: SettingsController,
    serviceController: IServiceController?,
) {
    val context = LocalContext.current
    val isServiceRunning by settings.isServiceRunning.observeAsState(false)
    val hostMode by settings.hostMode.observeAsState(Settings.HostMode.Bluetooth)
    val connectedDevice = serviceController?.connectedDevice?.collectAsState()?.value
    val mediaState = serviceController?.mediaState?.collectAsState()?.value

    var dialog by rememberSaveable { mutableStateOf<Dialog?>(null) }
    when (dialog) {
        Dialog.YouTubeKey -> YouTubeKeyDialog(onClose = { dialog = null })
        Dialog.GlassWiFi -> GlassWiFiDialog(
            onConnect = { serviceController?.send(RPCMessage(WiFiAPI.ID, it)) },
            onClose = { dialog = null })
        Dialog.QrCode -> QrCodeDialog(onClose = { dialog = null })
        null -> Unit
    }

    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text(stringResource(R.string.app_name)) },
                scrollBehavior = scrollBehavior,
                actions = {
                    TopAppBarDropdownMenu(
                        listOf(
                            DropDownMenuItem(stringResource(R.string.menu_test_notification)) {
                                DbgNotifications.postNotification(context)
                            },
                            DropDownMenuItem(stringResource(R.string.menu_logs)) {
                                context.startActivity(Intent(context, LogActivity::class.java))
                            }
                        )
                    )
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(innerPadding)
                .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp)
        ) {
            ConnectionCard(
                isRunning = isServiceRunning,
                device = connectedDevice,
                hostMode = hostMode,
                onRunningChange = settings::setServiceRunning,
                onHostModeChange = settings::setHostMode
            )

            if (mediaState != null && mediaState.playbackState != MediaStateData.PlaybackStateValue.None)
                MediaStatusCard(mediaState, serviceController)

            SettingsGroup(stringResource(R.string.group_show_on_glass)) {
                val isNotificationsEnabled by settings.notificationsEnabled.observeAsState(false)
                SwitchRow(
                    icon = Icons.Outlined.Notifications,
                    label = stringResource(R.string.lbl_enable_notifications),
                    summary = stringResource(R.string.summary_notifications),
                    checked = isNotificationsEnabled,
                    onCheckedChange = settings::setNotificationsEnabled
                )
                ActionRow(
                    icon = Icons.Outlined.Tune,
                    label = stringResource(R.string.title_notification_filters),
                    summary = stringResource(R.string.summary_notification_filters),
                    onClick = { navController?.navigate(AppRoute.FilterList.route) }
                )
                val isGPSEnabled by settings.isGPSEnabled.observeAsState(false)
                SwitchRow(
                    icon = Icons.Outlined.LocationOn,
                    label = stringResource(R.string.lbl_enable_gps),
                    summary = stringResource(R.string.summary_gps),
                    checked = isGPSEnabled,
                    onCheckedChange = settings::setGPSEnabled
                )
                CalendarToggle()
            }

            SettingsGroup(stringResource(R.string.group_voice)) {
                VoiceNavigationToggle()
                AssistantReaderToggle()
                CallsToggle()
                TextsToggle()
                // read again when the dialog closes
                val hasKey = remember(dialog) { Settings(context).youTubeApiKey.isNotEmpty() }
                ActionRow(
                    icon = Icons.Outlined.MusicNote,
                    label = stringResource(R.string.lbl_song_search),
                    summary = stringResource(
                        if (hasKey) R.string.summary_song_search_on else R.string.summary_song_search_off
                    ),
                    onClick = { dialog = Dialog.YouTubeKey }
                )
            }

            SettingsGroup(stringResource(R.string.group_translate)) { TranslateSettings() }

            SettingsGroup(stringResource(R.string.group_wifi)) {
                ActionRow(
                    icon = Icons.Outlined.Wifi,
                    label = stringResource(R.string.lbl_glass_wifi),
                    summary = stringResource(
                        if (connectedDevice != null) R.string.summary_glass_wifi
                        else R.string.summary_glass_wifi_disconnected
                    ),
                    enabled = connectedDevice != null,
                    onClick = { dialog = Dialog.GlassWiFi }
                )
                if (hostMode == Settings.HostMode.WiFi) ActionRow(
                    icon = Icons.Outlined.QrCode2,
                    label = stringResource(R.string.lbl_qr_code),
                    summary = stringResource(R.string.summary_qr_code),
                    onClick = { dialog = Dialog.QrCode }
                )
            }
        }
    }
}

//region Preview
@Composable
private fun PreviewScreen(
    isRunning: Boolean, device: ConnectedDevice?, mode: Settings.HostMode, isDark: Boolean = false
) = AnotherGlassTheme(isDark) {
    MainScreen(
        null,
        object : SettingsController() {
            override val isServiceRunning: LiveData<Boolean> = MutableLiveData(isRunning)
            override val hostMode: LiveData<Settings.HostMode> = MutableLiveData(mode)
            override fun setServiceRunning(checked: Boolean) = Unit
            override fun setHostMode(mode: Settings.HostMode) = Unit
            override fun setGPSEnabled(enabled: Boolean) = Unit
            override fun setNotificationsEnabled(enabled: Boolean) = Unit
        },
        object : IServiceController {
            override val connectedDevice: StateFlow<ConnectedDevice?> = MutableStateFlow(device)
            override val mediaState: StateFlow<MediaStateData?> =
                MutableStateFlow(if (device == null) null else mockMediaState())

            override fun startService() = Unit
            override fun stopService() = Unit
            override fun sendMediaCommand(command: MediaCommandData) = Unit
            override fun send(message: RPCMessage) = Unit
        },
    )
}

private fun previewDevice() = ConnectedDevice(
    MutableStateFlow("Glass"), MutableStateFlow(BatteryStatusData(75, true))
)

@Preview
@Composable
fun MainScreenConnectedPreview() = PreviewScreen(true, previewDevice(), Settings.HostMode.Bluetooth)

@Preview
@Composable
fun MainScreenDarkPreview() = PreviewScreen(true, previewDevice(), Settings.HostMode.Bluetooth, true)

@Preview
@Composable
fun MainScreenWaitingPreview() = PreviewScreen(true, null, Settings.HostMode.WiFi)

@Preview
@Composable
fun MainScreenOffPreview() = PreviewScreen(false, null, Settings.HostMode.Bluetooth)
//endregion
