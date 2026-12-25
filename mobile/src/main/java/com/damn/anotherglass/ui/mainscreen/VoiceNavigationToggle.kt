package com.damn.anotherglass.ui.mainscreen

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.damn.anotherglass.R
import com.damn.anotherglass.ui.mainscreen.widgets.SwitchRow

/**
 * Android lets an app in background open another one only if it can display over other apps.
 * It can only be changed in the system settings.
 */
@Composable
fun VoiceNavigationToggle() {
    val context = LocalContext.current
    var enabled by remember { mutableStateOf(Settings.canDrawOverlays(context)) }
    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { enabled = Settings.canDrawOverlays(context) }
    SwitchRow(
        icon = Icons.Outlined.Mic,
        label = stringResource(R.string.lbl_open_apps),
        summary = stringResource(R.string.summary_open_apps),
        checked = enabled,
        onCheckedChange = {
            launcher.launch(
                Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:${context.packageName}")
                )
            )
        })
}
