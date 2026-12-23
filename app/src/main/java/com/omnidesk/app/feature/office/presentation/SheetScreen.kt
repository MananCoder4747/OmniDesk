package com.omnidesk.app.feature.office.presentation

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.omnidesk.app.feature.office.domain.CellRef
import com.omnidesk.app.feature.office.domain.Evaluator
import com.omnidesk.app.feature.office.domain.MAX_COLUMNS
import com.omnidesk.app.feature.office.domain.MAX_ROWS
import com.omnidesk.app.feature.office.domain.Sheet
import com.omnidesk.app.feature.office.domain.toCsv
import com.omnidesk.app.feature.office.domain.writeXlsx
import com.omnidesk.app.ui.components.BackButton

private val CELL_WIDTH = 104.dp
private val HEADER_WIDTH = 48.dp
private const val XLSX = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SheetScreen(
    id: Long,
    onBack: () -> Unit,
    viewModel: EditorViewModel = hiltViewModel<EditorViewModel, EditorViewModel.Factory> { it.create(id) },
) {
    val document = viewModel.document
    val sheet = remember(document?.content) { document?.let { Sheet.deserialize(it.content) } }
    val evaluator = remember(sheet) { sheet?.let(::Evaluator) }
    var selected by rememberSaveable { mutableStateOf("A1") }
    val ref = CellRef.parse(selected) ?: CellRef(0, 0)
    val snackbar = remember { SnackbarHostState() }

    val context = LocalContext.current
    val importCsv = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val text = context.contentResolver.openInputStream(uri)?.bufferedReader()?.readText().orEmpty()
            val parsed = text.lines().filter { it.isNotBlank() }.mapIndexed { row, line ->
                // Simple CSV parser: split on comma, handle quotes
                val cells = mutableListOf<String>()
                var inQuote = false; val current = StringBuilder()
                for (c in line) {
                    when {
                        c == '"' -> inQuote = !inQuote
                        c == ',' && !inQuote -> { cells += current.toString(); current.clear() }
                        else -> current.append(c)
                    }
                }
                cells += current.toString()
                cells.mapIndexed { col, value -> CellRef(row, col) to value.trim() }
            }.flatten().filter { it.second.isNotEmpty() }.toMap()
            val maxRow = (parsed.keys.maxOfOrNull { it.row } ?: 0) + 1
            val maxCol = (parsed.keys.maxOfOrNull { it.col } ?: 0) + 1
            viewModel.change(content = Sheet(maxRow.coerceAtLeast(30), maxCol.coerceAtLeast(8), parsed).serialize())
        }
    }
    val csv = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        val data = viewModel.document?.content ?: return@rememberLauncherForActivityResult
        viewModel.export(uri) { it.write(toCsv(Sheet.deserialize(data)).toByteArray()) }
    }
    val xlsx = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(XLSX)) { uri ->
        val data = viewModel.document?.content ?: return@rememberLauncherForActivityResult
        viewModel.export(uri) { writeXlsx(Sheet.deserialize(data), it) }
    }

    LaunchedEffect(viewModel.message) {
        viewModel.message?.let { snackbar.showSnackbar(it); viewModel.message = null }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Sheet") },
                navigationIcon = { BackButton(onBack) },
                actions = {
                    TextButton(onClick = { importCsv.launch(arrayOf("text/*", "text/csv", "text/comma-separated-values")) }) { Text("Import") }
                    TextButton(onClick = { csv.launch("${document?.name}.csv") }) { Text("CSV") }
                    TextButton(onClick = { xlsx.launch("${document?.name}.xlsx") }) { Text("XLSX") }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { inner ->
        if (document == null || sheet == null || evaluator == null) return@Scaffold
        fun update(new: Sheet) = viewModel.change(content = new.serialize())

        Column(Modifier.fillMaxSize().padding(inner).imePadding()) {
            OutlinedTextField(
                document.name, { viewModel.change(name = it) },
                label = { Text("Name") }, singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
            )
            OutlinedTextField(
                sheet.cells[ref].orEmpty(), { update(sheet.set(ref, it)) },
                label = { Text("${ref.name}: value or formula, e.g. =SUM(A1:A5)") }, singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
            )
            Row {
                TextButton(
                    enabled = sheet.rows < MAX_ROWS,
                    onClick = { update(sheet.copy(rows = sheet.rows + 1)) },
                ) { Text("+Row") }
                TextButton(
                    enabled = sheet.cols < MAX_COLUMNS,
                    onClick = { update(sheet.copy(cols = sheet.cols + 1)) },
                ) { Text("+Col") }
                TextButton(onClick = {
                    // Sort selected column ascending
                    val rows = (0 until sheet.rows).sortedBy {
                        evaluator.display(CellRef(it, ref.col)).toDoubleOrNull() ?: Double.MAX_VALUE
                    }
                    val sorted = sheet.cells.entries.associate { (cell, value) ->
                        val newRow = rows.indexOf(cell.row)
                        CellRef(if (newRow >= 0) newRow else cell.row, cell.col) to value
                    }
                    update(sheet.copy(cells = sorted))
                }) { Text("Sort ↑") }
                TextButton(onClick = {
                    val rows = (0 until sheet.rows).sortedByDescending {
                        evaluator.display(CellRef(it, ref.col)).toDoubleOrNull() ?: Double.MIN_VALUE
                    }
                    val sorted = sheet.cells.entries.associate { (cell, value) ->
                        val newRow = rows.indexOf(cell.row)
                        CellRef(if (newRow >= 0) newRow else cell.row, cell.col) to value
                    }
                    update(sheet.copy(cells = sorted))
                }) { Text("Sort ↓") }
            }
            // Quick sum of selected column
            val colValues = (0 until sheet.rows).mapNotNull { evaluator.display(CellRef(it, ref.col)).toDoubleOrNull() }
            if (colValues.isNotEmpty()) {
                Text(
                    "Column ${('A' + ref.col)}: Sum=${"%g".format(colValues.sum())}  Avg=${"%g".format(colValues.average())}  Count=${colValues.size}  Min=${"%g".format(colValues.min())}  Max=${"%g".format(colValues.max())}",
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(horizontal = 8.dp),
                )
            }
            Box(Modifier.horizontalScroll(rememberScrollState())) {
                LazyColumn(Modifier.width(HEADER_WIDTH + CELL_WIDTH * sheet.cols)) {
                    item {
                        Row {
                            Cell("", HEADER_WIDTH, header = true)
                            repeat(sheet.cols) { Cell("${'A' + it}", CELL_WIDTH, header = true) }
                        }
                    }
                    items(sheet.rows) { row ->
                        Row {
                            Cell("${row + 1}", HEADER_WIDTH, header = true)
                            repeat(sheet.cols) { col ->
                                val cell = CellRef(row, col)
                                Cell(
                                    evaluator.display(cell), CELL_WIDTH,
                                    selected = cell == ref,
                                    modifier = Modifier.clickable { selected = cell.name },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Cell(
    text: String,
    width: Dp,
    modifier: Modifier = Modifier,
    header: Boolean = false,
    selected: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    Box(
        modifier.width(width).height(40.dp)
            .background(if (header) colors.surfaceContainerHigh else colors.surface)
            .border(if (selected) 2.dp else 0.5.dp, if (selected) colors.primary else colors.outlineVariant)
            .padding(horizontal = 6.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(text, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
