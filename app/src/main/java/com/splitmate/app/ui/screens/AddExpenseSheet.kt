package com.splitmate.app.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.splitmate.app.data.ImageStore
import com.splitmate.app.data.Repository
import com.splitmate.app.drive.DriveSync
import com.splitmate.app.model.Categories
import com.splitmate.app.model.Expense
import com.splitmate.app.model.ExpenseType
import com.splitmate.app.model.ReceiptItem
import com.splitmate.app.ui.DottedLeader
import com.splitmate.app.ui.SectionLabel
import com.splitmate.app.ui.formatCents
import com.splitmate.app.ui.parseAmountToCents
import com.splitmate.app.ui.theme.MoneyStyle

private enum class EntryMode { TOTAL, RECEIPT }
private enum class ShareMode { ALL, CHOOSE }

/**
 * Bottom sheet to add a new expense, or — when [editing] is passed —
 * to edit an existing one (Admin/Moderator only; edits are logged).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddExpenseSheet(onDismiss: () -> Unit, editing: Expense? = null) {
    val context = LocalContext.current
    val allPeople = Repository.visiblePeople
    val activePeople = Repository.activePeople
    val myPerson = Repository.myPerson

    // Members log as themselves only; Admin/Moderator on behalf of anyone
    // (including offline people who have no email).
    val payerChoices = if (Repository.canManage) allPeople else listOfNotNull(myPerson)

    var selectedPersonId by remember {
        mutableStateOf(editing?.personId ?: myPerson?.id ?: payerChoices.firstOrNull()?.id ?: "")
    }
    var mode by remember {
        mutableStateOf(if (editing?.items?.isNotEmpty() == true) EntryMode.RECEIPT else EntryMode.TOTAL)
    }
    var amountText by remember {
        mutableStateOf(editing?.let { (it.amountCents / 100.0).toString() } ?: "")
    }
    var description by remember { mutableStateOf(editing?.description ?: "") }
    var type by remember { mutableStateOf(editing?.type ?: ExpenseType.JOINT) }
    var receiptUrl by remember { mutableStateOf(editing?.receiptUrl ?: "") }
    var photoUri by remember { mutableStateOf<Uri?>(null) }
    var category by remember { mutableStateOf(editing?.category ?: Categories.DEFAULT) }
    var saving by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val mediaFolderId = Repository.state.driveMediaFolderId

    var shareMode by remember {
        mutableStateOf(
            if (editing != null && editing.participantIds.isNotEmpty() &&
                editing.participantIds.toSet() != activePeople.map { it.id }.toSet()
            ) ShareMode.CHOOSE else ShareMode.ALL
        )
    }
    val chosenIds = remember {
        mutableStateListOf<String>().apply {
            addAll(editing?.participantIds ?: activePeople.map { it.id })
        }
    }

    val itemRows = remember {
        mutableStateListOf<Pair<String, String>>().apply {
            if (editing?.items?.isNotEmpty() == true) {
                editing.items.forEach { add(it.name to (it.amountCents / 100.0).toString()) }
            } else {
                add("" to ""); add("" to "")
            }
        }
    }

    val photoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri -> if (uri != null) photoUri = uri }

    val receiptItems: List<ReceiptItem> = itemRows.mapNotNull { (name, amt) ->
        val cents = parseAmountToCents(amt)
        if (name.isNotBlank() && cents != null) ReceiptItem(name.trim(), cents) else null
    }
    val receiptTotal = receiptItems.sumOf { it.amountCents }
    val allRowsValid = itemRows.all { (name, amt) ->
        (name.isBlank() && amt.isBlank()) || (name.isNotBlank() && parseAmountToCents(amt) != null)
    }

    val totalCents: Long? = when (mode) {
        EntryMode.TOTAL -> parseAmountToCents(amountText)
        EntryMode.RECEIPT -> if (receiptItems.isNotEmpty() && allRowsValid) receiptTotal else null
    }
    val participantsOk = type == ExpenseType.PERSONAL ||
        shareMode == ShareMode.ALL || chosenIds.isNotEmpty()
    val canSave = selectedPersonId.isNotEmpty() && totalCents != null &&
        totalCents > 0 && participantsOk

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, bottom = 36.dp)
        ) {
            Text(
                if (editing == null) "Add expense" else "Edit expense",
                style = MaterialTheme.typography.headlineMedium
            )

            if (payerChoices.isEmpty()) {
                Spacer(Modifier.height(16.dp))
                Text(
                    "Your account (${Repository.currentUserEmail ?: "not signed in"}) isn't " +
                        "a member of this file yet, or you've been excluded. Ask your Admin.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(24.dp))
                return@Column
            }
            if (!Repository.canManage && myPerson?.active == false) {
                Spacer(Modifier.height(16.dp))
                Text(
                    "You've been excluded from sharing expenses. Settle your balance " +
                        "with the group — the SplitMate tab shows what's left.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(24.dp))
                return@Column
            }

            SectionLabel("Who paid")
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(payerChoices, key = { it.id }) { person ->
                    FilterChip(
                        selected = person.id == selectedPersonId,
                        onClick = { selectedPersonId = person.id },
                        label = {
                            Text(person.name + if (person.email == null) " (offline)" else "")
                        }
                    )
                }
            }

            SectionLabel("Type")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = type == ExpenseType.JOINT,
                    onClick = { type = ExpenseType.JOINT },
                    label = { Text("Joint — shared") }
                )
                FilterChip(
                    selected = type == ExpenseType.PERSONAL,
                    onClick = { type = ExpenseType.PERSONAL },
                    label = { Text("Personal") }
                )
            }

            SectionLabel("Category")
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(Categories.all, key = { it }) { c ->
                    FilterChip(
                        selected = c == category,
                        onClick = { category = c },
                        label = { Text(c) }
                    )
                }
            }

            if (type == ExpenseType.JOINT) {
                SectionLabel("Share with")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = shareMode == ShareMode.ALL,
                        onClick = { shareMode = ShareMode.ALL },
                        label = { Text("All people (${activePeople.size})") }
                    )
                    FilterChip(
                        selected = shareMode == ShareMode.CHOOSE,
                        onClick = { shareMode = ShareMode.CHOOSE },
                        label = { Text("Choose") }
                    )
                }
                if (shareMode == ShareMode.CHOOSE) {
                    Spacer(Modifier.height(8.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(activePeople, key = { it.id }) { person ->
                            val selected = person.id in chosenIds
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    if (selected) chosenIds.remove(person.id)
                                    else chosenIds.add(person.id)
                                },
                                label = { Text(person.name) }
                            )
                        }
                    }
                    val n = chosenIds.size
                    if (n > 0 && totalCents != null) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "$n people × ${formatCents(totalCents / n)} each",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            SectionLabel("How to enter it")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = mode == EntryMode.TOTAL,
                    onClick = { mode = EntryMode.TOTAL },
                    label = { Text("Just the total") }
                )
                FilterChip(
                    selected = mode == EntryMode.RECEIPT,
                    onClick = { mode = EntryMode.RECEIPT },
                    label = { Text("Receipt (item by item)") }
                )
            }

            Spacer(Modifier.height(16.dp))

            if (mode == EntryMode.TOTAL) {
                OutlinedTextField(
                    value = amountText,
                    onValueChange = { amountText = it },
                    label = { Text("Amount") },
                    placeholder = { Text("0.00") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth()
                )
            } else {
                itemRows.forEachIndexed { index, (name, amt) ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = name,
                            onValueChange = { itemRows[index] = it to amt },
                            label = { Text("Item") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(Modifier.width(8.dp))
                        OutlinedTextField(
                            value = amt,
                            onValueChange = { itemRows[index] = name to it },
                            label = { Text("Cost") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.width(110.dp)
                        )
                        IconButton(
                            onClick = { if (itemRows.size > 1) itemRows.removeAt(index) },
                            enabled = itemRows.size > 1
                        ) {
                            Icon(
                                Icons.Rounded.Close,
                                contentDescription = "Remove item",
                                modifier = Modifier.size(18.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                TextButton(onClick = { itemRows.add("" to "") }) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Add item")
                }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Total", style = MaterialTheme.typography.titleMedium)
                    DottedLeader(MaterialTheme.colorScheme.outline)
                    Text(
                        formatCents(receiptTotal),
                        style = MoneyStyle,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = description,
                onValueChange = { description = it },
                label = { Text("What was it? (optional)") },
                placeholder = { Text("Supermarket, rent, internet…") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = receiptUrl,
                onValueChange = { receiptUrl = it },
                label = { Text("Receipt link (optional)") },
                placeholder = { Text("https://ibb.co/… or gofile, mediafire…") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                modifier = Modifier.fillMaxWidth()
            )

            if (editing == null) {
                Spacer(Modifier.height(12.dp))
                OutlinedButton(onClick = { photoPicker.launch("image/*") }) {
                    Icon(
                        if (photoUri != null) Icons.Rounded.Check else Icons.Rounded.AttachFile,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        if (photoUri != null) "Receipt photo attached"
                        else if (mediaFolderId != null)
                            "Attach receipt photo (uploads to shared Drive)"
                        else "Attach receipt photo (stays on this phone)"
                    )
                }
            }

            Spacer(Modifier.height(20.dp))
            Button(
                onClick = {
                    val cents = totalCents ?: return@Button
                    val items = if (mode == EntryMode.RECEIPT) receiptItems else emptyList()
                    val desc = description.ifBlank {
                        if (items.isNotEmpty()) "Receipt (${items.size} items)" else ""
                    }
                    val participants = if (type == ExpenseType.JOINT) {
                        if (shareMode == ShareMode.ALL) activePeople.map { it.id }
                        else chosenIds.toList()
                    } else emptyList()

                    saving = true
                    scope.launch {
                        // If the shared media folder exists, upload the photo to
                        // Drive so EVERYONE can see it; otherwise keep it local.
                        var driveId: String? = null
                        val uri = photoUri
                        if (editing == null && uri != null && mediaFolderId != null) {
                            driveId = runCatching {
                                val bytes = context.contentResolver
                                    .openInputStream(uri)?.use { it.readBytes() }
                                    ?: error("read failed")
                                val mime = context.contentResolver.getType(uri) ?: "image/jpeg"
                                DriveSync.uploadImage(
                                    context, mediaFolderId, bytes, mime,
                                    "receipt-${System.currentTimeMillis()}.jpg"
                                )
                            }.getOrNull()
                        }
                        if (editing == null) {
                            val newId = Repository.addExpense(
                                selectedPersonId, cents, desc, type, items,
                                receiptUrl.ifBlank { null }, participants,
                                category, driveId
                            )
                            if (newId != null) {
                                if (driveId == null) photoUri?.let {
                                    ImageStore.save(context, it, ImageStore.KIND_RECEIPT, newId)
                                }
                                onDismiss()
                            }
                        } else {
                            Repository.editExpense(
                                editing.id, cents, desc, type, items,
                                receiptUrl.ifBlank { null }, participants, category
                            )
                            onDismiss()
                        }
                        saving = false
                    }
                },
                enabled = canSave && !saving,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
            ) {
                Text(
                    if (saving) "Saving…"
                    else (if (editing == null) "Save" else "Save changes") +
                        (totalCents?.let { " · ${formatCents(it)}" } ?: "")
                )
            }
        }
    }
}
