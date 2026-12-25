package com.damn.anotherglass.ui.notifications.history

import android.annotation.SuppressLint
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.damn.anotherglass.R
import com.damn.anotherglass.shared.notifications.NotificationData
import com.damn.anotherglass.ui.notifications.BackTopAppBar
import com.damn.anotherglass.ui.notifications.EmptyState
import com.damn.anotherglass.ui.theme.AnotherGlassTheme
import com.damn.anotherglass.utility.AndroidAppDetailsProvider
import com.damn.anotherglass.utility.AppDetails

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotificationHistoryScreen(
    navController: NavController?,
    viewModel: NotificationHistoryViewModel
) {
    val historyItems by viewModel.historyItems.collectAsState()

    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            BackTopAppBar(
                stringResource(R.string.title_notification_history), navController, scrollBehavior
            ) {
                IconButton(onClick = { viewModel.loadHistory() }) {
                    Icon(Icons.Filled.Refresh, contentDescription = stringResource(R.string.btn_refresh))
                }
                IconButton(enabled = historyItems.isNotEmpty(), onClick = { viewModel.cleanHistory() }) {
                    Icon(Icons.Outlined.Delete, contentDescription = stringResource(R.string.btn_clear_history))
                }
            }
        }
    ) { paddingValues ->
        if (historyItems.isEmpty()) EmptyState(
            Icons.Filled.History,
            stringResource(R.string.title_no_history),
            stringResource(R.string.msg_no_history),
            Modifier.padding(paddingValues)
        ) else LazyColumn(
            modifier = Modifier
                .padding(paddingValues)
                .fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(
                historyItems,
                key = { it.notification.id.toString() + it.notification.postedTime }) { item -> // Key needs to be unique enough
                NotificationHistoryItemView(
                    notification = item.notification,
                    appDetails = item.appDetails,
                    formattedTime = viewModel.formatTimestamp(item.notification.postedTime),
                    onCreateFilter = {
                        // Pass the original notification ID (sbn.id)
                        viewModel.onCreateFilterFromNotification(item.notification.id, navController)
                    }
                )
            }
        }
    }
}

internal fun createNotificationData(
    action: NotificationData.Action,
    id: Int,
    packageName: String, // Nullable to match potential usage
    postedTime: Long,
    isOngoing: Boolean,
    title: String,
    text: String,
    tickerText: String
) = NotificationData().apply {
    this.action = action
    this.id = id
    this.packageName = packageName
    this.postedTime = postedTime
    this.isOngoing = isOngoing
    this.title = title
    this.text = text
    this.tickerText = tickerText
}

@SuppressLint("ViewModelConstructorInComposable")
@Preview(showBackground = true)
@Composable
fun NotificationHistoryScreenPreview() {
    // Mock NavController for preview
    val mockNavController = null // Or a PreviewNavController if you have one

    // Sample data for previewing
    val sampleNotifications = listOf(
        NotificationHistoryItem(
            createNotificationData(
                NotificationData.Action.Posted,
                1,
                "com.app.chat",
                System.currentTimeMillis() - 10000,
                false,
                "New Message from Alice",
                "Hey, are you free for dinner tonight? Let me know what you think!",
                "Alice: Hey there!"
            ),
            AppDetails("Chat App", null)
        ),
        NotificationHistoryItem(
            createNotificationData(
                NotificationData.Action.Posted,
                2,
                "com.app.work",
                System.currentTimeMillis() - 60000,
                true,
                "Project Update: Task Overdue",
                "Task 'Finalize Report' is now overdue. Please update its status or complete it as soon as possible.",
                "Work: Task Overdue"
            ),
            AppDetails("Work App", null)
        )
    )

    // A Preview ViewModel or direct data for the preview
    val previewViewModel =
        NotificationHistoryViewModel(AndroidAppDetailsProvider(LocalContext.current)) // In a real preview, you might mock its state
    previewViewModel.setHistoryItems(sampleNotifications) // Directly set for preview

    AnotherGlassTheme {
        NotificationHistoryScreen(navController = mockNavController, viewModel = previewViewModel)
    }
}
