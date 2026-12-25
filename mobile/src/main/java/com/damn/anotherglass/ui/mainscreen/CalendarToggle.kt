package com.damn.anotherglass.ui.mainscreen

import android.Manifest
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.damn.anotherglass.R
import com.damn.anotherglass.core.Settings
import com.damn.anotherglass.extensions.calendar.CalendarExtension
import com.damn.anotherglass.ui.mainscreen.widgets.SwitchRow

/** Glass asks for the calendar when it is needed, so this doesn't have to start anything. */
@Composable
fun CalendarToggle() {
    val context = LocalContext.current
    val settings = remember { Settings(context) }
    var enabled by remember {
        mutableStateOf(settings.isCalendarEnabled && CalendarExtension.hasPermission(context))
    }

    fun set(value: Boolean) {
        settings.isCalendarEnabled = value
        enabled = value
    }

    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        set(isGranted)
        // Android doesn't ask again after it was denied twice
        if (!isGranted) Toast.makeText(context, R.string.msg_no_calendar_permission, Toast.LENGTH_LONG).show()
    }
    SwitchRow(
        icon = Icons.Outlined.CalendarToday,
        label = stringResource(R.string.lbl_calendar),
        summary = stringResource(R.string.summary_calendar),
        checked = enabled,
        onCheckedChange = {
            if (it && !CalendarExtension.hasPermission(context))
                launcher.launch(Manifest.permission.READ_CALENDAR)
            else set(it)
        })
}
