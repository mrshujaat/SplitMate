package com.splitmate.app.ui.screens

import androidx.compose.foundation.Image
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Celebration
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Gavel
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.ReceiptLong
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.splitmate.app.data.ImageStore
import com.splitmate.app.data.Repository
import com.splitmate.app.drive.DriveSync
import com.splitmate.app.model.DisputeStatus
import com.splitmate.app.model.Expense
import com.splitmate.app.model.ExpenseType
import com.splitmate.app.model.Ledger
import com.splitmate.app.model.Person
import com.splitmate.app.model.Transfer
import com.splitmate.app.ui.Avatar
import com.splitmate.app.ui.DottedLeader
import com.splitmate.app.ui.SectionLabel
import com.splitmate.app.ui.formatCents
import com.splitmate.app.ui.parseAmountToCents
import com.splitmate.app.ui.formatDay
import com.splitmate.app.ui.theme.HeroGradient
import com.splitmate.app.ui.theme.MoneyStyle
import com.splitmate.app.ui.theme.MoneyStyleLarge
import com.splitmate.app.ui.theme.Negative
import com.splitmate.app.ui.theme.Positive

@Composable
fun HomeScreen() {
    val state = Repository.state
    val people = Repository.visiblePeople
    val cycle = state.currentCycle
    var detailExpense by remember { mutableStateOf<Expense?>(null) }
    var editExpense by remember { mutableStateOf<Expense?>(null) }

    // Sub-tabs depend on role:
    // Admin/Moderator: Ledger | SplitMate | Personal
    // Member:          Ledger | Joint    | Personal
    val tabs = if (Repository.canManage) listOf("Ledger", "SplitMate", "Loans", "Insights", "Personal")
    else listOf("Ledger", "Joint", "Loans", "Insights", "Personal")
    var subTab by rememberSaveable { mutableStateOf(0) }
    if (subTab >= tabs.size) subTab = 0

    Column(Modifier.fillMaxSize()) {
        LazyRow(
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(tabs.size) { index ->
                FilterChip(
                    selected = subTab == index,
                    onClick = { subTab = index },
                    label = { Text(tabs[index]) }
                )
            }
        }

        if (people.isEmpty()) {
            LazyColumn(contentPadding = PaddingValues(20.dp)) {
                item {
                    EmptyHint(
                        "No members yet.\nThe Admin adds members (by email) on the People tab."
                    )
                }
            }
            return@Column
        }

        when (tabs[subTab]) {
            "Ledger" -> LedgerTab(onOpen = { detailExpense = it })
            "SplitMate" -> SplitTab(people = people)
            "Loans" -> LoansTab()
            "Insights" -> InsightsTab()
            "Joint" -> MyEntriesTab(joint = true, onOpen = { detailExpense = it })
            "Personal" ->
                if (Repository.isAdmin) AdminPersonalTab(onOpen = { detailExpense = it })
                else MyEntriesTab(joint = false, onOpen = { detailExpense = it })
        }
    }

    detailExpense?.let { e ->
        ExpenseDetailDialog(
            expense = e,
            onDismiss = { detailExpense = null },
            onEdit = {
                detailExpense = null
                editExpense = e
            }
        )
    }
    editExpense?.let { e ->
        AddExpenseSheet(editing = e, onDismiss = { editExpense = null })
    }
}

// ---------------- Ledger tab: everyone's joint expenses ----------------

