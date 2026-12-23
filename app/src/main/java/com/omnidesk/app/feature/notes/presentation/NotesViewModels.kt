package com.omnidesk.app.feature.notes.presentation

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.omnidesk.app.core.database.AppScope
import com.omnidesk.app.feature.notes.data.NoteDao
import com.omnidesk.app.feature.notes.data.toDomain
import com.omnidesk.app.feature.notes.data.toEntity
import com.omnidesk.app.feature.notes.domain.Note
import com.omnidesk.app.feature.notes.domain.plainText
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

enum class SortMode { RECENT, TITLE, CATEGORY }

@HiltViewModel
class NotesViewModel @Inject constructor(
    private val dao: NoteDao,
    @ApplicationContext private val context: Context,
) : ViewModel() {
    val notes = dao.observeAll()
        .map { list -> list.map { it.toDomain() } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val archived = dao.observeArchived()
        .map { list -> list.map { it.toDomain() } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun create(onCreated: (Long) -> Unit) {
        viewModelScope.launch { onCreated(dao.insert(Note(updatedAt = System.currentTimeMillis()).toEntity())) }
    }

    fun duplicate(note: Note, onCreated: (Long) -> Unit) {
        viewModelScope.launch {
            onCreated(dao.insert(note.copy(id = 0, title = "${note.title} (copy)", updatedAt = System.currentTimeMillis()).toEntity()))
        }
    }

    fun importText(uri: Uri, onCreated: (Long) -> Unit) {
        viewModelScope.launch {
            val text = withContext(Dispatchers.IO) {
                context.contentResolver.openInputStream(uri)?.bufferedReader()?.readText().orEmpty()
            }
            if (text.isNotBlank()) {
                val lines = text.lines()
                val title = lines.firstOrNull()?.take(80).orEmpty()
                val body = lines.drop(1).joinToString("\n").trimStart()
                onCreated(dao.insert(Note(title = title, body = body, updatedAt = System.currentTimeMillis()).toEntity()))
            }
        }
    }
}

@HiltViewModel(assistedFactory = NoteViewModel.Factory::class)
class NoteViewModel @AssistedInject constructor(
    @Assisted private val id: Long,
    private val dao: NoteDao,
    private val scope: AppScope,
) : ViewModel() {
    @AssistedFactory
    interface Factory {
        fun create(id: Long): NoteViewModel
    }

    var note by mutableStateOf<Note?>(null)
        private set
    private val writes = Mutex()
    private var deleted = false

    init {
        viewModelScope.launch { note = dao.get(id)?.toDomain() }
    }

    fun change(updated: Note) {
        val stamped = updated.copy(updatedAt = System.currentTimeMillis())
        note = stamped
        scope.launch { writes.withLock { if (!deleted) dao.update(stamped.toEntity()) } }
    }

    fun delete() {
        deleted = true
        scope.launch { writes.withLock { dao.delete(id) } }
    }

    fun archive() {
        val n = note ?: return
        change(n.copy(archived = true))
    }

    fun unarchive() {
        val n = note ?: return
        change(n.copy(archived = false))
    }

    override fun onCleared() {
        val last = note ?: return
        if (last.title.isBlank() && last.body.isBlank()) delete()
    }
}
