package com.damn.anotherglass.ui.notifications.editfilter

import android.annotation.SuppressLint
import android.app.Application
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.FilterAlt
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import androidx.navigation.NavController
import com.damn.anotherglass.R
import com.damn.anotherglass.extensions.notifications.filter.ConditionType
import com.damn.anotherglass.extensions.notifications.filter.FilterAction
import com.damn.anotherglass.extensions.notifications.filter.FilterConditionItem
import com.damn.anotherglass.extensions.notifications.filter.IFilterRepository
import com.damn.anotherglass.extensions.notifications.filter.from
import com.damn.anotherglass.ui.AppRoute
import com.damn.anotherglass.ui.mainscreen.widgets.SectionCard
import com.damn.anotherglass.ui.mainscreen.widgets.SwitchRow
import com.damn.anotherglass.ui.notifications.BackTopAppBar
import com.damn.anotherglass.ui.theme.AnotherGlassTheme

@OptIn(ExperimentalMaterial3Api::class) // For TopAppBar, etc.
@Composable
fun FilterEditScreen(
    navController: NavController?,
    viewModel: FilterEditViewModel
) {
    val filterName by viewModel.filterName
    val isFilterEnabled by viewModel.isFilterEnabled
    val matchAllConditions by viewModel.matchAllConditions
    // conditions is a SnapshotStateList, observed directly
    val currentAction by viewModel.filterAction // Get current action

    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            BackTopAppBar(
                stringResource(
                    if (viewModel.filterId.value == null) R.string.title_create_filter
                    else R.string.title_edit_filter
                ), navController, scrollBehavior
            ) {
                TextButton(onClick = {
                    viewModel.saveFilter {
                        navController?.popBackStack() // Navigate back after saving
                    }
                }) { Text(stringResource(R.string.btn_save)) }
            }
        }
    ) { paddingValues ->
        LazyColumn(
            modifier = Modifier
                .padding(paddingValues)
                .imePadding()
                .fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                OutlinedTextField(
                    value = filterName,
                    onValueChange = { viewModel.filterName.value = it },
                    label = { Text(stringResource(R.string.lbl_filter_name)) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
            }

            item {
                OutlinedTextField(
                    value = viewModel.packageName.value,
                    onValueChange = { viewModel.packageName.value = it },
                    label = { Text(stringResource(R.string.lbl_filter_package)) },
                    supportingText = { Text(stringResource(R.string.summary_filter_package)) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    placeholder = { Text("com.google.android.gm") }
                )
            }

            item {
                Choice(
                    label = stringResource(R.string.lbl_filter_action),
                    options = viewModel.availableFilterActions,
                    selected = currentAction,
                    name = { it.toDisplayString() },
                    onSelect = { viewModel.filterAction.value = it }
                )
            }

            item {
                SectionCard {
                    SwitchRow(
                        icon = Icons.Outlined.FilterAlt,
                        label = stringResource(R.string.lbl_filter_enabled),
                        checked = isFilterEnabled,
                        onCheckedChange = { viewModel.isFilterEnabled.value = it }
                    )
                }
            }

            item {
                Text(
                    stringResource(R.string.title_conditions),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(start = 16.dp, top = 12.dp)
                )
            }

            if (viewModel.conditions.isEmpty()) {
                item {
                    Text(
                        stringResource(R.string.msg_no_conditions),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )
                }
            } else {
                // it makes no difference for one
                if (viewModel.conditions.size > 1) item {
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                        listOf(true to R.string.match_all, false to R.string.match_any)
                            .forEachIndexed { index, (value, label) ->
                                SegmentedButton(
                                    selected = matchAllConditions == value,
                                    onClick = { viewModel.matchAllConditions.value = value },
                                    shape = SegmentedButtonDefaults.itemShape(index, 2)
                                ) { Text(stringResource(label)) }
                            }
                    }
                }
                itemsIndexed(
                    viewModel.conditions,
                    key = { _, item -> item.id }) { index, conditionItem ->
                    ConditionEditItemView(
                        conditionItem = conditionItem.condition,
                        availableTypes = viewModel.availableConditionTypes,
                        onTypeChange = { newType -> viewModel.updateConditionType(index, newType) },
                        onValueChange = { newValue -> viewModel.updateConditionValue(index, newValue) },
                        onRemove = { viewModel.removeCondition(conditionItem) }
                    )
                }
            }

            item {
                TextButton(onClick = { viewModel.addCondition() }) {
                    Icon(Icons.Filled.Add, contentDescription = null)
                    Text(stringResource(R.string.btn_add_condition), Modifier.padding(start = 8.dp))
                }
            }
        }
    }
}

// Preview
@SuppressLint("ViewModelConstructorInComposable")
@Preview(showBackground = true, device = "id:pixel_4")
@Composable
fun FilterEditScreenPreview_NewFilter() {
    // In a real preview with ViewModel, you'd use a Hilt preview ViewModel or mock SavedStateHandle
    val app = Application()//LocalContext.current.applicationContext as Application
    val previewViewModel = FilterEditViewModel(
        savedStateHandle = SavedStateHandle(),
        filterRepository = IFilterRepository.Companion.from(app)
    )
    // Simulate pre-fill from notification
    previewViewModel.conditions.add(
        FilterConditionVM(
            id = previewViewModel.conditions.size.toString(),
            FilterConditionItem(
                type = ConditionType.TITLE_CONTAINS,
                value = "Important News"
            )
        )

    )
    previewViewModel.conditions.add(
        FilterConditionVM(
            id = previewViewModel.conditions.size.toString(),
            FilterConditionItem(
                type = ConditionType.TEXT_CONTAINS,
                value = "Order Confirmation"
            )
        )
    )
    previewViewModel.filterName.value = "Filter from News"

    AnotherGlassTheme {
        FilterEditScreen(navController = null, viewModel = previewViewModel)
    }
}

@SuppressLint("ViewModelConstructorInComposable")
@Preview(showBackground = true)
@Composable
fun FilterEditScreenPreview_ExistingFilter() {
    val app = Application()
    val previewViewModel =
        FilterEditViewModel(
            savedStateHandle = SavedStateHandle().apply {
                set(
                    AppRoute.FilterEditScreen.FILTER_EDIT_ARG_FILTER_ID,
                    "some-existing-id"
                ) // Simulate loading existing
            },
            filterRepository = IFilterRepository.Companion.from(app)
        )
    // Manually set some state as if loaded
    previewViewModel.filterId.value = "some-existing-id"
    previewViewModel.filterName.value = "My Old Important Filter"
    previewViewModel.isFilterEnabled.value = false
    previewViewModel.matchAllConditions.value = false // OR
    previewViewModel.conditions.add(
        FilterConditionVM(
            id = previewViewModel.conditions.size.toString(),
            FilterConditionItem(
                type = ConditionType.TEXT_CONTAINS,
                value = "urgent"
            )
        )
    )
    previewViewModel.conditions.add(
        FilterConditionVM(
            id = previewViewModel.conditions.size.toString(),
            FilterConditionItem(
                type = ConditionType.IS_ONGOING_EQUALS,
                value = "true"
            )
        )
    )

    AnotherGlassTheme { // Replace with your actual theme
        FilterEditScreen(navController = null, viewModel = previewViewModel)
    }
}

@Composable
fun FilterAction.toDisplayString(): String = when (this) {
    FilterAction.BLOCK -> stringResource(R.string.filter_action_block)
    FilterAction.ALLOW_WITH_NOTIFICATION -> stringResource(R.string.filter_action_allow_with_notification)
    FilterAction.ALLOW_SILENTLY -> stringResource(R.string.filter_action_allow_silently)
}