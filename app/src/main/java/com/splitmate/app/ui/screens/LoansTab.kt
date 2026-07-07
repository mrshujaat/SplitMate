package com.splitmate.app.ui.screens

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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.splitmate.app.data.Repository
import com.splitmate.app.model.Loan
import com.splitmate.app.model.LoanStatus
import com.splitmate.app.ui.DottedLeader
import com.splitmate.app.ui.SectionLabel
import com.splitmate.app.ui.formatCents
import com.splitmate.app.ui.parseAmountToCents
import com.splitmate.app.ui.theme.MoneyStyle
import com.splitmate.app.ui.theme.Positive
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Loans tab: Admin posts a request, people pledge what they choose, the
 * Admin oversees activation and closure. Active loans feed straight into
 * the who-owes-whom math (SplitMate tab) on top of joint splits.
 */
@Composable
fun LoansTab() {
    val loans = Repository.state.loans
    var showNewLoan by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                SectionLabel("Loans")
                Spacer(Modifier.weight(1f))
                if (Repository.isAdmin) {
                    OutlinedButton(onClick = { showNewLoan = true }) {
                        Text("New loan request")
                    }
                }
            }
        }
        item {
            Text(
                "Active loans are added to \"who owes whom\" on top of joint " +
                    "splits. Record repayments HERE (not as normal payments) so " +
                    "the loan tracks correctly.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (loans.isEmpty()) {
            item {
                EmptyHint(
                    if (Repository.isAdmin)
                        "No loans. Post a request when someone needs to borrow."
                    else "No loans. The Admin posts loan requests when someone needs to borrow."
                )
            }
        } else {
            items(loans, key = { it.id }) { loan -> LoanCard(loan) }
        }
    }

    if (showNewLoan) {
        NewLoanDialog(onDismiss = { showNewLoan = false })
    }
}

