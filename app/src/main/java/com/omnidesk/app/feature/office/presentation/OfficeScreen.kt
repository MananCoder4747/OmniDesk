package com.omnidesk.app.feature.office.presentation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.omnidesk.app.R
import com.omnidesk.app.feature.office.data.DocumentType
import com.omnidesk.app.ui.components.BackButton
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.OutlinedButton
import com.omnidesk.app.ui.components.ConfirmDeleteDialog
import com.omnidesk.app.ui.components.EmptyText

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OfficeScreen(onBack: () -> Unit, onOpen: (Long, Boolean) -> Unit, viewModel: OfficeViewModel = hiltViewModel()) {
    val documents by viewModel.documents.collectAsStateWithLifecycle()
    var deleting by rememberSaveable { mutableStateOf<Long?>(null) }

    val importXlsx = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { viewModel.importXlsx(it) { id -> onOpen(id, true) } }
    }
    val importDocx = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { viewModel.importDocx(it) { id -> onOpen(id, false) } }
    }

    Scaffold(topBar = { TopAppBar(title = { Text("Sheets & Docs") }, navigationIcon = { BackButton(onBack) }) }) { inner ->
        LazyColumn(
            Modifier.fillMaxSize().padding(inner),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { viewModel.create(DocumentType.SHEET) { onOpen(it, true) } },
                        modifier = Modifier.weight(1f),
                    ) { Text("New sheet") }
                    Button(
                        onClick = { viewModel.create(DocumentType.DOC) { onOpen(it, false) } },
                        modifier = Modifier.weight(1f),
                    ) { Text("New document") }
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { importXlsx.launch(arrayOf("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", "application/vnd.ms-excel", "text/csv")) },
                        modifier = Modifier.weight(1f),
                    ) { Text("Open Excel") }
                    OutlinedButton(
                        onClick = { importDocx.launch(arrayOf("application/vnd.openxmlformats-officedocument.wordprocessingml.document", "application/msword")) },
                        modifier = Modifier.weight(1f),
                    ) { Text("Open Word") }
                }
            }
            if (documents.isEmpty()) item { EmptyText("Nothing here yet.") }
            items(documents, key = { it.id }) { item ->
                Card(onClick = { onOpen(item.id, item.type == DocumentType.SHEET) }, modifier = Modifier.fillMaxWidth()) {
                    ListItem(
                        headlineContent = { Text(item.name.ifBlank { "Untitled" }) },
                        supportingContent = { Text(if (item.type == DocumentType.SHEET) "Spreadsheet" else "Document") },
                        trailingContent = {
                            IconButton(onClick = { deleting = item.id }) {
                                Icon(painterResource(R.drawable.ic_delete), "Delete")
                            }
                        },
                    )
                }
            }
        }
    }

    deleting?.let { id ->
        ConfirmDeleteDialog("Delete this file?", onConfirm = { viewModel.delete(id) }, onDismiss = { deleting = null })
    }
}
