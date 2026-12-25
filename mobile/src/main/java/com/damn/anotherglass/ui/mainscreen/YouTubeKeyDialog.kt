package com.damn.anotherglass.ui.mainscreen

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.damn.anotherglass.R
import com.damn.anotherglass.core.Settings
import com.damn.anotherglass.extensions.voice.YouTubeSearch
import com.damn.anotherglass.ui.mainscreen.widgets.SecretField
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException

private const val GET_KEY_URL =
    "https://console.cloud.google.com/apis/library/youtube.googleapis.com"

/** Lets the user add their own key, needed to find songs by name. */
@Composable
fun YouTubeKeyDialog(onClose: () -> Unit) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val settings = remember { Settings(context) }

    // plain remember: the key must not end up in the saved instance state
    var key by remember { mutableStateOf(settings.youTubeApiKey) }
    var checking by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    fun save(message: Int) {
        settings.youTubeApiKey = key
        Toast.makeText(context, message, Toast.LENGTH_LONG).show()
        onClose()
    }

    fun checkAndSave() {
        if (key.isEmpty()) return save(R.string.msg_youtube_key_removed)
        checking = true
        error = null
        scope.launch {
            try {
                withContext(Dispatchers.IO) { YouTubeSearch.checkKey(key) }
                save(R.string.msg_youtube_key_saved)
            } catch (e: YouTubeSearch.ApiException) {
                error = resources.getString(R.string.msg_youtube_key_rejected, e.message)
            } catch (_: IOException) {
                save(R.string.msg_youtube_key_unchecked)
            } finally {
                checking = false
            }
        }
    }

    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.title_youtube_key)) },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.verticalScroll(rememberScrollState())
            ) {
                Text(stringResource(R.string.msg_youtube_key))
                SecretField(
                    value = key,
                    // keys have no spaces, but copied text often does
                    onValueChange = { text -> key = text.filter { it in '!'..'~' }; error = null },
                    label = stringResource(R.string.title_youtube_key),
                    supportingText = if (checking) stringResource(R.string.msg_youtube_key_checking) else error,
                    enabled = !checking,
                    isError = error != null
                )
                TextButton(onClick = {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(GET_KEY_URL)))
                }) { Text(stringResource(R.string.btn_get_youtube_key)) }
            }
        },
        confirmButton = {
            TextButton(onClick = ::checkAndSave, enabled = !checking) {
                Text(stringResource(R.string.btn_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onClose) { Text(stringResource(android.R.string.cancel)) }
        }
    )
}