@Composable
private fun LedgerTab(onOpen: (Expense) -> Unit) {
    val cycle = Repository.state.currentCycle
    val totalJoint = Ledger.totalJoint(cycle)
    val joint = cycle.expenses.filter { it.type == ExpenseType.JOINT }
    val openDisputes = Repository.visibleDisputes.count { it.status == DisputeStatus.OPEN }
    val net = Ledger.netBalances(Repository.visiblePeople, cycle, Repository.state.loans)
    val myBalance = Repository.myPerson?.let { net[it.id] }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 120.dp)
    ) {
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(MaterialTheme.shapes.large)
                    .background(HeroGradient)
                    .padding(horizontal = 26.dp, vertical = 26.dp)
            ) {
                Column {
                    Text(
                        text = "Joint spend · since ${formatDay(cycle.startedAt)}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.75f)
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(formatCents(totalJoint), style = MoneyStyleLarge, color = Color.White)
                    myBalance?.let { b ->
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = when {
                                b > 0 -> "You get back ${formatCents(b)}"
                                b < 0 -> "You owe ${formatCents(-b)}"
                                else -> "You're settled"
                            },
                            style = MaterialTheme.typography.titleMedium,
                            color = Color.White.copy(alpha = 0.9f)
                        )
                    }
                }
            }
        }

        run {
            val me = Repository.myPerson
            val income = me?.incomeCents ?: 0L
            if (income > 0) {
                val spend = Repository.mySpendThisCycleCents()
                if (spend > income) {
                    item {
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 12.dp),
                            shape = MaterialTheme.shapes.medium,
                            colors = CardDefaults.cardColors(
                                containerColor = Negative.copy(alpha = 0.12f)
                            )
                        ) {
                            Column(Modifier.padding(16.dp)) {
                                Text(
                                    "You've spent more than your income this month",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = Negative
                                )
                                Text(
                                    "Spent ${formatCents(spend)} (your joint shares + " +
                                        "personal) vs income ${formatCents(income)}.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }

        if (openDisputes > 0) {
            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp),
                    shape = MaterialTheme.shapes.medium,
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant
                    )
                ) {
                    Row(
                        Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Rounded.Gavel,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            "$openDisputes open dispute${if (openDisputes > 1) "s" else ""} — " +
                                "see the Disputes tab",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }
        }

        item { SectionLabel("All joint expenses (who added what)") }
        if (joint.isEmpty()) {
            item { EmptyHint("No joint expenses yet. Add one with the + button.") }
        } else {
            item {
                Card(shape = MaterialTheme.shapes.medium) {
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                        joint.sortedByDescending { it.timestamp }.forEach { e ->
                            ExpenseRow(e, showAddedBy = true, onOpen = { onOpen(e) })
                        }
                    }
                }
            }
        }
    }
}

// ---------------- SplitMate tab: balances & who owes whom ----------------

@Composable
private fun SplitTab(people: List<Person>) {
    val cycle = Repository.state.currentCycle
    val net = Ledger.netBalances(people, cycle, Repository.state.loans)
    val transfers = Ledger.transfers(net)
    val hasActivity = cycle.expenses.isNotEmpty() || cycle.payments.isNotEmpty()
    val allSettled = hasActivity && transfers.isEmpty()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 120.dp)
    ) {
        item { SectionLabel("Balances this cycle") }
        item {
            Card(shape = MaterialTheme.shapes.medium) {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                    val shown = people.filter { it.active || (net[it.id] ?: 0L) != 0L }
                    shown.forEachIndexed { index, person ->
                        val balance = net[person.id] ?: 0L
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Avatar(person)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    person.name + if (!person.active) "  (left)" else "",
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Text(
                                    text = when {
                                        !person.active && balance != 0L ->
                                            "excluded — must settle before account closes"
                                        balance > 0 -> "gets back"
                                        balance < 0 -> "owes"
                                        else -> "settled"
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text(
                                text = (if (balance > 0) "+" else if (balance < 0) "−" else "") +
                                    formatCents(kotlin.math.abs(balance)),
                                style = MoneyStyle,
                                color = when {
                                    balance > 0 -> Positive
                                    balance < 0 -> Negative
                                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                        }
                        if (index != shown.lastIndex) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                        }
                    }
                }
            }
        }

        item { SectionLabel("Who owes whom (includes active loans)") }
        if (transfers.isEmpty()) {
            item {
                if (allSettled) AllSettledCard()
                else EmptyHint("Nothing to settle yet.")
            }
        } else {
            items(transfers, key = { it.fromId + it.toId + it.amountCents }) { t ->
                TransferRow(t)
            }
        }

        if (cycle.payments.isNotEmpty()) {
            item { SectionLabel("Payments this cycle") }
            item {
                val uriHandler = LocalUriHandler.current
                Card(shape = MaterialTheme.shapes.medium) {
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                        cycle.payments.sortedByDescending { it.timestamp }.forEach { p ->
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        "${Repository.personName(p.fromId)} → " +
                                            Repository.personName(p.toId),
                                        style = MaterialTheme.typography.titleMedium
                                    )
                                    Text(
                                        formatDay(p.timestamp),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (p.proofDriveId != null) {
                                    TextButton(onClick = {
                                        runCatching {
                                            uriHandler.openUri(DriveSync.viewLink(p.proofDriveId))
                                        }
                                    }) { Text("Proof") }
                                }
                                Text(formatCents(p.amountCents), style = MoneyStyle, color = Positive)
                            }
                        }
                    }
                }
            }
        }
    }
}

