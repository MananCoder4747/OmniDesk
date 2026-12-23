package com.omnidesk.app.feature.khata.presentation

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Alignment
import com.omnidesk.app.feature.khata.domain.byPerson
import com.omnidesk.app.feature.khata.domain.ledgerCsv
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.omnidesk.app.R
import com.omnidesk.app.core.money.formatMoney
import com.omnidesk.app.feature.khata.domain.LedgerEntry
import com.omnidesk.app.feature.khata.domain.LedgerSummary
import com.omnidesk.app.feature.khata.domain.LedgerType
import com.omnidesk.app.feature.khata.domain.Trip
import com.omnidesk.app.ui.components.BackButton
import com.omnidesk.app.ui.components.EmptyText
import com.omnidesk.app.ui.components.pretty
import java.time.LocalDate

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun KhataScreen(
    onBack: () -> Unit,
    onOpenEntry: (Long) -> Unit,
    onOpenTrip: (Long) -> Unit,
    viewModel: KhataViewModel = hiltViewModel(),
) {
    val ledger by viewModel.ledger.collectAsStateWithLifecycle()
    val trips by viewModel.trips.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableStateOf(0) }
    var showSettled by rememberSaveable { mutableStateOf(false) }
    var adding by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    val context = LocalContext.current
    val csv = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openOutputStream(uri, "wt")?.use {
                    it.write(ledgerCsv(ledger.entries).toByteArray())
                }
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.tool_khata)) },
                navigationIcon = { BackButton(onBack) },
                actions = { TextButton(onClick = { csv.launch("khata.csv") }) { Text("Export") } },
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { adding = true },
                icon = { Icon(painterResource(R.drawable.ic_add), contentDescription = null) },
                text = { Text(stringResource(if (tab != 1) R.string.add_entry else R.string.new_trip)) },
            )
        },
    ) { inner ->
        Column(Modifier.fillMaxSize().padding(inner)) {
            PrimaryTabRow(selectedTabIndex = tab) {
                listOf(R.string.tab_ledger, R.string.tab_trips, R.string.tab_people).forEachIndexed { i, label ->
                    Tab(selected = tab == i, onClick = { tab = i }, text = { Text(stringResource(label)) })
                }
            }
            OutlinedTextField(
                query, { query = it },
                label = { Text("Search") }, singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            )
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (tab == 0) {
                    val visible = ledger.entries.filter {
                        it.isSettled == showSettled && (it.person.contains(query, true) || it.note.contains(query, true))
                    }
                    item { SummaryCard(ledger.summary) }
                    item {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(!showSettled, { showSettled = false }, { Text(stringResource(R.string.filter_open)) })
                            FilterChip(showSettled, { showSettled = true }, { Text(stringResource(R.string.filter_settled)) })
                        }
                    }
                    if (visible.isEmpty()) {
                        item { EmptyText(stringResource(if (showSettled) R.string.empty_settled else R.string.empty_open)) }
                    }
                    items(visible, key = { "e${it.id}" }) {
                        EntryCard(it, onClick = { onOpenEntry(it.id) }, modifier = Modifier.animateItem())
                    }
                } else if (tab == 1) {
                    if (trips.isEmpty()) item { EmptyText(stringResource(R.string.empty_trips)) }
                    items(trips.filter { it.name.contains(query, true) }, key = { "t${it.id}" }) {
                        TripCard(it, onClick = { onOpenTrip(it.id) }, modifier = Modifier.animateItem())
                    }
                } else {
                    val people = byPerson(ledger.entries).filter { it.name.contains(query, true) }
                    if (people.isEmpty()) item { EmptyText("No pending balances.") }
                    items(people, key = { "p${it.name.lowercase()}" }) { person ->
                        Card(
                            onClick = { query = person.name; showSettled = false; tab = 0 },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(Modifier.padding(16.dp)) {
                                Column(Modifier.weight(1f)) {
                                    Text(person.name, style = MaterialTheme.typography.titleMedium)
                                    Text("Open entries: ${person.openCount}", style = MaterialTheme.typography.bodySmall)
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(formatMoney(kotlin.math.abs(person.netMinor)), style = MaterialTheme.typography.titleMedium)
                                    Text(if (person.netMinor >= 0) "You will get" else "You owe")
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (adding) {
        if (tab != 1) EntrySheet(null, viewModel::saveEntry) { adding = false }
        else TripDialog(viewModel::createTrip) { adding = false }
    }
}

@Composable
private fun SummaryCard(summary: LedgerSummary) {
    Card(
        Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.net_balance), style = MaterialTheme.typography.labelLarge)
            Text(formatMoney(summary.netMinor), style = MaterialTheme.typography.headlineMedium)
            Row(Modifier.fillMaxWidth()) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.to_receive), style = MaterialTheme.typography.labelMedium)
                    Text(formatMoney(summary.toReceiveMinor), style = MaterialTheme.typography.titleMedium)
                }
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.to_pay), style = MaterialTheme.typography.labelMedium)
                    Text(formatMoney(summary.toPayMinor), style = MaterialTheme.typography.titleMedium)
                }
            }
            if (summary.overdueCount > 0) {
                Text(stringResource(R.string.overdue_count, summary.overdueCount), color = MaterialTheme.colorScheme.error)
            }
        }
    }
}

/** "Due …", "Overdue since …" or "Settled", shared by the list and the detail screen. */
@Composable
fun DueLabel(entry: LedgerEntry) {
    val overdue = entry.isOverdue(LocalDate.now())
    val text = when {
        entry.isSettled -> stringResource(R.string.settled)
        entry.dueDate == null -> return
        overdue -> stringResource(R.string.overdue_since, entry.dueDate.pretty())
        else -> stringResource(R.string.due_on, entry.dueDate.pretty())
    }
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = if (overdue) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun EntryCard(entry: LedgerEntry, onClick: () -> Unit, modifier: Modifier) {
    Card(onClick = onClick, modifier = modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row {
                Column(Modifier.weight(1f)) {
                    Text(entry.person, style = MaterialTheme.typography.titleMedium)
                    Text(
                        stringResource(if (entry.type == LedgerType.LENT) R.string.i_lent else R.string.i_borrowed),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Text(
                    formatMoney(if (entry.isSettled) entry.amountMinor else entry.outstandingMinor),
                    style = MaterialTheme.typography.titleMedium,
                )
            }
            if (entry.paidMinor > 0 && !entry.isSettled) {
                LinearProgressIndicator(
                    progress = { entry.paidMinor.toFloat() / entry.amountMinor },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            DueLabel(entry)
        }
    }
}

@Composable
private fun TripCard(trip: Trip, onClick: () -> Unit, modifier: Modifier) {
    Card(onClick = onClick, modifier = modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(trip.name, style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.members_count, trip.members.size), style = MaterialTheme.typography.bodySmall)
            Text(stringResource(R.string.total_spent, formatMoney(trip.totalSpentMinor)))
        }
    }
}
