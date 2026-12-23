package com.omnidesk.app.feature.khata.presentation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.omnidesk.app.R
import com.omnidesk.app.core.money.formatMoney
import com.omnidesk.app.core.money.parseMoney
import com.omnidesk.app.core.money.toInputText
import com.omnidesk.app.feature.khata.domain.Expense
import com.omnidesk.app.feature.khata.domain.LedgerEntry
import com.omnidesk.app.feature.khata.domain.LedgerType
import com.omnidesk.app.feature.khata.domain.Member
import com.omnidesk.app.feature.khata.domain.Payment
import com.omnidesk.app.feature.khata.domain.splitEqually
import com.omnidesk.app.ui.components.DateField
import java.time.LocalDate

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FormSheet(title: String, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).imePadding()
                .padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(title, style = MaterialTheme.typography.titleLarge)
            content()
        }
    }
}

@Composable
private fun TextInput(
    value: String,
    onChange: (String) -> Unit,
    label: String,
    number: Boolean = false,
    error: String? = null,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        singleLine = true,
        isError = error != null,
        supportingText = error?.let { { Text(it) } },
        keyboardOptions = KeyboardOptions(
            keyboardType = if (number) KeyboardType.Decimal else KeyboardType.Text,
            capitalization = if (number) KeyboardCapitalization.None else KeyboardCapitalization.Sentences,
        ),
        modifier = Modifier.fillMaxWidth(),
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EntrySheet(existing: LedgerEntry?, onSave: (LedgerEntry) -> Unit, onDismiss: () -> Unit) {
    var type by rememberSaveable { mutableStateOf(existing?.type ?: LedgerType.LENT) }
    var person by rememberSaveable { mutableStateOf(existing?.person.orEmpty()) }
    var amount by rememberSaveable { mutableStateOf(existing?.let { toInputText(it.amountMinor) }.orEmpty()) }
    var note by rememberSaveable { mutableStateOf(existing?.note.orEmpty()) }
    var day by rememberSaveable { mutableStateOf((existing?.date ?: LocalDate.now()).toEpochDay()) }
    var due by rememberSaveable { mutableStateOf(existing?.dueDate?.toEpochDay()) }

    val minor = parseMoney(amount)
    val paid = existing?.paidMinor ?: 0L
    val belowPaid = minor != null && minor < paid

    FormSheet(stringResource(if (existing == null) R.string.add_entry else R.string.edit_entry), onDismiss) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LedgerType.entries.forEach {
                FilterChip(
                    selected = type == it,
                    onClick = { type = it },
                    label = { Text(stringResource(if (it == LedgerType.LENT) R.string.i_lent else R.string.i_borrowed)) },
                )
            }
        }
        TextInput(person, { person = it }, stringResource(R.string.person))
        TextInput(
            amount, { amount = it }, stringResource(R.string.amount), number = true,
            error = if (belowPaid) stringResource(R.string.amount_below_paid, formatMoney(paid)) else null,
        )
        DateField(stringResource(R.string.date), LocalDate.ofEpochDay(day), { if (it != null) day = it.toEpochDay() })
        DateField(
            stringResource(R.string.due_date), due?.let(LocalDate::ofEpochDay),
            { due = it?.toEpochDay() }, clearable = true,
        )
        TextInput(note, { note = it }, stringResource(R.string.note))
        Button(
            enabled = person.isNotBlank() && minor != null && !belowPaid,
            onClick = {
                onSave(
                    LedgerEntry(
                        id = existing?.id ?: 0L,
                        person = person.trim(),
                        type = type,
                        amountMinor = minor!!,
                        date = LocalDate.ofEpochDay(day),
                        dueDate = due?.let(LocalDate::ofEpochDay),
                        note = note.trim(),
                    )
                )
                onDismiss()
            },
            modifier = Modifier.fillMaxWidth(),
        ) { Text(stringResource(R.string.save)) }
    }
}

