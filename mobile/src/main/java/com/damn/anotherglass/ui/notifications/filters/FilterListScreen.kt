package com.damn.anotherglass.ui.notifications.filters

import android.annotation.SuppressLint
import android.app.Application
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.outlined.FilterAlt
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.damn.anotherglass.R
import com.damn.anotherglass.extensions.notifications.filter.ConditionType
import com.damn.anotherglass.extensions.notifications.filter.FilterAction
import com.damn.anotherglass.extensions.notifications.filter.FilterConditionItem
import com.damn.anotherglass.extensions.notifications.filter.IFilterRepository
import com.damn.anotherglass.extensions.notifications.filter.IImportExportController
import com.damn.anotherglass.extensions.notifications.filter.NotificationFilter
import com.damn.anotherglass.ui.AppRoute
import com.damn.anotherglass.ui.mainscreen.widgets.DropDownMenuItem
import com.damn.anotherglass.ui.mainscreen.widgets.SectionCard
import com.damn.anotherglass.ui.mainscreen.widgets.SwitchRow
import com.damn.anotherglass.ui.mainscreen.widgets.TopAppBarDropdownMenu
import com.damn.anotherglass.ui.notifications.BackTopAppBar
import com.damn.anotherglass.ui.notifications.EmptyState
import com.damn.anotherglass.ui.theme.AnotherGlassTheme
import com.damn.anotherglass.utility.AndroidAppDetailsProvider
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FilterListScreen(
    navController: NavController?,
    viewModel: FilterListViewModel,
    importExportController: IImportExportController? = null
) {
    val filters by viewModel.filters.collectAsState()
    val isMediaIgnored by viewModel.isMediaNotificationsIgnored.collectAsState()

    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            BackTopAppBar(
                stringResource(R.string.title_notification_filters), navController, scrollBehavior
            ) {
                IconButton(onClick = {
                    navController?.navigate(AppRoute.NotificationHistory.route)
                }) {
                    Icon(
                        Icons.Filled.History,
                        contentDescription = stringResource(R.string.title_notification_history)
                    )
                }
                TopAppBarDropdownMenu(
                    listOf(
                        DropDownMenuItem(stringResource(R.string.btn_import)) { importExportController?.import() },
                        DropDownMenuItem(stringResource(R.string.btn_export)) { importExportController?.export() }
                    )
                )
            }
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                text = { Text(stringResource(R.string.btn_add_filter)) },
                // screen readers only get this one
                icon = { Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.btn_add_filter)) },
                onClick = {
                    navController?.navigate(AppRoute.FilterEditScreen.buildFilterEditRoute())
                }
            )
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .padding(paddingValues)
                .fillMaxSize()
        ) {
            SectionCard(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                SwitchRow(
                    icon = Icons.Outlined.MusicNote,
                    label = stringResource(R.string.lbl_ignore_media_notifications),
                    summary = stringResource(R.string.summary_ignore_media_notifications),
                    checked = isMediaIgnored,
                    onCheckedChange = { viewModel.setMediaNotificationsIgnored(it) }
                )
            }

            if (filters.isEmpty()) {
                EmptyState(
                    Icons.Outlined.FilterAlt,
                    stringResource(R.string.title_no_filters),
                    stringResource(R.string.msg_no_filters),
                    Modifier.padding(bottom = 72.dp) // the button
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    // the button doesn't cover the last one
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(filters, key = { it.id }) { filterItem ->
                        FilterCard(
                            filterItem = filterItem,
                            onEdit = {
                                navController?.navigate(
                                    AppRoute.FilterEditScreen.buildFilterEditRoute(
                                        filterId = filterItem.id
                                    )
                                )
                            },
                            onDelete = { viewModel.deleteFilter(filterItem.id) },
                            onToggleEnabled = {
                                viewModel.toggleFilterEnabled(
                                    filterItem.id,
                                    filterItem.isEnabled
                                )
                            }
                        )
                    }
                }
            }
        }
    }
}

// --- Preview ---
@OptIn(ExperimentalMaterial3Api::class)
@SuppressLint("ViewModelConstructorInComposable")
@Preview(showBackground = true)
@Composable
fun FilterListScreenPreview_WithItems() {
    val sampleFilters = listOf(
        NotificationFilter(
            id = "1",
            name = "Chat messages",
            isEnabled = true,
            conditions = listOf(
                FilterConditionItem(
                    type = ConditionType.TITLE_CONTAINS,
                    value = "Telegram"
                ),
                FilterConditionItem(
                    type = ConditionType.IS_ONGOING_EQUALS,
                    value = "false"
                )
            ),
            action = FilterAction.ALLOW_WITH_NOTIFICATION
        ),
        NotificationFilter(
            id = "2",
            name = "Downloads",
            isEnabled = false,
            conditions = listOf(
                FilterConditionItem(
                    type = ConditionType.TITLE_CONTAINS,
                    value = "Download"
                )
            ),
            action = FilterAction.ALLOW_SILENTLY
        ),
        NotificationFilter(
            id = "3",
            name = "Promotions",
            isEnabled = true,
            conditions = listOf(
                FilterConditionItem(
                    type = ConditionType.TEXT_CONTAINS,
                    value = "sale"
                )
            ),
            action = FilterAction.BLOCK
        )
    )

    val previewViewModel = FilterListViewModel(
        appDetailsProvider = AndroidAppDetailsProvider(Application()),
        filterRepository = object : IFilterRepository {
            override fun getFiltersFlow(): Flow<List<NotificationFilter>> =
                MutableStateFlow(sampleFilters) // Mocking repository response

            override suspend fun saveFilters(filters: List<NotificationFilter>) = Unit
            override suspend fun addFilter(newFilter: NotificationFilter) = Unit
            override suspend fun updateFilter(updatedFilter: NotificationFilter) = Unit
            override suspend fun deleteFilter(filterId: String) = Unit
        }
    )

    AnotherGlassTheme {
        FilterListScreen(
            navController = null,
            viewModel = previewViewModel
        )
    }
}

@SuppressLint("ViewModelConstructorInComposable")
@OptIn(ExperimentalMaterial3Api::class)
@Preview(showBackground = true)
@Composable
fun FilterListScreenPreview_Empty() {
    val previewViewModel = FilterListViewModel(
        appDetailsProvider = AndroidAppDetailsProvider(Application()),
        filterRepository = object : IFilterRepository {
            override fun getFiltersFlow(): Flow<List<NotificationFilter>> =
                MutableStateFlow(emptyList()) // Mocking repository response

            override suspend fun saveFilters(filters: List<NotificationFilter>) = Unit
            override suspend fun addFilter(newFilter: NotificationFilter) = Unit
            override suspend fun updateFilter(updatedFilter: NotificationFilter) = Unit
            override suspend fun deleteFilter(filterId: String) = Unit
        }
    )

    AnotherGlassTheme {
        FilterListScreen(
            navController = null,
            viewModel = previewViewModel
        )
    }
}
