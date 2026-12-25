package com.damn.anotherglass.ui.mainscreen

import android.content.Context
import android.net.wifi.WifiManager
import android.text.format.Formatter
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.damn.anotherglass.R
import com.damn.anotherglass.shared.wifi.WiFiConfiguration
import com.damn.anotherglass.ui.mainscreen.widgets.SecretField
import com.damn.anotherglass.ui.theme.AnotherGlassTheme
import com.damn.anotherglass.utility.QR2

/** Tells Glass to join a WiFi network. */
@Composable
fun GlassWiFiDialog(onConnect: (WiFiConfiguration) -> Unit, onClose: () -> Unit) {
    // plain remember: the password must not end up in the saved instance state
    var name by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.lbl_glass_wifi)) },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.verticalScroll(rememberScrollState())
            ) {
                Text(stringResource(R.string.msg_glass_wifi))
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.lbl_ssid)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Text),
                    modifier = Modifier.fillMaxWidth()
                )
                SecretField(
                    value = password,
                    onValueChange = { password = it },
                    label = stringResource(R.string.lbl_password),
                    supportingText = stringResource(R.string.msg_glass_wifi_open)
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = name.isNotEmpty(),
                onClick = {
                    onConnect(WiFiConfiguration(name, password))
                    onClose()
                }) { Text(stringResource(R.string.btn_connect)) }
        },
        dismissButton = {
            TextButton(onClick = onClose) { Text(stringResource(android.R.string.cancel)) }
        }
    )
}

/** The address of the phone, Glass scans it. */
@Composable
fun QrCodeDialog(onClose: () -> Unit) {
    val context = LocalContext.current
    val address = remember { wifiAddress(context) }
    // todo: add device name to QR code data, in format "xxx.xxx.xxx.xxx|Device Name"
    val code = remember(address) { address?.let { QR2.generateBitmap(it, 400).asImageBitmap() } }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.title_qr_code)) },
        text = {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.verticalScroll(rememberScrollState())
            ) {
                if (address == null || code == null) return@Column Text(stringResource(R.string.msg_no_wifi))
                Text(stringResource(R.string.msg_qr_code))
                Image(
                    code,
                    contentDescription = address,
                    filterQuality = FilterQuality.None,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(1f)
                        .clip(MaterialTheme.shapes.medium)
                        .background(Color.White) // also in the dark theme
                        .padding(8.dp)
                )
                Text(address, style = MaterialTheme.typography.titleMedium)
            }
        },
        confirmButton = {
            TextButton(onClick = onClose) { Text(stringResource(R.string.btn_done)) }
        }
    )
}

/** null if there is no WiFi */
private fun wifiAddress(context: Context): String? {
    val manager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
    @Suppress("DEPRECATION")
    val address = manager.connectionInfo.ipAddress
    @Suppress("DEPRECATION")
    return if (address == 0) null else Formatter.formatIpAddress(address)
}

@Preview
@Composable
fun GlassWiFiDialogPreview() = AnotherGlassTheme { GlassWiFiDialog({}, {}) }

@Preview
@Composable
fun QrCodeDialogPreview() = AnotherGlassTheme { QrCodeDialog {} }