// ---------------- Insights tab: where the money goes ----------------

@Composable
private fun InsightsTab() {
    val cycle = Repository.state.currentCycle
    val joint = cycle.expenses.filter { it.type == ExpenseType.JOINT }
    val total = joint.sumOf { it.amountCents }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 120.dp)
    ) {
        if (joint.isEmpty()) {
            item { EmptyHint("No joint expenses this cycle yet — nothing to analyse.") }
            return@LazyColumn
        }

        item { SectionLabel("Spending by category") }
        item {
            Card(shape = MaterialTheme.shapes.medium) {
                Column(Modifier.padding(16.dp)) {
                    val byCategory = joint.groupBy { it.category }
                        .mapValues { (_, v) -> v.sumOf { it.amountCents } }
                        .toList()
                        .sortedByDescending { it.second }
                    byCategory.forEach { (cat, amount) ->
                        val fraction = if (total > 0) amount.toFloat() / total else 0f
                        Column(Modifier.padding(vertical = 6.dp)) {
                            Row(
                                Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(cat, style = MaterialTheme.typography.titleMedium)
                                DottedLeader(MaterialTheme.colorScheme.outline)
                                Text(
                                    "${formatCents(amount)} · ${(fraction * 100).toInt()}%",
                                    style = MoneyStyle
                                )
                            }
                            Spacer(Modifier.height(4.dp))
                            LinearProgressIndicator(
                                progress = { fraction },
                                modifier = Modifier.fillMaxWidth(),
                                trackColor = MaterialTheme.colorScheme.surfaceVariant
                            )
                        }
                    }
                }
            }
        }

        item { SectionLabel("Who paid the most") }
        item {
            Card(shape = MaterialTheme.shapes.medium) {
                Column(Modifier.padding(16.dp)) {
                    val byPayer = joint.groupBy { it.personId }
                        .mapValues { (_, v) -> v.sumOf { it.amountCents } }
                        .toList()
                        .sortedByDescending { it.second }
                    byPayer.forEach { (pid, amount) ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                Repository.personName(pid),
                                style = MaterialTheme.typography.titleMedium
                            )
                            DottedLeader(MaterialTheme.colorScheme.outline)
                            Text(formatCents(amount), style = MoneyStyle)
                        }
                    }
                }
            }
        }

        item { SectionLabel("Cycle summary") }
        item {
            Card(shape = MaterialTheme.shapes.medium) {
                Column(Modifier.padding(16.dp)) {
                    val biggest = joint.maxByOrNull { it.amountCents }
                    Text(
                        "Total joint spend: ${formatCents(total)}",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        "${joint.size} expenses since ${formatDay(cycle.startedAt)}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (biggest != null) {
                        Text(
                            "Biggest: ${biggest.description.ifBlank { "expense" }} " +
                                "(${formatCents(biggest.amountCents)}) by " +
                                Repository.personName(biggest.personId),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

// ---------------- Member tabs: own joint / own personal ----------------

@Composable
private fun MyEntriesTab(joint: Boolean, onOpen: (Expense) -> Unit) {
    val cycle = Repository.state.currentCycle
    val me = Repository.currentUserEmail
    val myPersonId = Repository.myPerson?.id
    val list = cycle.expenses.filter { e ->
        val mine = (e.addedByEmail != null && e.addedByEmail.equals(me, true)) ||
            e.personId == myPersonId
        mine && (if (joint) e.type == ExpenseType.JOINT else e.type == ExpenseType.PERSONAL)
    }.sortedByDescending { it.timestamp }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 120.dp)
    ) {
        item {
            SectionLabel(
                if (joint) "Your joint entries this cycle"
                else "Your personal expenses (private — only you and the Admin can see these)"
            )
        }
        if (list.isEmpty()) {
            item { EmptyHint("Nothing here yet.") }
        } else {
            item {
                Card(shape = MaterialTheme.shapes.medium) {
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                        list.forEach { e -> ExpenseRow(e, showAddedBy = false, onOpen = { onOpen(e) }) }
                    }
                }
            }
        }
    }
}

// ---------------- Admin Personal tab: per-person personal expenses ----------------

@Composable
private fun AdminPersonalTab(onOpen: (Expense) -> Unit) {
    val people = Repository.visiblePeople
    val me = Repository.myPerson
    var selectedId by rememberSaveable { mutableStateOf(me?.id ?: people.firstOrNull()?.id ?: "") }
    val cycle = Repository.state.currentCycle
    val list = cycle.expenses
        .filter { it.type == ExpenseType.PERSONAL && it.personId == selectedId }
        .sortedByDescending { it.timestamp }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 120.dp)
    ) {
        item { SectionLabel("Personal expenses — pick a person") }
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(people, key = { it.id }) { person ->
                    FilterChip(
                        selected = person.id == selectedId,
                        onClick = { selectedId = person.id },
                        label = { Text(if (person.id == me?.id) "My Expense" else person.name) }
                    )
                }
            }
        }
        item { Spacer(Modifier.height(10.dp)) }
        if (list.isEmpty()) {
            item { EmptyHint("No personal expenses for ${Repository.personName(selectedId)} this cycle.") }
        } else {
            item {
                Card(shape = MaterialTheme.shapes.medium) {
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                        list.forEach { e -> ExpenseRow(e, showAddedBy = true, onOpen = { onOpen(e) }) }
                    }
                }
            }
        }
    }
}

