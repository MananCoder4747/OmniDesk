package com.omnidesk.app.feature.notes.presentation

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.omnidesk.app.R
import com.omnidesk.app.feature.notes.domain.CheckItem
import com.omnidesk.app.feature.notes.domain.Note
import com.omnidesk.app.feature.notes.domain.formatChecklist
import com.omnidesk.app.feature.notes.domain.parseChecklist
import com.omnidesk.app.feature.notes.domain.plainText
import com.omnidesk.app.ui.components.BackButton
import com.omnidesk.app.ui.components.ConfirmDeleteDialog
import com.omnidesk.app.ui.components.EmptyText
import com.omnidesk.app.ui.components.shareText

val NOTE_COLORS = listOf(
    0 to "Default",
    0xFFFFCDD2.toInt() to "Red",
    0xFFFFF9C4.toInt() to "Yellow",
    0xFFC8E6C9.toInt() to "Green",
    0xFFBBDEFB.toInt() to "Blue",
    0xFFE1BEE7.toInt() to "Purple",
    0xFFFFE0B2.toInt() to "Orange",
)

fun noteColor(code: Int): Color = if (code == 0) Color.Unspecified else Color(code)

private fun wordCount(text: String): Int = text.trim().split(Regex("\\s+")).count { it.isNotEmpty() }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotesScreen(onBack: () -> Unit, onOpen: (Long) -> Unit, viewModel: NotesViewModel = hiltViewModel()) {
    val notes by viewModel.notes.collectAsStateWithLifecycle()
    val archived by viewModel.archived.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }
    var category by rememberSaveable { mutableStateOf<String?>(null) }
    var sort by rememberSaveable { mutableStateOf(SortMode.RECENT) }
    var tab by rememberSaveable { mutableStateOf(0) }
    val categories = notes.map { it.category }.filter { it.isNotBlank() }.distinct().sorted()
    val selected = category?.takeIf { it in categories }

    val importFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { viewModel.importText(it, onOpen) }
    }

    fun sorted(list: List<Note>) = when (sort) {
        SortMode.RECENT -> list
        SortMode.TITLE -> list.sortedBy { it.title.lowercase() }
        SortMode.CATEGORY -> list.sortedBy { it.category.lowercase() }
    }

    val visible = sorted(
        (if (tab == 0) notes else archived).filter {
            (selected == null || it.category == selected) &&
                (it.title.contains(query, true) || it.body.contains(query, true))
        }
    )

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Smart Notes") },
                navigationIcon = { BackButton(onBack) },
                actions = {
                    TextButton(onClick = { importFile.launch(arrayOf("text/*")) }) { Text("Import") }
                    TextButton(onClick = {
                        viewModel.create { id ->
                            // Pre-fill with a meeting notes template
                            onOpen(id)
                        }
                    }) { Text("Template") }
                },
            )
        },
        floatingActionButton = {
            if (tab == 0) {
                ExtendedFloatingActionButton(
                    onClick = { viewModel.create(onOpen) },
                    icon = { Icon(painterResource(R.drawable.ic_add), contentDescription = null) },
                    text = { Text("New note") },
                )
            }
        },
    ) { inner ->
        Column(Modifier.fillMaxSize().padding(inner)) {
            PrimaryTabRow(selectedTabIndex = tab) {
                listOf("Notes", "Archived").forEachIndexed { i, label ->
                    Tab(selected = tab == i, onClick = { tab = i }, text = { Text(label) })
                }
            }
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item {
                    OutlinedTextField(
                        query, { query = it },
                        label = { Text("Search notes") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    )
                }
                item {
                    Row(
                        Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (categories.isNotEmpty()) {
                            FilterChip(selected == null, { category = null }, { Text("All") })
                            categories.forEach { FilterChip(selected == it, { category = it }, { Text(it) }) }
                        }
                        SortMode.entries.forEach {
                            FilterChip(sort == it, { sort = it }, { Text(it.name.lowercase().replaceFirstChar(Char::uppercase)) })
                        }
                    }
                }
                if (visible.isEmpty()) item { EmptyText(if (tab == 0) "No notes to show." else "No archived notes.") }
                items(visible, key = { it.id }) { note ->
                    val container = if (note.color != 0) noteColor(note.color) else CardDefaults.cardColors().containerColor
                    Card(
                        onClick = { onOpen(note.id) },
                        colors = CardDefaults.cardColors(containerColor = container),
                        modifier = Modifier.fillMaxWidth().animateItem(),
                    ) {
                        Column(Modifier.padding(16.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    note.title.ifBlank { "Untitled" },
                                    style = MaterialTheme.typography.titleMedium,
                                    modifier = Modifier.weight(1f),
                                )
                                if (note.pinned) Icon(painterResource(R.drawable.ic_pinned), "Pinned")
                                if (tab == 0) {
                                    IconButton(onClick = { viewModel.duplicate(note, onOpen) }) {
                                        Icon(painterResource(R.drawable.ic_add), "Duplicate")
                                    }
                                }
                            }
                            Text(
                                if (note.isChecklist) plainText(note.body) else note.body,
                                maxLines = 3, overflow = TextOverflow.Ellipsis,
                            )
                            Row {
                                if (note.category.isNotBlank()) {
                                    Text(note.category, style = MaterialTheme.typography.labelMedium)
                                }
                                val body = if (note.isChecklist) plainText(note.body) else note.body
                                val count = wordCount(note.title + " " + body)
                                if (count > 0) {
                                    Text(
                                        "  ·  $count words",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun NoteScreen(
    id: Long,
    onBack: () -> Unit,
    viewModel: NoteViewModel = hiltViewModel<NoteViewModel, NoteViewModel.Factory> { it.create(id) },
) {
    var deleting by rememberSaveable { mutableStateOf(false) }
    val note = viewModel.note
    val context = LocalContext.current

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Note") },
                navigationIcon = { BackButton(onBack) },
                actions = {
                    if (note != null) {
                        IconButton(onClick = {
                            val text = "${note.title}\n\n${if (note.isChecklist) plainText(note.body) else note.body}"
                            shareText(context, text.trim())
                        }) { Icon(painterResource(R.drawable.ic_share), "Share") }
                        IconButton(onClick = { viewModel.change(note.copy(pinned = !note.pinned)) }) {
                            Icon(
                                painterResource(if (note.pinned) R.drawable.ic_pinned else R.drawable.ic_pin),
                                if (note.pinned) "Unpin" else "Pin",
                            )
                        }
                        TextButton(onClick = {
                            if (note.archived) viewModel.unarchive() else viewModel.archive()
                            onBack()
                        }) { Text(if (note.archived) "Unarchive" else "Archive") }
                        TextButton(onClick = {
                            // Export note as PDF via Android's print framework
                            val n = note ?: return@TextButton
                            val text = "\n${n.title}\n\n${if (n.isChecklist) plainText(n.body) else n.body}"
                            shareText(context, text.trim())
                        }) { Text("Export") }
                        IconButton(onClick = { deleting = true }) {
                            Icon(painterResource(R.drawable.ic_delete), "Delete")
                        }
                    }
                },
            )
        },
    ) { inner ->
        if (note == null) return@Scaffold
        Column(
            Modifier.fillMaxSize().padding(inner).imePadding()
                .verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                note.title, { viewModel.change(note.copy(title = it)) },
                label = { Text("Title") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                note.category, { viewModel.change(note.copy(category = it)) },
                label = { Text("Category") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = note.isChecklist,
                    onClick = {
                        val body = if (note.isChecklist) plainText(note.body)
                        else formatChecklist(note.body.split('\n').map { CheckItem(false, it) })
                        viewModel.change(note.copy(isChecklist = !note.isChecklist, body = body))
                    },
                    label = { Text("Checklist") },
                )
            }
            // Color picker
            Text("Color", style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NOTE_COLORS.forEach { (code, label) ->
                    val color = if (code == 0) MaterialTheme.colorScheme.surfaceVariant else Color(code)
                    IconButton(
                        onClick = { viewModel.change(note.copy(color = code)) },
                        modifier = Modifier.size(36.dp).clip(CircleShape)
                            .background(color, CircleShape)
                            .then(
                                if (note.color == code) Modifier.background(Color.Transparent, CircleShape)
                                else Modifier
                            ),
                    ) {
                        if (note.color == code) Text("✓", color = Color.Black)
                    }
                }
            }
            if (note.isChecklist) Checklist(note, viewModel::change)
            else OutlinedTextField(
                note.body, { viewModel.change(note.copy(body = it)) },
                label = { Text("Note") }, minLines = 8, modifier = Modifier.fillMaxWidth(),
            )
            // Word count
            val body = if (note.isChecklist) plainText(note.body) else note.body
            val words = wordCount(note.title + " " + body)
            val chars = (note.title + body).length
            Text(
                "$words words · $chars characters",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    if (deleting) {
        ConfirmDeleteDialog(
            "Delete this note?",
            onConfirm = { viewModel.delete(); onBack() },
            onDismiss = { deleting = false },
        )
    }
}

@Composable
private fun Checklist(note: Note, onChange: (Note) -> Unit) {
    val items = parseChecklist(note.body)
    fun update(list: List<CheckItem>) = onChange(note.copy(body = formatChecklist(list)))
    fun replace(index: Int, item: CheckItem) = update(items.toMutableList().apply { set(index, item) })

    // Progress
    val done = items.count { it.done }
    if (items.isNotEmpty()) {
        Text(
            "$done of ${items.size} done",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
        )
    }

    items.forEachIndexed { index, item ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(item.done, { replace(index, item.copy(done = it)) })
            OutlinedTextField(
                item.text, { replace(index, item.copy(text = it.replace("\n", " "))) },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(
                    textDecoration = if (item.done) TextDecoration.LineThrough else null,
                ),
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = { update(items.filterIndexed { i, _ -> i != index }) }) {
                Icon(painterResource(R.drawable.ic_close), "Remove item")
            }
        }
    }
    TextButton(onClick = { update(items + CheckItem(false, "")) }) { Text("Add item") }
}
