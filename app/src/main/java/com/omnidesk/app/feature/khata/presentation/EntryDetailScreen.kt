package com.omnidesk.app.feature.khata.presentation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.ui.text.input.KeyboardType
import com.omnidesk.app.feature.khata.domain.compoundInterest
import com.omnidesk.app.feature.khata.domain.simpleInterest
import androidx.compose.material3.FilterChip
import androidx.compose.foundation.layout.Row
import com.omnidesk.app.R
import com.omnidesk.app.core.money.formatMoney
import com.omnidesk.app.feature.khata.domain.reminderText
import com.omnidesk.app.ui.components.shareText
import com.omnidesk.app.ui.components.BackButton
import com.omnidesk.app.ui.components.ConfirmDeleteDialog
import com.omnidesk.app.ui.components.EmptyText
import com.omnidesk.app.ui.components.pretty

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EntryDetailScreen(
    id: Long,
    onBack: () -> Unit,
    viewModel: EntryViewModel = hiltViewModel<EntryViewModel, EntryViewModel.Factory> { it.create(id) },
) {
    val state by viewModel.entry.collectAsStateWithLifecycle()
    var paying by rememberSaveable { mutableStateOf(false) }
    var editing by rememberSaveable { mutableStateOf(false) }
    var deleting by rememberSaveable { mutableStateOf(false) }
    var paymentToDelete by rememberSaveable { mutableStateOf<Long?>(null) }
    var showInterest by rememberSaveable { mutableStateOf(false) }
    var interestRate by rememberSaveable { mutableStateOf("12") }
    var compound by rememberSaveable { mutableStateOf(false) }
    val entry = state
    val context = LocalContext.current

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(entry?.person.orEmpty()) },
                navigationIcon = { BackButton(onBack) },
                actions = {
                    IconButton(onClick = { entry?.let { shareText(context, reminderText(it)) } }) {
                        Icon(painterResource(R.drawable.ic_share), "Send reminder")
                    }
                    IconButton(onClick = { editing = true }) {
                        Icon(painterResource(R.drawable.ic_edit), stringResource(R.string.edit))
                    }
                    IconButton(onClick = { deleting = true }) {
                        Icon(painterResource(R.drawable.ic_delete), stringResource(R.string.delete))
                    }
                },
            )
        },
    ) { inner ->
        if (entry == null) return@Scaffold
        LazyColumn(
            Modifier.fillMaxSize().padding(inner),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        stringResource(
                            R.string.left_of,
                            formatMoney(entry.outstandingMinor),
                            formatMoney(entry.amountMinor),
                        ),
                        style = MaterialTheme.typography.headlineSmall,
                    )
                    LinearProgressIndicator(
                        progress = { (entry.paidMinor.toFloat() / entry.amountMinor).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(entry.date.pretty())
                    DueLabel(entry)
                    if (entry.note.isNotEmpty()) Text(entry.note)
                    if (!entry.isSettled) {
                        Button(onClick = { paying = true }, modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.add_payment))
                        }
                        OutlinedButton(onClick = { showInterest = true }, modifier = Modifier.fillMaxWidth()) {
                            Text("Calculate interest")
                        }
                    }
                    Text(stringResource(R.string.payments), style = MaterialTheme.typography.titleMedium)
                }
            }
            if (entry.payments.isEmpty()) item { EmptyText(stringResource(R.string.no_payments)) }
            items(entry.payments, key = { it.id }) { payment ->
                ListItem(
                    headlineContent = { Text(formatMoney(payment.amountMinor)) },
                    supportingContent = {
                        Text(listOf(payment.date.pretty(), payment.note).filter { it.isNotEmpty() }.joinToString(" · "))
                    },
                    trailingContent = {
                        IconButton(onClick = { paymentToDelete = payment.id }) {
                            Icon(painterResource(R.drawable.ic_delete), stringResource(R.string.delete))
                        }
                    },
                )
            }
        }
    }

    if (entry != null) {
        if (paying) PaymentSheet(entry.outstandingMinor, viewModel::addPayment) { paying = false }
        if (editing) EntrySheet(entry, viewModel::save) { editing = false }
    }
    if (deleting) {
        ConfirmDeleteDialog(
            stringResource(R.string.delete_entry_question),
            onConfirm = { viewModel.delete(onBack) },
            onDismiss = { deleting = false },
        )
    }
    if (showInterest && entry != null) {
        val rate = interestRate.toDoubleOrNull()
        val result = if (rate != null && rate > 0) {
            if (compound) compoundInterest(entry.outstandingMinor, entry.date, java.time.LocalDate.now(), rate)
            else simpleInterest(entry.outstandingMinor, entry.date, java.time.LocalDate.now(), rate)
        } else null
        AlertDialog(
            onDismissRequest = { showInterest = false },
            title = { Text("Interest calculator") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        interestRate, { interestRate = it },
                        label = { Text("Annual rate (%)") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(!compound, { compound = false }, { Text("Simple") })
                        FilterChip(compound, { compound = true }, { Text("Compound") })
                    }
                    if (result != null) {
                        Text("Days: ${result.days}")
                        Text("Principal: ${formatMoney(result.principalMinor)}")
                        Text("Interest: ${formatMoney(result.interestMinor)}")
                        Text("Total: ${formatMoney(result.totalMinor)}", style = MaterialTheme.typography.titleMedium)
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showInterest = false }) { Text("Close") } },
        )
    }

    paymentToDelete?.let { paymentId ->
        ConfirmDeleteDialog(
            stringResource(R.string.delete_payment_question),
            onConfirm = { viewModel.deletePayment(paymentId) },
            onDismiss = { paymentToDelete = null },
        )
    }
}
