package com.splitmate.app.ui.screens

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.common.api.ApiException
import com.splitmate.app.data.Repository
import com.splitmate.app.drive.DriveSync
import com.splitmate.app.model.Role
import com.splitmate.app.model.displayName
import com.splitmate.app.ui.SectionLabel
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun SettingsScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state = Repository.state
    val email = Repository.currentUserEmail
    val role = Repository.myRole
    var syncing by remember { mutableStateOf(false) }
    var linkFileId by remember { mutableStateOf("") }

    fun toast(msg: String) = Toast.makeText(context, msg, Toast.LENGTH_LONG).show()

    fun runSync() {
        if (syncing) return
        syncing = true
        scope.launch {
            val result = DriveSync.sync(context)
            syncing = false
            result.fold(
                onSuccess = { toast("Synced with shared database") },
                onFailure = { toast("Sync failed: ${it.message}") }
            )
        }
    }

    val signInLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        try {
            val account = GoogleSignIn.getSignedInAccountFromIntent(result.data)
                .getResult(ApiException::class.java)
            Repository.currentUserEmail = account.email
            Repository.ensureSelfPerson()
            toast("Signed in as ${account.email}")
        } catch (e: ApiException) {
            toast("Sign-in failed (code ${e.statusCode}). Check the Google Cloud setup in the README.")
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp),
        contentPadding = PaddingValues(bottom = 120.dp)
    ) {
        // ---------------- Account ----------------
        item { SectionLabel("Account") }
        item {
            Card(shape = MaterialTheme.shapes.medium) {
                Column(Modifier.padding(16.dp)) {
                    if (email == null) {
                        Text(
                            "Sign in with Google to join a shared database. " +
                                "Without an account the app runs in local-only mode.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(12.dp))
                        Button(onClick = { signInLauncher.launch(DriveSync.signInIntent(context)) }) {
                            Text("Sign in with Google")
                        }
                    } else {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(email, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "Role: ${role.displayName()}" +
                                        if (state.members.isEmpty()) " (local mode)" else "",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Icon(
                                Icons.Rounded.AdminPanelSettings,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        TextButton(onClick = {
                            DriveSync.signOut(context) {
                                Repository.currentUserEmail = null
                                toast("Signed out")
                            }
                        }) { Text("Sign out") }
                    }
                }
            }
        }

        // ---------------- Currency ----------------
        item { SectionLabel("Currency") }
        item {
            Card(shape = MaterialTheme.shapes.medium) {
                Column(Modifier.padding(16.dp)) {
                    val current = com.splitmate.app.model.Currencies.all
                        .firstOrNull { it.code == state.currencyCode }
                    Text(
                        "Group currency: ${current?.name ?: state.currencyCode} " +
                            "(${com.splitmate.app.model.Currencies.symbol(state.currencyCode).trim()})",
                        style = MaterialTheme.typography.titleMedium
                    )
                    if (Repository.isAdmin) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Amounts are stored as whole subunits (halala, paisa, cents), " +
                                "so splits stay exact. Changing this only changes the label " +
                                "on every phone — it does not convert amounts.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(10.dp))
                        androidx.compose.foundation.lazy.LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(
                                com.splitmate.app.model.Currencies.all,
                                key = { it.code }
                            ) { c ->
                                FilterChip(
                                    selected = c.code == state.currencyCode,
                                    onClick = { Repository.setCurrency(c.code) },
                                    label = { Text("${c.code} ${c.symbol.trim()}") }
                                )
                            }
                        }
                    } else {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Only the Admin can change the group currency.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        // ---------------- Shared database ----------------
        item { SectionLabel("Shared database (Google Drive)") }
        item {
            Card(shape = MaterialTheme.shapes.medium) {
                Column(Modifier.padding(16.dp)) {
                    val fileId = state.driveFileId
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            if (fileId != null) Icons.Rounded.CloudDone else Icons.Rounded.CloudOff,
                            contentDescription = null,
                            tint = if (fileId != null) MaterialTheme.colorScheme.secondary
                            else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            if (fileId != null) "Connected — auto-sync is on" else "Not connected",
                            style = MaterialTheme.typography.titleMedium
                        )
                    }
                    if (fileId != null) {
                        Text(
                            com.splitmate.app.drive.SyncManager.lastSyncStatus,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.height(10.dp))

                    if (fileId != null) {
                        Text(
                            "File ID (share with members so they can join):",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            fileId,
                            style = MaterialTheme.typography.bodyMedium
                                .copy(fontFamily = FontFamily.Monospace)
                        )
                        Spacer(Modifier.height(12.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(onClick = { runSync() }, enabled = email != null && !syncing) {
                                if (syncing) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.width(18.dp).height(18.dp),
                                        strokeWidth = 2.dp
                                    )
                                } else {
                                    Icon(Icons.Rounded.Sync, contentDescription = null)
                                }
                                Spacer(Modifier.width(6.dp))
                                Text("Sync now")
                            }
                            if (Repository.isAdmin) {
                                OutlinedButton(onClick = {
                                    Repository.setDriveFileId(null)
                                    toast("Disconnected. Local data kept.")
                                }) { Text("Disconnect") }
                            }
                        }
                        if (!Repository.isAdmin) {
                            Spacer(Modifier.height(8.dp))
                            Text(
                                "Only the Admin can change or disconnect the shared file.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    } else {
                        if (email == null) {
                            Text(
                                "Sign in first, then create or connect to a shared database.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            Text(
                                "Create a brand-new shared file on your Drive, or connect " +
                                    "to an existing SplitMate file by its File ID (works for " +
                                    "Admins too — your role is stored in the file).",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.height(12.dp))
                            Button(onClick = {
                                scope.launch {
                                    runCatching {
                                        Repository.bootstrapAdmin()
                                        val id = DriveSync.createSharedFile(
                                            context, Repository.exportJson()
                                        )
                                        Repository.setDriveFileId(id)
                                    }.fold(
                                        onSuccess = { toast("Shared database created on your Drive") },
                                        onFailure = { toast("Failed: ${it.message}") }
                                    )
                                }
                            }) { Text("Create new shared file (become Admin)") }

                            Spacer(Modifier.height(14.dp))
                            HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                            Spacer(Modifier.height(14.dp))
                            OutlinedTextField(
                                value = linkFileId,
                                onValueChange = { linkFileId = it },
                                label = { Text("File ID (existing splitmate-shared.json)") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Spacer(Modifier.height(10.dp))
                            OutlinedButton(
                                onClick = {
                                    val id = linkFileId.trim()
                                    if (id.isEmpty()) return@OutlinedButton
                                    scope.launch {
                                        runCatching {
                                            val remote = DriveSync.download(context, id)
                                            Repository.setDriveFileId(id)
                                            Repository.mergeRemote(remote)
                                        }.fold(
                                            onSuccess = {
                                                toast("Connected to shared database")
                                                runSync()
                                            },
                                            onFailure = { toast("Could not open file: ${it.message}") }
                                        )
                                    }
                                },
                                enabled = linkFileId.isNotBlank()
                            ) { Text("Connect to existing file") }
                        }
                    }
                }
            }
        }

        // ---------------- Monthly bills (Admin defines; auto-added each cycle) ----------------
        item { SectionLabel("Monthly bills") }
        item {
            Card(shape = MaterialTheme.shapes.medium) {
                Column(Modifier.padding(16.dp)) {
                    Text(
                        "Bills defined here (rent, internet, electricity…) are added " +
                            "automatically as joint expenses every time a new cycle " +
                            "starts. Only the Admin can define them.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(10.dp))
                    val bills = Repository.activeBills
                    if (bills.isEmpty()) {
                        Text(
                            "No monthly bills yet.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    bills.forEach { bill ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(bill.description, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "${com.splitmate.app.ui.formatCents(bill.amountCents)} · " +
                                        "paid by ${Repository.personName(bill.payerId)} · " +
                                        bill.category,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (Repository.isAdmin) {
                                TextButton(onClick = { Repository.removeBill(bill.id) }) {
                                    Text("Remove")
                                }
                            }
                        }
                    }
                    if (Repository.isAdmin && Repository.visiblePeople.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                        Spacer(Modifier.height(10.dp))
                        var billDesc by remember { mutableStateOf("") }
                        var billAmount by remember { mutableStateOf("") }
                        var billPayerId by remember {
                            mutableStateOf(Repository.myPerson?.id
                                ?: Repository.visiblePeople.first().id)
                        }
                        var billCategory by remember {
                            mutableStateOf(com.splitmate.app.model.Categories.DEFAULT)
                        }
                        OutlinedTextField(
                            value = billDesc,
                            onValueChange = { billDesc = it },
                            label = { Text("Bill name (e.g. Rent)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = billAmount,
                            onValueChange = { billAmount = it },
                            label = { Text("Amount") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "Paid by:",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        androidx.compose.foundation.lazy.LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(Repository.visiblePeople, key = { it.id }) { person ->
                                FilterChip(
                                    selected = person.id == billPayerId,
                                    onClick = { billPayerId = person.id },
                                    label = { Text(person.name) }
                                )
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "Category:",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        androidx.compose.foundation.lazy.LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(com.splitmate.app.model.Categories.all, key = { it }) { c ->
                                FilterChip(
                                    selected = c == billCategory,
                                    onClick = { billCategory = c },
                                    label = { Text(c) }
                                )
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        Button(
                            onClick = {
                                val cents = com.splitmate.app.ui.parseAmountToCents(billAmount)
                                if (cents != null && cents > 0) {
                                    Repository.addBill(billDesc, cents, billPayerId, billCategory)
                                    billDesc = ""; billAmount = ""
                                }
                            },
                            enabled = billDesc.isNotBlank() &&
                                com.splitmate.app.ui.parseAmountToCents(billAmount)?.let { it > 0 } == true
                        ) { Text("Add monthly bill") }
                    }
                }
            }
        }

        // ---------------- Shared media folder (proofs & receipts) ----------------
        if (Repository.isAdmin || state.driveMediaFolderId != null) {
            item { SectionLabel("Shared media folder (Drive)") }
            item {
                Card(shape = MaterialTheme.shapes.medium) {
                    Column(Modifier.padding(16.dp)) {
                        if (state.driveMediaFolderId != null) {
                            Text(
                                "Created — payment proofs and receipt photos upload " +
                                    "here so everyone can view them.",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "IMPORTANT: like the database file, the Admin must share " +
                                    "this folder in Google Drive (as Editor) with every " +
                                    "member, or their uploads and viewing will fail.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            Text(
                                "Create a Drive folder for payment-proof photos and " +
                                    "receipt photos. After creating it, open Google Drive " +
                                    "and share the \"SplitMate Media\" folder with all " +
                                    "members as Editor (same as the database file).",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.height(10.dp))
                            Button(
                                onClick = {
                                    scope.launch {
                                        runCatching {
                                            com.splitmate.app.drive.DriveSync
                                                .createFolder(context, "SplitMate Media")
                                        }.fold(
                                            onSuccess = {
                                                Repository.setMediaFolderId(it)
                                                toast("Media folder created — now share it with members in Drive")
                                            },
                                            onFailure = { toast("Failed: ${it.message}") }
                                        )
                                    }
                                },
                                enabled = email != null
                            ) { Text("Create media folder") }
                        }
                    }
                }
            }
        }

        // ---------------- Export (Admin) ----------------
        if (Repository.isAdmin) {
            item { SectionLabel("Export") }
            item {
                Card(shape = MaterialTheme.shapes.medium) {
                    Column(Modifier.padding(16.dp)) {
                        Text(
                            "Exports people, all expenses (with who shared each one), " +
                                "payments and the activity log as a CSV file that opens " +
                                "directly in Excel.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(10.dp))
                        Button(onClick = { toast(Repository.exportCsv(context)) }) {
                            Icon(Icons.Rounded.FileDownload, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Export to Excel (CSV)")
                        }
                    }
                }
            }
        }

        // ---------------- Members & roles (Admin) ----------------
        if (Repository.isAdmin && state.members.isNotEmpty()) {
            item { SectionLabel("Members & roles") }
            items(state.members, key = { it.email }) { member ->
                Card(
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.padding(bottom = 10.dp)
                ) {
                    Column(Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                member.email,
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = { Repository.removeMember(member.email) }) {
                                Text("Remove")
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Role.entries.forEach { r ->
                                FilterChip(
                                    selected = member.role == r,
                                    onClick = { Repository.setRole(member.email, r) },
                                    label = { Text(r.displayName()) }
                                )
                            }
                        }
                    }
                }
            }
        }

        // ---------------- Activity log (everyone can see) ----------------
        if (state.auditLog.isNotEmpty()) {
            item { SectionLabel("Activity log (visible to everyone)") }
            items(state.auditLog.take(100), key = { it.id }) { entry ->
                Column(Modifier.padding(vertical = 6.dp)) {
                    Text(entry.action, style = MaterialTheme.typography.bodyMedium)
                    Text(
                        "${Repository.personNameByEmail(entry.actorEmail)} · ${
                            SimpleDateFormat("MMM d, HH:mm", Locale.getDefault())
                                .format(Date(entry.timestamp))
                        }",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}
