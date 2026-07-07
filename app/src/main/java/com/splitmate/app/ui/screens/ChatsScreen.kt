package com.splitmate.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Gavel
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.splitmate.app.data.Repository
import com.splitmate.app.firebase.FirebaseConfig
import com.splitmate.app.firebase.FirebaseHub
import com.splitmate.app.ui.SectionLabel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * One tab for all conversations: Firestore-powered group chats (realtime)
 * on top, disputes (with their approval workflow) below.
 */
@Composable
fun ChatsScreen() {
    var openChatRoomId by rememberSaveable { mutableStateOf<String?>(null) }
    var openDisputeId by rememberSaveable { mutableStateOf<String?>(null) }
    var showNewChat by remember { mutableStateOf(false) }
    var showOpenDispute by remember { mutableStateOf(false) }

    val firebaseReady = FirebaseConfig.isConfigured && Repository.state.driveFileId != null

    // Live chat-room list while this tab is visible.
    DisposableEffect(firebaseReady) {
        if (firebaseReady) {
            FirebaseHub.ensureSignedIn {
                FirebaseHub.startObservingRooms()
            }
        }
        onDispose { FirebaseHub.stopObservingRooms() }
    }

    // ---- Open views ----
    val dispute = Repository.visibleDisputes.firstOrNull { it.id == openDisputeId }
    if (dispute != null) {
        DisputeChat(dispute = dispute, onBack = { openDisputeId = null })
        return
    }
    val room = FirebaseHub.chatRooms.firstOrNull { it.id == openChatRoomId }
    if (room != null) {
        ChatRoomView(room = room, onBack = { openChatRoomId = null })
        return
    }

    // ---- List ----
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp),
        contentPadding = PaddingValues(bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                SectionLabel("Chats")
                Spacer(Modifier.weight(1f))
                if (firebaseReady) {
                    OutlinedButton(onClick = { showNewChat = true }) {
                        Icon(Icons.Rounded.Add, contentDescription = null,
                            modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("New chat")
                    }
                }
            }
        }

        if (!firebaseReady) {
            item {
                Card(shape = MaterialTheme.shapes.medium) {
                    Column(Modifier.padding(16.dp)) {
                        Text("Realtime chat is not set up yet",
                            style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            if (Repository.state.driveFileId == null)
                                "Connect to a shared database first (Settings)."
                            else
                                "The Admin needs to create a free Firebase project and " +
                                "paste 4 values into FirebaseConfig.kt — full steps are " +
                                "in FIREBASE-SETUP.md in the project folder. Until then, " +
                                "disputes below still work through Drive sync.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            if (FirebaseHub.chatRooms.isEmpty()) {
                item {
                    Card(shape = MaterialTheme.shapes.medium) {
                        Column(Modifier.padding(16.dp)) {
                            Text(
                                "No chats yet. Start one with everyone or pick people.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
            items(FirebaseHub.chatRooms, key = { it.id }) { r ->
                Card(
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { openChatRoomId = r.id }
                ) {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            if (r.memberEmails.isEmpty()) Icons.Rounded.Group
                            else Icons.Rounded.Forum,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(r.name, style = MaterialTheme.typography.titleMedium)
                            Text(
                                if (r.memberEmails.isEmpty()) "All people"
                                else r.memberEmails.joinToString(", ") {
                                    Repository.personNameByEmail(it)
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }

        // ---- Disputes section ----
        item {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SectionLabel("Disputes")
                Spacer(Modifier.weight(1f))
                OutlinedButton(onClick = { showOpenDispute = true }) {
                    Icon(Icons.Rounded.Gavel, contentDescription = null,
                        modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Open a Dispute")
                }
            }
        }
        val disputes = Repository.visibleDisputes
        if (disputes.isEmpty()) {
            item {
                Text(
                    "No disputes. If you disagree with an expense, open one — the " +
                        "Admin approves it, then everyone can discuss it.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            items(disputes, key = { it.id }) { d ->
                DisputeListCard(d) { openDisputeId = d.id }
            }
        }
    }

    // ---- New chat dialog ----
    if (showNewChat) {
        var name by remember { mutableStateOf("") }
        var everyone by remember { mutableStateOf(true) }
        val chosen = remember { mutableStateListOf<String>() }
        val people = Repository.visiblePeople.filter { it.email != null }
        AlertDialog(
            onDismissRequest = { showNewChat = false },
            title = { Text("New chat") },
            text = {
                Column {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Chat name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = everyone,
                            onClick = { everyone = true },
                            label = { Text("All people") }
                        )
                        FilterChip(
                            selected = !everyone,
                            onClick = { everyone = false },
                            label = { Text("Choose people") }
                        )
                    }
                    if (!everyone) {
                        Spacer(Modifier.height(8.dp))
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(people, key = { it.id }) { person ->
                                val email = person.email!!
                                val selected = email in chosen
                                FilterChip(
                                    selected = selected,
                                    onClick = {
                                        if (selected) chosen.remove(email) else chosen.add(email)
                                    },
                                    label = { Text(person.name) }
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = name.isNotBlank() && (everyone || chosen.isNotEmpty()),
                    onClick = {
                        FirebaseHub.createChat(
                            name,
                            if (everyone) emptyList() else chosen.toList()
                        )
                        showNewChat = false
                    }
                ) { Text("Create") }
            },
            dismissButton = {
                TextButton(onClick = { showNewChat = false }) { Text("Cancel") }
            }
        )
    }

    // ---- Open dispute dialog ----
    if (showOpenDispute) {
        var title by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showOpenDispute = false },
            title = { Text("Open a Dispute") },
            text = {
                Column {
                    Text(
                        "Describe the issue. The Admin must approve it before " +
                            "everyone sees it.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it },
                        label = { Text("What's the issue?") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = title.isNotBlank(),
                    onClick = {
                        Repository.openDispute(title)
                        showOpenDispute = false
                    }
                ) { Text("Open") }
            },
            dismissButton = {
                TextButton(onClick = { showOpenDispute = false }) { Text("Cancel") }
            }
        )
    }
}

// ---------------- Realtime chat room (same bubble UI as disputes) ----------------

@Composable
private fun ChatRoomView(room: FirebaseHub.ChatRoom, onBack: () -> Unit) {
    val me = Repository.currentUserEmail
    val listState = rememberLazyListState()

    DisposableEffect(room.id) {
        FirebaseHub.startObservingMessages(room.id)
        onDispose { FirebaseHub.stopObservingMessages() }
    }

    val messages = FirebaseHub.messages
    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) listState.animateScrollToItem(messages.size - 1)
    }

    Column(Modifier.fillMaxSize()) {
        Surface(color = MaterialTheme.colorScheme.surface, shadowElevation = 2.dp) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                }
                Column(Modifier.weight(1f)) {
                    Text(room.name, style = MaterialTheme.typography.titleMedium, maxLines = 1)
                    Text(
                        if (room.memberEmails.isEmpty()) "All people"
                        else room.memberEmails.joinToString(", ") {
                            Repository.personNameByEmail(it)
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }
            }
        }

        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            items(messages, key = { it.id }) { m ->
                val mine = m.senderEmail.equals(me, true)
                ChatBubble(
                    text = m.text,
                    senderName = if (mine) null else Repository.personNameByEmail(m.senderEmail),
                    time = SimpleDateFormat("HH:mm", Locale.getDefault())
                        .format(Date(m.timestamp)),
                    mine = mine
                )
            }
        }

        var message by remember(room.id) { mutableStateOf("") }
        Surface(color = MaterialTheme.colorScheme.surface, shadowElevation = 8.dp) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 6.dp, top = 6.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = message,
                    onValueChange = { message = it },
                    placeholder = { Text("Message") },
                    shape = RoundedCornerShape(24.dp),
                    maxLines = 4,
                    modifier = Modifier.weight(1f)
                )
                IconButton(
                    onClick = {
                        FirebaseHub.sendMessage(room.id, room.name, message)
                        message = ""
                    },
                    enabled = message.isNotBlank()
                ) {
                    Icon(
                        Icons.AutoMirrored.Rounded.Send,
                        contentDescription = "Send",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
    }
}
