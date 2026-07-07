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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.splitmate.app.data.ImageStore
import com.splitmate.app.data.Repository
import com.splitmate.app.model.Person
import com.splitmate.app.model.Role
import com.splitmate.app.ui.Avatar
import com.splitmate.app.ui.SectionLabel
import com.splitmate.app.ui.formatCents
import com.splitmate.app.ui.parseAmountToCents

@Composable
fun PeopleScreen() {
    val context = LocalContext.current
    val isAdmin = Repository.isAdmin
    val canPropose = Repository.canManage // Moderators can propose Members
    val approvedPeople = Repository.visiblePeople
    val pendingPeople = Repository.state.people.filter { !it.approved }
    var newEmail by remember { mutableStateOf("") }
    var offlineName by remember { mutableStateOf("") }
    var photoTargetId by remember { mutableStateOf<String?>(null) }
    var renameTarget by remember { mutableStateOf<Person?>(null) }
    var incomeTarget by remember { mutableStateOf<Person?>(null) }

    val photoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri ->
        val id = photoTargetId
        if (uri != null && id != null) {
            ImageStore.save(context, uri, ImageStore.KIND_PERSON, id)
        }
        photoTargetId = null
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp),
        contentPadding = PaddingValues(bottom = 120.dp)
    ) {
        if (canPropose) {
            item { SectionLabel("Add Member") }
            item {
                Card(shape = MaterialTheme.shapes.medium) {
                    Column(Modifier.padding(16.dp)) {
                        Text(
                            "1 email = 1 member. They appear in People automatically" +
                                (if (isAdmin) "." else " after the Admin approves them.") +
                                " Remember to also share the Drive file with them.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(10.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                value = newEmail,
                                onValueChange = { newEmail = it },
                                label = { Text("Google email") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(Modifier.width(10.dp))
                            Button(
                                onClick = {
                                    Repository.addMember(newEmail, Role.USER)
                                    newEmail = ""
                                },
                                enabled = newEmail.contains("@")
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = null)
                                Spacer(Modifier.width(4.dp))
                                Text("Add")
                            }
                        }
                    }
                }
            }
        }

        if (isAdmin) {
            item { SectionLabel("Add person without email") }
            item {
                Card(shape = MaterialTheme.shapes.medium) {
                    Column(Modifier.padding(16.dp)) {
                        Text(
                            "For a roommate who has no email. Only you (the Admin) can " +
                                "add expenses on their behalf; everyone sees them normally.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(10.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                value = offlineName,
                                onValueChange = { offlineName = it },
                                label = { Text("Name") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(Modifier.width(10.dp))
                            Button(
                                onClick = {
                                    Repository.addPerson(offlineName, null)
                                    offlineName = ""
                                },
                                enabled = offlineName.isNotBlank()
                            ) { Text("Add") }
                        }
                    }
                }
            }
        }

        if (isAdmin && pendingPeople.isNotEmpty()) {
            item { SectionLabel("Awaiting your approval") }
            items(pendingPeople, key = { it.id }) { person ->
                Card(
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.padding(bottom = 10.dp)
                ) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Avatar(person)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(person.name, style = MaterialTheme.typography.titleMedium)
                            Text(
                                person.email ?: "",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Button(onClick = { Repository.approvePerson(person.id) }) {
                            Text("Approve")
                        }
                    }
                }
            }
        }

        item { SectionLabel("People (${approvedPeople.size})") }
        if (approvedPeople.isEmpty()) {
            item {
                EmptyHint(
                    if (isAdmin) "Nobody here yet. Add members by email above."
                    else "No members yet. Only the Admin adds members."
                )
            }
        } else {
            items(approvedPeople, key = { it.id }) { person ->
                Card(
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.padding(bottom = 10.dp)
                ) {
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Avatar(person, onClick = {
                                photoTargetId = person.id
                                photoPicker.launch("image/*")
                            })
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    person.name +
                                        if (person.email == null) " (Added by Admin)" else "",
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Text(
                                    person.email ?: "No email — Admin logs their expenses",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (isAdmin) {
                                IconButton(onClick = {
                                    val removed = Repository.deletePerson(person.id)
                                    if (!removed) {
                                        Toast.makeText(
                                            context,
                                            "${person.name} has activity in the current cycle. Settle up and start a new cycle first.",
                                            Toast.LENGTH_LONG
                                        ).show()
                                    }
                                }) {
                                    Icon(
                                        Icons.Rounded.DeleteOutline,
                                        contentDescription = "Remove ${person.name}",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                        if (Repository.canSeeIncome(person)) {
                            Row(
                                Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    "Income: " + if (person.incomeCents > 0)
                                        formatCents(person.incomeCents) + "/month"
                                    else "not set",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(onClick = { incomeTarget = person }) { Text("Set") }
                            }
                        }
                        if (isAdmin) {
                            Row(
                                Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                TextButton(onClick = { renameTarget = person }) { Text("Rename") }
                                Spacer(Modifier.weight(1f))
                                Text(
                                    if (person.active) "Included" else "Excluded",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(Modifier.width(8.dp))
                                Switch(
                                    checked = person.active,
                                    onCheckedChange = {
                                        Repository.setPersonActive(person.id, it)
                                    }
                                )
                            }
                        } else if (!person.active) {
                            AssistChip(onClick = {}, label = { Text("Excluded") })
                        }
                    }
                }
            }
        }
    }

    incomeTarget?.let { person ->
        var text by remember(person.id) {
            mutableStateOf(
                if (person.incomeCents > 0) (person.incomeCents / 100.0).toString() else ""
            )
        }
        val cents = parseAmountToCents(text)
        AlertDialog(
            onDismissRequest = { incomeTarget = null },
            title = { Text("Monthly income — ${person.name}") },
            text = {
                Column {
                    Text(
                        "Private: only ${person.name} and the Admin can see this. " +
                            "Used to warn when spending exceeds income.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = text,
                        onValueChange = { text = it },
                        label = { Text("Income per month") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = cents != null && cents >= 0,
                    onClick = {
                        Repository.setIncome(person.id, cents ?: 0L)
                        incomeTarget = null
                    }
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { incomeTarget = null }) { Text("Cancel") }
            }
        )
    }

    renameTarget?.let { person ->
        var name by remember(person.id) { mutableStateOf(person.name) }
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text("Rename member") },
            text = {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        Repository.renamePerson(person.id, name)
                        renameTarget = null
                    },
                    enabled = name.isNotBlank()
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) { Text("Cancel") }
            }
        )
    }
}
