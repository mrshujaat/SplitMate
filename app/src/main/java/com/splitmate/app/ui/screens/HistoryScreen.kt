package com.splitmate.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.splitmate.app.data.Repository
import com.splitmate.app.model.Cycle
import com.splitmate.app.model.ExpenseType
import com.splitmate.app.model.Ledger
import com.splitmate.app.ui.DottedLeader
import com.splitmate.app.ui.SectionLabel
import com.splitmate.app.ui.formatCents
import com.splitmate.app.ui.formatDayYear
import com.splitmate.app.ui.theme.MoneyStyle

@Composable
fun HistoryScreen() {
    val past = Repository.state.pastCycles

    Column(
        Modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp)
    ) {
        SectionLabel("Closed cycles")
        if (past.isEmpty()) {
            EmptyHint("No closed cycles yet. When everyone settles up and you start a new cycle, the old one lands here.")
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 120.dp)
            ) {
                items(past, key = { it.id }) { cycle ->
                    CycleCard(cycle)
                }
            }
        }
    }
}

@Composable
private fun CycleCard(cycle: Cycle) {
    var expanded by remember { mutableStateOf(false) }
    val totalJoint = Ledger.totalJoint(cycle)

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { expanded = !expanded },
        shape = MaterialTheme.shapes.medium
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = formatDayYear(cycle.startedAt) +
                            (cycle.closedAt?.let { " — " + formatDayYear(it) } ?: ""),
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        text = "${cycle.expenses.size} expenses · ${cycle.payments.size} payments",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(formatCents(totalJoint), style = MoneyStyle)
                Icon(
                    if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = if (expanded) "Collapse" else "Expand",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (expanded) {
                Spacer(Modifier.height(12.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                Spacer(Modifier.height(12.dp))

                if (cycle.expenses.isNotEmpty()) {
                    Text(
                        "EXPENSES",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(6.dp))
                    cycle.expenses.sortedByDescending { it.timestamp }.forEach { e ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${Repository.personName(e.personId)} · " +
                                    e.description.ifBlank {
                                        if (e.type == ExpenseType.JOINT) "Joint" else "Personal"
                                    },
                                style = MaterialTheme.typography.bodyMedium
                            )
                            DottedLeader(MaterialTheme.colorScheme.outline)
                            Text(
                                formatCents(e.amountCents),
                                style = MoneyStyle,
                                color = if (e.type == ExpenseType.JOINT)
                                    MaterialTheme.colorScheme.onSurface
                                else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                if (cycle.payments.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "SETTLEMENTS",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(6.dp))
                    cycle.payments.forEach { p ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${Repository.personName(p.fromId)} paid ${Repository.personName(p.toId)}",
                                style = MaterialTheme.typography.bodyMedium
                            )
                            DottedLeader(MaterialTheme.colorScheme.outline)
                            Text(formatCents(p.amountCents), style = MoneyStyle)
                        }
                    }
                }
            }
        }
    }
}
