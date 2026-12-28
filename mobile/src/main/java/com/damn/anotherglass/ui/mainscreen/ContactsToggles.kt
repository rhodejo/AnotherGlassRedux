package com.damn.anotherglass.ui.mainscreen

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Message
import androidx.compose.material.icons.outlined.Call
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.damn.anotherglass.R
import com.damn.anotherglass.core.Settings
import com.damn.anotherglass.extensions.contacts.ContactsExtension
import com.damn.anotherglass.ui.mainscreen.widgets.SwitchRow
import com.damn.anotherglass.utility.hasPermission

@Composable
fun CallsToggle() {
    val context = LocalContext.current
    val settings = remember { Settings(context) }
    PermissionToggle(
        Icons.Outlined.Call, R.string.lbl_calls, R.string.summary_calls,
        ContactsExtension.CALL_PERMISSIONS, settings.isCallsEnabled
    ) { settings.isCallsEnabled = it }
}

@Composable
fun TextsToggle() {
    val context = LocalContext.current
    val settings = remember { Settings(context) }
    PermissionToggle(
        Icons.AutoMirrored.Outlined.Message, R.string.lbl_texts, R.string.summary_texts,
        ContactsExtension.TEXT_PERMISSIONS, settings.isTextsEnabled
    ) { settings.isTextsEnabled = it }
}

/** Nothing has to start: the setting is read when it is needed. */
@Composable
private fun PermissionToggle(
    icon: ImageVector, label: Int, summary: Int, permissions: Array<String>, isEnabled: Boolean,
    onChange: (Boolean) -> Unit
) {
    val context = LocalContext.current
    fun isAllowed() = permissions.all { context.hasPermission(it) }
    var enabled by remember { mutableStateOf(isEnabled && isAllowed()) }

    fun set(value: Boolean) {
        onChange(value)
        enabled = value
    }

    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        set(isAllowed())
        if (!isAllowed()) Toast.makeText(context, R.string.msg_no_contacts_permission, Toast.LENGTH_LONG).show()
    }
    SwitchRow(
        icon = icon,
        label = stringResource(label),
        summary = stringResource(summary),
        checked = enabled,
        onCheckedChange = { if (it && !isAllowed()) launcher.launch(permissions) else set(it) }
    )
}