// ---------------- Shared pieces ----------------

@Composable
private fun TransferRow(t: Transfer) {
    var showPayDialog by remember { mutableStateOf(false) }
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 10.dp),
        shape = MaterialTheme.shapes.medium
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    Repository.personName(t.fromId),
                    style = MaterialTheme.typography.titleMedium,
                    color = Negative
                )
                Spacer(Modifier.width(6.dp))
                Icon(
                    Icons.Rounded.ArrowForward,
                    contentDescription = "pays",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    Repository.personName(t.toId),
                    style = MaterialTheme.typography.titleMedium,
                    color = Positive
                )
                DottedLeader(MaterialTheme.colorScheme.outline)
                Text(formatCents(t.amountCents), style = MoneyStyle)
            }
            Spacer(Modifier.height(12.dp))
            Button(
                onClick = { showPayDialog = true },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                Text("Record payment")
            }
        }
    }
    if (showPayDialog) {
        RecordPaymentDialog(t, onDismiss = { showPayDialog = false })
    }
}

/**
 * Records a full or PARTIAL payment, with an optional photo proof (bank
 * transfer screenshot) uploaded to the shared Drive folder for everyone.
 */
@Composable
private fun RecordPaymentDialog(t: Transfer, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var amountText by remember { mutableStateOf((t.amountCents / 100.0).toString()) }
    var proofUri by remember { mutableStateOf<android.net.Uri?>(null) }
    var saving by remember { mutableStateOf(false) }
    val mediaFolderId = Repository.state.driveMediaFolderId
    val picker = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.GetContent()
    ) { uri -> if (uri != null) proofUri = uri }

    val cents = parseAmountToCents(amountText)
    val valid = cents != null && cents > 0 && cents <= t.amountCents

    AlertDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        title = { Text("Record payment") },
        text = {
            Column {
                Text(
                    "${Repository.personName(t.fromId)} pays ${Repository.personName(t.toId)}. " +
                        "Full amount owed: ${formatCents(t.amountCents)}. Enter a smaller " +
                        "amount for a partial payment — the rest stays owed.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = amountText,
                    onValueChange = { amountText = it },
                    label = { Text("Amount") },
                    singleLine = true,
                    isError = amountText.isNotBlank() && !valid,
                    modifier = Modifier.fillMaxWidth()
                )
                if (cents != null && cents > t.amountCents) {
                    Text(
                        "Can't pay more than what's owed.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Negative
                    )
                }
                Spacer(Modifier.height(10.dp))
                if (mediaFolderId != null) {
                    OutlinedButton(onClick = { picker.launch("image/*") }) {
                        Text(
                            if (proofUri != null) "Proof photo attached ✓"
                            else "Attach proof photo (uploads to shared Drive)"
                        )
                    }
                } else {
                    Text(
                        "Tip: the Admin can create a shared media folder in " +
                            "Settings to attach payment-proof photos here.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = valid && !saving,
                onClick = {
                    saving = true
                    scope.launch {
                        var proofId: String? = null
                        val uri = proofUri
                        if (uri != null && mediaFolderId != null) {
                            proofId = runCatching {
                                val bytes = context.contentResolver
                                    .openInputStream(uri)?.use { it.readBytes() }
                                    ?: error("read failed")
                                val mime = context.contentResolver.getType(uri) ?: "image/jpeg"
                                DriveSync.uploadImage(
                                    context, mediaFolderId, bytes, mime,
                                    "proof-${System.currentTimeMillis()}.jpg"
                                )
                            }.getOrNull()
                        }
                        Repository.registerPayment(t, cents!!, proofId)
                        saving = false
                        onDismiss()
                    }
                }
            ) { Text(if (saving) "Saving…" else "Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !saving) { Text("Cancel") }
        }
    )
}

@Composable
private fun AllSettledCard() {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                Icons.Rounded.Celebration,
                contentDescription = null,
                tint = Positive,
                modifier = Modifier.size(36.dp)
            )
            Spacer(Modifier.height(10.dp))
            Text("All settled up", style = MaterialTheme.typography.titleMedium)
            Text(
                "Everyone is even. Close this cycle to start a fresh count from today.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(14.dp))
            if (Repository.canManage) {
                Button(onClick = { Repository.startNewCycle() }) {
                    Text("Close cycle & start new")
                }
            } else {
                Text(
                    "An Admin or Moderator can close this cycle.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun ExpenseRow(e: Expense, showAddedBy: Boolean, onOpen: () -> Unit) {
    val context = LocalContext.current
    val person = Repository.state.people.firstOrNull { it.id == e.personId }
    val hasPhoto = remember(e.id, ImageStore.version) {
        ImageStore.exists(context, ImageStore.KIND_RECEIPT, e.id)
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onOpen() }
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        person?.let { Avatar(it, size = 34.dp) } ?: Spacer(Modifier.size(34.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = e.description.ifBlank {
                        if (e.items.isNotEmpty()) "Receipt"
                        else if (e.type == ExpenseType.JOINT) "Joint expense"
                        else "Personal expense"
                    },
                    style = MaterialTheme.typography.titleMedium
                )
                if (hasPhoto) {
                    Spacer(Modifier.width(6.dp))
                    Icon(
                        Icons.Rounded.Image,
                        contentDescription = "Has receipt photo",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(15.dp)
                    )
                }
                if (e.receiptUrl != null) {
                    Spacer(Modifier.width(6.dp))
                    Icon(
                        Icons.Rounded.Link,
                        contentDescription = "Has receipt link",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(15.dp)
                    )
                }
            }
            Text(
                text = buildString {
                    append(person?.name ?: "?")
                    if (showAddedBy && e.addedByEmail != null &&
                        !e.addedByEmail.equals(person?.email, true)
                    ) {
                        append(" (added by ${Repository.personNameByEmail(e.addedByEmail)})")
                    }
                    if (e.items.isNotEmpty()) append(" · ${e.items.size} items")
                    append(" · ${formatDay(e.timestamp)}")
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Text(
            text = "−" + formatCents(e.amountCents),
            style = MoneyStyle,
            color = if (e.type == ExpenseType.JOINT) Negative
            else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun ExpenseDetailDialog(expense: Expense, onDismiss: () -> Unit, onEdit: () -> Unit) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val bitmap = remember(expense.id, ImageStore.version) {
        ImageStore.load(context, ImageStore.KIND_RECEIPT, expense.id)
    }
    val participants = expense.participantIds
        .mapNotNull { id -> Repository.state.people.firstOrNull { it.id == id }?.name }

    Dialog(onDismissRequest = onDismiss) {
        Card(shape = MaterialTheme.shapes.large) {
            Column(
                Modifier
                    .padding(20.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Text(
                    expense.description.ifBlank { "Expense" },
                    style = MaterialTheme.typography.headlineMedium
                )
                Text(
                    "${Repository.personName(expense.personId)} · ${formatDay(expense.timestamp)}" +
                        (expense.addedByEmail?.let {
                            " · added by ${Repository.personNameByEmail(it)}"
                        } ?: ""),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    "Category: ${expense.category}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (expense.type == ExpenseType.JOINT && participants.isNotEmpty()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Shared by: ${participants.joinToString(", ")}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.height(12.dp))

                if (expense.items.isNotEmpty()) {
                    expense.items.forEach { item ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(item.name, style = MaterialTheme.typography.bodyMedium)
                            DottedLeader(MaterialTheme.colorScheme.outline)
                            Text(formatCents(item.amountCents), style = MoneyStyle)
                        }
                    }
                    HorizontalDivider(
                        Modifier.padding(vertical = 8.dp),
                        color = MaterialTheme.colorScheme.outline
                    )
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Total", style = MaterialTheme.typography.titleMedium)
                    DottedLeader(MaterialTheme.colorScheme.outline)
                    Text(
                        formatCents(expense.amountCents),
                        style = MoneyStyle,
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                expense.receiptDriveId?.let { id ->
                    Spacer(Modifier.height(10.dp))
                    TextButton(onClick = {
                        runCatching { uriHandler.openUri(DriveSync.viewLink(id)) }
                    }) {
                        Icon(
                            Icons.Rounded.Image,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("View receipt photo (Drive)")
                    }
                }
                expense.receiptUrl?.let { url ->
                    Spacer(Modifier.height(10.dp))
                    TextButton(onClick = { runCatching { uriHandler.openUri(url) } }) {
                        Icon(
                            Icons.Rounded.Link,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Open receipt link")
                    }
                }

                bitmap?.let {
                    Spacer(Modifier.height(10.dp))
                    Image(
                        bitmap = it.asImageBitmap(),
                        contentDescription = "Receipt photo",
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(MaterialTheme.shapes.medium)
                    )
                }

                Spacer(Modifier.height(10.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    if (Repository.canManage) {
                        TextButton(onClick = onEdit) {
                            Icon(
                                Icons.Rounded.Edit,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text("Edit")
                        }
                    }
                    if (Repository.canDeleteExpense(expense)) {
                        TextButton(onClick = {
                            Repository.deleteExpense(expense.id)
                            ImageStore.delete(context, ImageStore.KIND_RECEIPT, expense.id)
                            onDismiss()
                        }) {
                            Icon(
                                Icons.Rounded.Delete,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                                tint = Negative
                            )
                            Spacer(Modifier.width(4.dp))
                            Text("Delete", color = Negative)
                        }
                    }
                    TextButton(onClick = onDismiss) { Text("Close") }
                }
            }
        }
    }
}

@Composable
fun EmptyHint(text: String) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            Icons.Rounded.ReceiptLong,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(32.dp)
        )
        Spacer(Modifier.height(10.dp))
        Text(
            text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}
