package com.splitmate.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Gavel
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.splitmate.app.data.Repository
import com.splitmate.app.model.Dispute
import com.splitmate.app.model.DisputeStatus
import com.splitmate.app.ui.SectionLabel
import com.splitmate.app.ui.theme.Positive
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun DisputesScreen() {
    val disputes = Repository.visibleDisputes
    var showOpenDialog by remember { mutableStateOf(false) }
    var openChatId by rememberSaveable { mutableStateOf<String?>(null) }

    // If a dispute is opened, show the full chat view instead of the list.
    val openDispute = disputes.firstOrNull { it.id == openChatId }
    if (openDispute != null) {
        DisputeChat(dispute = openDispute, onBack = { openChatId = null })
        return
    }

    Column(
        Modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp)
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SectionLabel("Disputes")
            Spacer(Modifier.weight(1f))
            OutlinedButton(onClick = { showOpenDialog = true }) {
                Icon(Icons.Rounded.Gavel, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Open a Dispute")
            }
        }

        if (disputes.isEmpty()) {
            EmptyHint(
                "No disputes. If you disagree with an expense, open a dispute — " +
                    "the Admin approves it, then everyone can discuss it here."
            )
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(top = 4.dp, bottom = 120.dp)
            ) {
                items(disputes, key = { it.id }) { dispute ->
                    DisputeListCard(dispute) { openChatId = dispute.id }
                }
            }
        }
    }

    if (showOpenDialog) {
        var title by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showOpenDialog = false },
            title = { Text("Open a Dispute") },
            text = {
                Column {
                    Text(
                        "Describe the issue (e.g. which expense and why). The Admin " +
                            "must approve it before everyone sees it.",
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
                    onClick = {
                        Repository.openDispute(title)
                        showOpenDialog = false
                    },
                    enabled = title.isNotBlank()
                ) { Text("Open") }
            },
            dismissButton = {
                TextButton(onClick = { showOpenDialog = false }) { Text("Cancel") }
            }
        )
    }
}

// ---------------- Collapsed list card (tap to open the chat) ----------------

@Composable
fun DisputeListCard(dispute: Dispute, onOpen: () -> Unit) {
    val openerName = Repository.personNameByEmail(dispute.openedByEmail)
    val last = dispute.messages.lastOrNull()

    Card(
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onOpen() }
    ) {
        Row(
            Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(dispute.title, style = MaterialTheme.typography.titleMedium)
                Text(
                    "$openerName opened a dispute · ${
                        SimpleDateFormat("MMM d", Locale.getDefault())
                            .format(Date(dispute.createdAt))
                    }",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (last != null) {
                    Text(
                        "${Repository.personNameByEmail(last.senderEmail)}: ${last.text}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }
            }
            Spacer(Modifier.width(10.dp))
            StatusChip(dispute)
        }
    }
}

@Composable
fun StatusChip(dispute: Dispute) {
    val openerName = Repository.personNameByEmail(dispute.openedByEmail)
    val label = when (dispute.status) {
        DisputeStatus.PENDING -> "Pending approval"
        DisputeStatus.OPEN -> "Open"
        DisputeStatus.ADMIN_RESOLVED -> "Awaiting $openerName"
        DisputeStatus.CLOSED -> "Resolved"
    }
    AssistChip(onClick = {}, label = { Text(label) })
}

// ---------------- Full chat view (WhatsApp-style bubbles) ----------------

@Composable
fun DisputeChat(dispute: Dispute, onBack: () -> Unit) {
    val me = Repository.currentUserEmail
    val isOpener = dispute.openedByEmail.equals(me, true)
    val openerName = Repository.personNameByEmail(dispute.openedByEmail)
    val listState = rememberLazyListState()

    // Auto-scroll to the newest message whenever one arrives (from any phone).
    LaunchedEffect(dispute.messages.size) {
        if (dispute.messages.isNotEmpty()) {
            // +0 header item sits before the messages, so last index = size.
            listState.animateScrollToItem(dispute.messages.size)
        }
    }

    Column(Modifier.fillMaxSize()) {

        // ---- Header ----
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
                    Text(
                        dispute.title,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1
                    )
                    Text(
                        "Opened by $openerName",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                StatusChip(dispute)
                Spacer(Modifier.width(8.dp))
            }
        }

        // ---- Messages ----
        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            item {
                Text(
                    "$openerName opened this dispute",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 6.dp)
                )
            }
            items(dispute.messages, key = { it.id }) { m ->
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

        // ---- Role/state action banner ----
        DisputeActions(dispute, isOpener, openerName)

        // ---- Input bar ----
        if (dispute.status != DisputeStatus.CLOSED) {
            var message by remember(dispute.id) { mutableStateOf("") }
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
                            Repository.sendDisputeMessage(dispute.id, message)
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
        } else {
            Surface(color = MaterialTheme.colorScheme.surfaceVariant) {
                Text(
                    "This dispute is resolved. Only the Admin can reopen it.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 12.dp)
                )
            }
        }
    }
}

@Composable
fun ChatBubble(text: String, senderName: String?, time: String, mine: Boolean) {
    val bubbleColor =
        if (mine) MaterialTheme.colorScheme.primary
        else MaterialTheme.colorScheme.surface
    val textColor =
        if (mine) MaterialTheme.colorScheme.onPrimary
        else MaterialTheme.colorScheme.onSurface
    val shape =
        if (mine) RoundedCornerShape(16.dp, 16.dp, 4.dp, 16.dp)
        else RoundedCornerShape(16.dp, 16.dp, 16.dp, 4.dp)

    Box(Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .align(if (mine) Alignment.CenterEnd else Alignment.CenterStart)
                .widthIn(max = 290.dp)
                .background(bubbleColor, shape)
                .padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            if (senderName != null) {
                Text(
                    senderName,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Text(text, style = MaterialTheme.typography.bodyMedium, color = textColor)
            Text(
                time,
                style = MaterialTheme.typography.labelSmall,
                color = textColor.copy(alpha = 0.6f),
                modifier = Modifier.align(Alignment.End)
            )
        }
    }
}

@Composable
private fun DisputeActions(dispute: Dispute, isOpener: Boolean, openerName: String) {
    val show = when (dispute.status) {
        DisputeStatus.PENDING -> Repository.isAdmin
        DisputeStatus.OPEN -> Repository.isAdmin
        DisputeStatus.ADMIN_RESOLVED -> true
        DisputeStatus.CLOSED -> Repository.isAdmin
    }
    if (!show) return

    HorizontalDivider(color = MaterialTheme.colorScheme.outline)
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        when (dispute.status) {
            DisputeStatus.PENDING ->
                Button(onClick = { Repository.approveDispute(dispute.id) }) {
                    Text("Approve — show to everyone")
                }
            DisputeStatus.OPEN ->
                Button(onClick = { Repository.adminResolveDispute(dispute.id) }) {
                    Text("Mark resolved")
                }
            DisputeStatus.ADMIN_RESOLVED ->
                if (isOpener) {
                    Button(
                        onClick = { Repository.openerResolveDispute(dispute.id) },
                        colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                            containerColor = Positive
                        )
                    ) { Text("Confirm resolved") }
                } else {
                    Text(
                        "Admin marked this resolved — waiting for $openerName to confirm.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            DisputeStatus.CLOSED ->
                OutlinedButton(onClick = { Repository.reopenDispute(dispute.id) }) {
                    Text("Reopen dispute")
                }
        }
    }
}
