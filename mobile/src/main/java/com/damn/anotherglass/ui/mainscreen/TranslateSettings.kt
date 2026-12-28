package com.damn.anotherglass.ui.mainscreen

import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.damn.anotherglass.R
import com.damn.anotherglass.core.Settings
import com.damn.anotherglass.extensions.translate.LanguageModels
import com.damn.anotherglass.extensions.translate.Languages
import com.damn.anotherglass.ui.mainscreen.widgets.ActionRow
import com.damn.anotherglass.ui.theme.AnotherGlassTheme

private enum class Choice { From, To }

/** Glass starts the translation, so there is nothing to turn on here. */
@Composable
fun TranslateSettings() {
    val context = LocalContext.current
    val resources = LocalResources.current
    val settings = remember { Settings(context) }
    var from by remember { mutableStateOf(settings.translateFrom) }
    var to by remember { mutableStateOf(settings.translateTo) }
    var choice by rememberSaveable { mutableStateOf<Choice?>(null) }

    val anyLanguage = stringResource(R.string.translate_any)
    val phoneLanguage = stringResource(R.string.translate_phone_language, Languages.name(Languages.ofPhone()))

    ActionRow(
        icon = Icons.Outlined.Translate,
        label = stringResource(R.string.lbl_translate_from),
        summary = if (from.isEmpty()) anyLanguage else Languages.name(from),
        onClick = { choice = Choice.From }
    )
    ActionRow(
        icon = Icons.Outlined.Language,
        label = stringResource(R.string.lbl_translate_to),
        summary = if (to.isEmpty()) phoneLanguage else Languages.name(to),
        onClick = { choice = Choice.To }
    )

    if (choice == null) return
    val downloaded by LanguageModels.downloaded.collectAsState()
    val downloading by LanguageModels.downloading.collectAsState()
    LaunchedEffect(Unit) {
        // no Google Play services: the list still works, there is just nothing on the phone
        runCatching { LanguageModels.refresh() }
    }
    val isFrom = choice == Choice.From
    LanguageDialog(
        title = stringResource(if (isFrom) R.string.title_translate_from else R.string.title_translate_to),
        automatic = if (isFrom) anyLanguage else phoneLanguage,
        languages = if (isFrom) Languages.readable else Languages.all,
        selected = if (isFrom) from else to,
        downloaded = downloaded,
        downloading = downloading,
        onSelect = {
            if (isFrom) {
                settings.translateFrom = it
                from = it
            } else {
                settings.translateTo = it
                to = it
            }
        },
        onDownload = { language ->
            LanguageModels.download(context, language) {
                Toast.makeText(
                    context.applicationContext,
                    resources.getString(R.string.msg_download_failed, Languages.name(language)),
                    Toast.LENGTH_LONG
                ).show()
            }
        },
        onDelete = LanguageModels::delete,
        onClose = { choice = null }
    )
}

/** An empty language is the [automatic] one. [downloaded] is null while it isn't known. */
@Composable
private fun LanguageDialog(
    title: String,
    automatic: String,
    languages: List<String>,
    selected: String,
    downloaded: Set<String>?,
    downloading: Set<String>,
    onSelect: (String) -> Unit,
    onDownload: (String) -> Unit,
    onDelete: (String) -> Unit,
    onClose: () -> Unit
) = AlertDialog(
    onDismissRequest = onClose,
    title = { Text(title) },
    text = {
        LazyColumn(state = rememberLazyListState((languages.indexOf(selected) + 1).coerceAtLeast(0))) {
            item {
                Text(
                    stringResource(R.string.msg_translate_languages),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(bottom = 8.dp)
                )
                LanguageRow(automatic, null, selected.isEmpty(), { onSelect("") }) {}
            }
            items(languages) { language ->
                val name = Languages.name(language)
                val isDownloading = language in downloading
                val isDownloaded = downloaded != null && language in downloaded
                LanguageRow(
                    name,
                    when {
                        isDownloading -> stringResource(R.string.translate_downloading)
                        isDownloaded -> stringResource(R.string.translate_downloaded)
                        else -> null
                    },
                    language == selected,
                    { onSelect(language) }
                ) {
                    when {
                        isDownloading -> CircularProgressIndicator(Modifier.padding(12.dp).size(24.dp))
                        // a part of the translator
                        downloaded == null || language == Languages.ENGLISH -> Unit
                        isDownloaded -> IconButton(onClick = { onDelete(language) }) {
                            Icon(Icons.Outlined.Delete, stringResource(R.string.btn_delete_language, name))
                        }
                        else -> IconButton(onClick = { onDownload(language) }) {
                            Icon(Icons.Outlined.Download, stringResource(R.string.btn_download_language, name))
                        }
                    }
                }
            }
        }
    },
    confirmButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.btn_done)) } }
)

@Composable
private fun LanguageRow(
    name: String,
    state: String?,
    isSelected: Boolean,
    onClick: () -> Unit,
    button: @Composable () -> Unit
) = Row(
    verticalAlignment = Alignment.CenterVertically,
    modifier = Modifier.fillMaxWidth()
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .weight(1f)
            .selectable(isSelected, role = Role.RadioButton, onClick = onClick)
            .heightIn(min = 56.dp)
    ) {
        RadioButton(isSelected, onClick = null)
        Column(Modifier.padding(start = 16.dp)) {
            Text(name, style = MaterialTheme.typography.bodyLarge)
            if (state != null) Text(state, style = MaterialTheme.typography.bodySmall)
        }
    }
    button()
}

@Preview
@Composable
fun LanguageDialogPreview() = AnotherGlassTheme {
    LanguageDialog(
        "Translate from", "Detect the language", listOf("en", "fr", "de", "ja", "es"), "fr",
        setOf("en", "fr"), setOf("ja"), {}, {}, {}, {}
    )
}
