package com.splitmate.app

import android.net.ConnectivityManager
import android.net.Network
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.splitmate.app.data.Repository
import com.splitmate.app.drive.DriveSync
import com.splitmate.app.drive.SyncManager
import com.splitmate.app.ui.screens.AddExpenseSheet
import com.splitmate.app.ui.screens.ChatsScreen
import com.splitmate.app.ui.screens.HistoryScreen
import com.splitmate.app.ui.screens.HomeScreen
import com.splitmate.app.ui.screens.PeopleScreen
import com.splitmate.app.ui.screens.SettingsScreen
import com.splitmate.app.ui.theme.SplitMateTheme

private enum class Tab(val label: String, val icon: ImageVector) {
    HOME("Ledger", Icons.Rounded.ReceiptLong),
    CHATS("Chats", Icons.Rounded.Forum),
    HISTORY("History", Icons.Rounded.History),
    PEOPLE("People", Icons.Rounded.Group),
    SETTINGS("Settings", Icons.Rounded.Settings)
}

class MainActivity : ComponentActivity() {

    private var networkCallback: ConnectivityManager.NetworkCallback? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Repository.init(applicationContext)
        Repository.currentUserEmail = DriveSync.signedInEmail(this)
        Repository.ensureSelfPerson()

        // Firebase (chat + push) — no-op until FirebaseConfig is filled in.
        com.splitmate.app.firebase.FirebaseConfig.init(applicationContext)
        if (com.splitmate.app.firebase.FirebaseConfig.isConfigured) {
            com.splitmate.app.firebase.FirebaseHub.ensureSignedIn {
                com.splitmate.app.firebase.FirebaseHub.subscribePush()
            }
            // Android 13+ needs runtime permission to show notifications.
            if (android.os.Build.VERSION.SDK_INT >= 33 &&
                checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) !=
                android.content.pm.PackageManager.PERMISSION_GRANTED
            ) {
                requestPermissions(
                    arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 100
                )
            }
        }

        // Auto-sync whenever the phone (re)gains connectivity (wifi or data).
        val cm = getSystemService(ConnectivityManager::class.java)
        networkCallback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                SyncManager.requestSync(applicationContext)
            }
        }
        runCatching { cm.registerDefaultNetworkCallback(networkCallback!!) }

        setContent {
            SplitMateTheme {
                SplitMateApp()
            }
        }
    }

    override fun onStart() {
        super.onStart()
        // Pull remote changes every few seconds while the app is on screen so
        // other phones' entries and chat messages appear without manual sync.
        SyncManager.startPolling(applicationContext)
    }

    override fun onStop() {
        SyncManager.stopPolling()
        super.onStop()
    }

    override fun onDestroy() {
        networkCallback?.let {
            runCatching {
                getSystemService(ConnectivityManager::class.java).unregisterNetworkCallback(it)
            }
        }
        super.onDestroy()
    }
}

@Composable
private fun SplitMateApp() {
    var tab by remember { mutableStateOf(Tab.HOME) }
    var showAddSheet by remember { mutableStateOf(false) }
    val hasPeople = Repository.visiblePeople.isNotEmpty()

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                Tab.entries.forEach { t ->
                    NavigationBarItem(
                        selected = tab == t,
                        onClick = { tab = t },
                        icon = { Icon(t.icon, contentDescription = null) },
                        label = { Text(t.label) }
                    )
                }
            }
        },
        floatingActionButton = {
            if (tab == Tab.HOME && hasPeople) {
                ExtendedFloatingActionButton(
                    onClick = { showAddSheet = true },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    icon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                    text = { Text("Expense") }
                )
            }
        }
    ) { innerPadding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            Text(
                text = "SplitMate",
                style = MaterialTheme.typography.headlineMedium,
                modifier = Modifier.padding(start = 20.dp, top = 14.dp, bottom = 2.dp)
            )
            when (tab) {
                Tab.HOME -> HomeScreen()
                Tab.CHATS -> ChatsScreen()
                Tab.HISTORY -> HistoryScreen()
                Tab.PEOPLE -> PeopleScreen()
                Tab.SETTINGS -> SettingsScreen()
            }
        }
    }

    if (showAddSheet) {
        AddExpenseSheet(onDismiss = { showAddSheet = false })
    }
}
