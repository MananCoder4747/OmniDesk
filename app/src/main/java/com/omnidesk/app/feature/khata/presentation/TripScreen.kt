package com.omnidesk.app.feature.khata.presentation

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.omnidesk.app.R
import com.omnidesk.app.core.money.formatMoney
import com.omnidesk.app.feature.khata.domain.netBalances
import com.omnidesk.app.feature.khata.domain.settleUp
import com.omnidesk.app.feature.khata.domain.tripReport
import com.omnidesk.app.ui.components.shareText
import com.omnidesk.app.ui.components.BackButton
import com.omnidesk.app.ui.components.ConfirmDeleteDialog
import com.omnidesk.app.ui.components.pretty
import kotlin.math.abs

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TripScreen(
    id: Long,
    onBack: () -> Unit,
    viewModel: TripViewModel = hiltViewModel<TripViewModel, TripViewModel.Factory> { it.create(id) },
) {
    val state by viewModel.trip.collectAsStateWithLifecycle()
    var addingExpense by rememberSaveable { mutableStateOf(false) }
    var addingMember by rememberSaveable { mutableStateOf(false) }
    var deleting by rememberSaveable { mutableStateOf(false) }
    var editingId by rememberSaveable { mutableStateOf<Long?>(null) }
    var expenseToDelete by rememberSaveable { mutableStateOf<Long?>(null) }
    val trip = state
    val settlementTitle = stringResource(R.string.settlement)
    val context = LocalContext.current

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(trip?.name.orEmpty()) },
                navigationIcon = { BackButton(onBack) },
                actions = {
                    IconButton(onClick = { trip?.let { shareText(context, tripReport(it)) } }) {
                        Icon(painterResource(R.drawable.ic_share), "Share report")
                    }
                    TextButton(onClick = { addingMember = true }) { Text(stringResource(R.string.add_member)) }
                    IconButton(onClick = { deleting = true }) {
                        Icon(painterResource(R.drawable.ic_delete), stringResource(R.string.delete))
                    }
                },
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { addingExpense = true },
                icon = { Icon(painterResource(R.drawable.ic_add), contentDescription = null) },
                text = { Text(stringResource(R.string.add_expense)) },
            )
        },
    ) { inner ->
        if (trip == null) return@Scaffold
        val names = trip.members.associate { it.id to it.name }
        val balances = netBalances(trip.members, trip.expenses)
        val plan = settleUp(balances)

        LazyColumn(
            Modifier.fillMaxSize().padding(inner),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            item {
                Text(
                    stringResource(R.string.total_spent, formatMoney(trip.totalSpentMinor)),
                    style = MaterialTheme.typography.headlineSmall,
                )
            }
            item { Heading(stringResource(R.string.balances)) }
            items(trip.members, key = { "m${it.id}" }) { member ->
                val balance = balances[member.id] ?: 0L
                ListItem(
                    headlineContent = { Text(member.name) },
                    trailingContent = {
                        Text(
                            when {
                                balance > 0 -> stringResource(R.string.gets_back, formatMoney(balance))
                                balance < 0 -> stringResource(R.string.owes, formatMoney(abs(balance)))
                                else -> stringResource(R.string.settled)
                            },
                            color = if (balance < 0) MaterialTheme.colorScheme.error
                            else MaterialTheme.colorScheme.onSurface,
                        )
                    },
                )
            }
            if (plan.isNotEmpty()) item { Heading(stringResource(R.string.settle_up)) }
            items(plan, key = { "s${it.fromId}-${it.toId}" }) { step ->
                ListItem(
                    headlineContent = {
                        Text(
                            stringResource(
                                R.string.pays,
                                names[step.fromId].orEmpty(),
                                names[step.toId].orEmpty(),
                                formatMoney(step.amountMinor),
                            )
                        )
                    },
                    trailingContent = {
                        TextButton(onClick = { viewModel.markPaid(step, settlementTitle) }) {
                            Text(stringResource(R.string.mark_paid))
                        }
                    },
                )
            }
            if (trip.expenses.isNotEmpty()) item { Heading(stringResource(R.string.expenses)) }
            items(trip.expenses, key = { "x${it.id}" }) { expense ->
                val payer = names[expense.paidById].orEmpty()
                ListItem(
                    headlineContent = {
                        Text(
                            if (expense.isSettlement) {
                                stringResource(R.string.paid_to, payer, names[expense.shares.keys.firstOrNull()].orEmpty())
                            } else expense.title
                        )
                    },
                    supportingContent = {
                        val who = if (expense.isSettlement) settlementTitle
                        else stringResource(R.string.paid_by_name, payer)
                        Text("$who · ${expense.date.pretty()} · ${formatMoney(expense.amountMinor)}")
                    },
                    trailingContent = {
                        IconButton(onClick = { expenseToDelete = expense.id }) {
                            Icon(painterResource(R.drawable.ic_delete), stringResource(R.string.delete))
                        }
                    },
                    modifier = Modifier.animateItem()
                        .clickable(enabled = !expense.isSettlement) { editingId = expense.id },
                )
            }
        }
    }

    if (trip != null) {
        if (addingExpense) ExpenseSheet(trip.members, null, viewModel::addExpense) { addingExpense = false }
        trip.expenses.firstOrNull { it.id == editingId }?.let { expense ->
            ExpenseSheet(trip.members, expense, viewModel::addExpense) { editingId = null }
        }
        if (addingMember) MemberDialog(trip.members, viewModel::addMember) { addingMember = false }
    }
    if (deleting) {
        ConfirmDeleteDialog(
            stringResource(R.string.delete_trip_question),
            onConfirm = { viewModel.delete(onBack) },
            onDismiss = { deleting = false },
        )
    }
    expenseToDelete?.let { expenseId ->
        ConfirmDeleteDialog(
            stringResource(R.string.delete_expense_question),
            onConfirm = { viewModel.deleteExpense(expenseId) },
            onDismiss = { expenseToDelete = null },
        )
    }
}

@Composable
private fun Heading(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 16.dp, bottom = 4.dp))
}
