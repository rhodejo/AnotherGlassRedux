package com.damn.anotherglass.ui.notifications.editfilter

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.damn.anotherglass.R
import com.damn.anotherglass.extensions.notifications.filter.ConditionType
import com.damn.anotherglass.extensions.notifications.filter.FilterConditionItem
import com.damn.anotherglass.ui.mainscreen.widgets.SectionCard
import com.damn.anotherglass.ui.theme.AnotherGlassTheme

@Composable
fun ConditionEditItemView(
    conditionItem: FilterConditionItem,
    availableTypes: List<ConditionType>,
    onTypeChange: (ConditionType) -> Unit,
    onValueChange: (String) -> Unit,
    onRemove: () -> Unit
) = SectionCard {
    Column(
        Modifier.padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) {
                Choice(
                    label = stringResource(R.string.lbl_condition_type),
                    options = availableTypes,
                    selected = conditionItem.type,
                    name = { it.toDisplayString() },
                    onSelect = onTypeChange
                )
            }
            IconButton(onClick = onRemove, modifier = Modifier.padding(start = 4.dp)) {
                Icon(Icons.Outlined.Delete, contentDescription = stringResource(R.string.btn_remove_condition))
            }
        }
        if (conditionItem.type == ConditionType.IS_ONGOING_EQUALS) {
            val isOngoing = conditionItem.value.toBooleanStrictOrNull() ?: false
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .toggleable(isOngoing, role = Role.Switch) { onValueChange(it.toString()) }
            ) {
                Text(
                    stringResource(if (isOngoing) R.string.condition_ongoing_yes else R.string.condition_ongoing_no),
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 16.dp)
                )
                Switch(checked = isOngoing, onCheckedChange = null) // the whole row does it
            }
        } else OutlinedTextField(
            value = conditionItem.value,
            onValueChange = onValueChange,
            label = { Text(stringResource(R.string.lbl_condition_value)) },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true
        )
    }
}

/** A field that opens a list to choose from. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun <T> Choice(
    label: String,
    options: List<T>,
    selected: T,
    name: @Composable (T) -> String,
    onSelect: (T) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
        OutlinedTextField(
            value = name(selected),
            onValueChange = {},
            readOnly = true,
            singleLine = true,
            label = { Text(label) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier = Modifier
                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                .fillMaxWidth()
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach {
                DropdownMenuItem(
                    text = { Text(name(it)) },
                    onClick = {
                        onSelect(it)
                        expanded = false
                    }
                )
            }
        }
    }
}

@Composable
private fun ConditionType.toDisplayString(): String = stringResource(
    when (this) {
        ConditionType.TITLE_CONTAINS -> R.string.condition_title_contains
        ConditionType.TITLE_EQUALS -> R.string.condition_title_equals
        ConditionType.TEXT_CONTAINS -> R.string.condition_text_contains
        ConditionType.TEXT_EQUALS -> R.string.condition_text_equals
        ConditionType.TICKER_TEXT_CONTAINS -> R.string.condition_ticker_contains
        ConditionType.TICKER_TEXT_EQUALS -> R.string.condition_ticker_equals
        ConditionType.IS_ONGOING_EQUALS -> R.string.condition_ongoing
    }
)

@Preview(showBackground = true)
@Composable
fun ConditionEditItemViewPreview() {
    val condition = remember {
        mutableStateOf(
            FilterConditionItem(
                type = ConditionType.TITLE_CONTAINS,
                value = "Hello Preview"
            )
        )
    }
    AnotherGlassTheme {
        ConditionEditItemView(
            conditionItem = condition.value,
            availableTypes = ConditionType.entries,
            onTypeChange = { condition.value = condition.value.copy(type = it) },
            onValueChange = { condition.value = condition.value.copy(value = it) },
            onRemove = {}
        )
    }
}