@Composable
fun PaymentSheet(outstandingMinor: Long, onSave: (Payment) -> Unit, onDismiss: () -> Unit) {
    // Pre-filled with the full balance; type a smaller figure for a part payment.
    var amount by rememberSaveable { mutableStateOf(toInputText(outstandingMinor)) }
    var note by rememberSaveable { mutableStateOf("") }
    var day by rememberSaveable { mutableStateOf(LocalDate.now().toEpochDay()) }
    val minor = parseMoney(amount)?.takeIf { it <= outstandingMinor }

    FormSheet(stringResource(R.string.add_payment), onDismiss) {
        TextInput(
            amount, { amount = it }, stringResource(R.string.amount), number = true,
            error = if (minor == null) stringResource(R.string.payment_limit, formatMoney(outstandingMinor)) else null,
        )
        DateField(stringResource(R.string.date), LocalDate.ofEpochDay(day), { if (it != null) day = it.toEpochDay() })
        TextInput(note, { note = it }, stringResource(R.string.note))
        Button(
            enabled = minor != null,
            onClick = {
                onSave(Payment(amountMinor = minor!!, date = LocalDate.ofEpochDay(day), note = note.trim()))
                onDismiss()
            },
            modifier = Modifier.fillMaxWidth(),
        ) { Text(stringResource(R.string.save)) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ExpenseSheet(members: List<Member>, existing: Expense?, onSave: (Expense) -> Unit, onDismiss: () -> Unit) {
    var title by rememberSaveable { mutableStateOf(existing?.title.orEmpty()) }
    var amount by rememberSaveable { mutableStateOf(existing?.let { toInputText(it.amountMinor) }.orEmpty()) }
    var payer by rememberSaveable { mutableStateOf(existing?.paidById ?: members.first().id) }
    var excluded by rememberSaveable {
        mutableStateOf(members.map { it.id }.filter { existing != null && it !in existing.shares })
    }
    var exact by rememberSaveable {
        mutableStateOf(existing != null && existing.shares != splitEqually(existing.amountMinor, existing.shares.keys.sorted()))
    }
    var parts by rememberSaveable {
        mutableStateOf(members.map { m -> existing?.shares?.get(m.id)?.let { toInputText(it) }.orEmpty() })
    }
    val sharing = members.map { it.id }.filterNot { it in excluded }
    val minor = parseMoney(amount)
    val typed = members.indices.associate { members[it].id to (parseMoney(parts.getOrElse(it) { "" }) ?: 0L) }
        .filterValues { it > 0 }
    val remaining = (minor ?: 0L) - typed.values.sum()
    val valid = title.isNotBlank() && minor != null && if (exact) remaining == 0L else sharing.isNotEmpty()

    FormSheet(if (existing == null) "Add expense" else "Edit expense", onDismiss) {
        TextInput(title, { title = it }, stringResource(R.string.expense_title))
        TextInput(amount, { amount = it }, "${stringResource(R.string.amount)} (₹)", number = true)
        Text(stringResource(R.string.paid_by), style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            members.forEach {
                FilterChip(selected = payer == it.id, onClick = { payer = it.id }, label = { Text(it.name) })
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(!exact, { exact = false }, { Text("Split equally") })
            FilterChip(exact, { exact = true }, { Text("Exact amounts") })
        }
        if (exact) {
            members.forEachIndexed { index, member ->
                TextInput(parts.getOrElse(index) { "" }, { value ->
                    parts = members.indices.map { if (it == index) value else parts.getOrElse(it) { "" } }
                }, "${member.name}'s share (₹)", number = true)
            }
            if (minor != null && remaining != 0L) {
                Text(
                    if (remaining > 0) "${formatMoney(remaining)} left to assign"
                    else "${formatMoney(-remaining)} too much",
                    color = MaterialTheme.colorScheme.error,
                )
            }
        } else {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                members.forEach {
                    FilterChip(
                        selected = it.id !in excluded,
                        onClick = { excluded = if (it.id in excluded) excluded - it.id else excluded + it.id },
                        label = { Text(it.name) },
                    )
                }
            }
        }
        Button(
            enabled = valid,
            onClick = {
                onSave(
                    Expense(
                        id = existing?.id ?: 0L,
                        title = title.trim(),
                        amountMinor = minor!!,
                        paidById = payer,
                        date = existing?.date ?: LocalDate.now(),
                        shares = if (exact) typed else splitEqually(minor, sharing),
                    )
                )
                onDismiss()
            },
            modifier = Modifier.fillMaxWidth(),
        ) { Text(stringResource(R.string.save)) }
    }
}

@Composable
fun TripDialog(onCreate: (String, List<String>) -> Unit, onDismiss: () -> Unit) {
    val me = stringResource(R.string.default_member)
    var name by rememberSaveable { mutableStateOf("") }
    var members by rememberSaveable { mutableStateOf("$me, ") }
    val parsed = members.split(',').map { it.trim() }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.new_trip)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                TextInput(name, { name = it }, stringResource(R.string.trip_name))
                TextInput(members, { members = it }, stringResource(R.string.members_hint))
                if (parsed.size < 2) Text(stringResource(R.string.members_rule))
            }
        },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank() && parsed.size >= 2,
                onClick = { onCreate(name.trim(), parsed); onDismiss() },
            ) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
fun MemberDialog(existing: List<Member>, onAdd: (String) -> Unit, onDismiss: () -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    val valid = name.isNotBlank() && existing.none { it.name.equals(name.trim(), ignoreCase = true) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.add_member)) },
        text = { TextInput(name, { name = it }, stringResource(R.string.member_name)) },
        confirmButton = {
            TextButton(enabled = valid, onClick = { onAdd(name.trim()); onDismiss() }) {
                Text(stringResource(R.string.save))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