@Composable
private fun LoanCard(loan: Loan) {
    val df = SimpleDateFormat("MMM d, HH:mm", Locale.getDefault())
    val borrowerName = Repository.personName(loan.borrowerId)
    val myPersonId = Repository.myPerson?.id
    val iAmBorrower = myPersonId == loan.borrowerId
    var pledgeFor by remember { mutableStateOf<String?>(null) }   // lenderId pledging
    var repayTo by remember { mutableStateOf<String?>(null) }     // lenderId being repaid

    Card(shape = MaterialTheme.shapes.medium) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "$borrowerName needs ${formatCents(loan.requestedCents)}",
                        style = MaterialTheme.typography.titleMedium
                    )
                    if (loan.note.isNotBlank()) {
                        Text(
                            loan.note,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                AssistChip(onClick = {}, label = {
                    Text(
                        when (loan.status) {
                            LoanStatus.REQUESTED -> "Gathering"
                            LoanStatus.ACTIVE -> "Active"
                            LoanStatus.CLOSED -> "Closed"
                        }
                    )
                })
            }

            // Timestamps — the Admin's oversight trail.
            Text(
                buildString {
                    append("Requested ${df.format(Date(loan.createdAt))}")
                    loan.activatedAt?.let { append(" · Given ${df.format(Date(it))}") }
                    loan.closedAt?.let { append(" · Closed ${df.format(Date(it))}") }
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(Modifier.height(8.dp))
            val fraction = if (loan.requestedCents > 0)
                (loan.pledgedCents.toFloat() / loan.requestedCents).coerceIn(0f, 1f) else 0f
            LinearProgressIndicator(
                progress = { fraction },
                modifier = Modifier.fillMaxWidth(),
                trackColor = MaterialTheme.colorScheme.surfaceVariant
            )
            Text(
                "${formatCents(loan.pledgedCents)} of ${formatCents(loan.requestedCents)} gathered",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (loan.contributions.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                Spacer(Modifier.height(8.dp))
                loan.lenderIds.forEach { lenderId ->
                    val contributed = loan.contributedBy(lenderId)
                    val outstanding = loan.outstandingFor(lenderId)
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                Repository.personName(lenderId),
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                "lent ${formatCents(contributed)}" +
                                    if (loan.status != LoanStatus.REQUESTED)
                                        " · outstanding ${formatCents(outstanding)}" else "",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (loan.status == LoanStatus.ACTIVE && outstanding > 0 &&
                            (iAmBorrower || Repository.isAdmin)
                        ) {
                            TextButton(onClick = { repayTo = lenderId }) { Text("Repay") }
                        }
                        if (loan.status == LoanStatus.ACTIVE && outstanding == 0L) {
                            Text("✓ repaid", style = MaterialTheme.typography.bodyMedium,
                                color = Positive)
                        }
                    }
                }
            }

            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (loan.status == LoanStatus.REQUESTED) {
                    // Anyone (except the borrower) can choose to contribute.
                    val myId = myPersonId
                    if (myId != null && myId != loan.borrowerId &&
                        loan.pledgedCents < loan.requestedCents
                    ) {
                        Button(onClick = { pledgeFor = myId }) { Text("Contribute") }
                    }
                    if (Repository.isAdmin && loan.pledgedCents > 0) {
                        OutlinedButton(onClick = { Repository.activateLoan(loan.id) }) {
                            Text("Give loan with gathered amount")
                        }
                    }
                    if (Repository.isAdmin) {
                        TextButton(onClick = { Repository.closeLoan(loan.id) }) {
                            Text("Cancel request")
                        }
                    }
                }
                if (loan.status == LoanStatus.ACTIVE && Repository.isAdmin) {
                    if (loan.totalOutstanding == 0L) {
                        Button(onClick = { Repository.closeLoan(loan.id) }) {
                            Text("Approve closure — fully repaid")
                        }
                    } else {
                        OutlinedButton(onClick = { Repository.closeLoan(loan.id) }) {
                            Text("Close (write off ${formatCents(loan.totalOutstanding)})")
                        }
                    }
                }
            }
        }
    }

    // ---- Pledge dialog ----
    pledgeFor?.let { lenderId ->
        AmountDialog(
            title = "Contribute to $borrowerName's loan",
            hint = "Still missing: ${formatCents(loan.requestedCents - loan.pledgedCents)}",
            maxCents = loan.requestedCents - loan.pledgedCents,
            onConfirm = { Repository.pledgeToLoan(loan.id, lenderId, it) },
            onDismiss = { pledgeFor = null }
        )
    }

    // ---- Repay dialog ----
    repayTo?.let { lenderId ->
        AmountDialog(
            title = "Repay ${Repository.personName(lenderId)}",
            hint = "Outstanding: ${formatCents(loan.outstandingFor(lenderId))}",
            maxCents = loan.outstandingFor(lenderId),
            onConfirm = { Repository.recordLoanRepayment(loan.id, lenderId, it) },
            onDismiss = { repayTo = null }
        )
    }
}

@Composable
private fun AmountDialog(
    title: String,
    hint: String,
    maxCents: Long,
    onConfirm: (Long) -> Unit,
    onDismiss: () -> Unit
) {
    var text by remember { mutableStateOf("") }
    val cents = parseAmountToCents(text)
    val valid = cents != null && cents > 0 && cents <= maxCents
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                Text(
                    hint,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text("Amount") },
                    singleLine = true,
                    isError = text.isNotBlank() && !valid,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = valid,
                onClick = {
                    onConfirm(cents!!)
                    onDismiss()
                }
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun NewLoanDialog(onDismiss: () -> Unit) {
    val people = Repository.visiblePeople
    var borrowerId by remember { mutableStateOf(people.firstOrNull()?.id ?: "") }
    var amountText by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    val cents = parseAmountToCents(amountText)
    val valid = borrowerId.isNotEmpty() && cents != null && cents > 0

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New loan request") },
        text = {
            Column {
                Text(
                    "Who needs the loan?",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(6.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(people, key = { it.id }) { person ->
                        FilterChip(
                            selected = person.id == borrowerId,
                            onClick = { borrowerId = person.id },
                            label = { Text(person.name) }
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = amountText,
                    onValueChange = { amountText = it },
                    label = { Text("Amount needed") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("Reason (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    "Everyone will see the request and choose whether to " +
                        "contribute and how much. If it isn't fully funded, you " +
                        "can give the loan with whatever was gathered.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = valid,
                onClick = {
                    Repository.createLoanRequest(borrowerId, cents!!, note)
                    onDismiss()
                }
            ) { Text("Post request") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
