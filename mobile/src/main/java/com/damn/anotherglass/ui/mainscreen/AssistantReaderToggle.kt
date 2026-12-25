package com.damn.anotherglass.ui.mainscreen

import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.damn.anotherglass.R
import com.damn.anotherglass.extensions.assistant.AssistantReader
import com.damn.anotherglass.ui.mainscreen.widgets.SwitchRow

/** It can only be changed in the accessibility settings of the phone. */
@Composable
fun AssistantReaderToggle() {
    val context = LocalContext.current
    var enabled by remember { mutableStateOf(AssistantReader.isEnabled(context)) }
    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { enabled = AssistantReader.isEnabled(context) }
    SwitchRow(
        icon = Icons.Outlined.AutoAwesome,
        label = stringResource(R.string.lbl_assistant_reader),
        summary = stringResource(R.string.summary_assistant_reader),
        checked = enabled,
        onCheckedChange = { launcher.launch(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) })
}
