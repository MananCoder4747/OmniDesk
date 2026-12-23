package com.omnidesk.app.feature.office.presentation

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.omnidesk.app.core.database.AppScope
import com.omnidesk.app.feature.office.data.DocumentDao
import com.omnidesk.app.feature.office.data.DocumentEntity
import com.omnidesk.app.feature.office.data.DocumentType
import com.omnidesk.app.feature.office.domain.RichDoc
import com.omnidesk.app.feature.office.domain.Sheet
import com.omnidesk.app.feature.office.domain.parseXlsxToSheet
import com.omnidesk.app.feature.office.domain.parseDocxToRichDoc
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.OutputStream
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

@HiltViewModel
class OfficeViewModel @Inject constructor(
    private val dao: DocumentDao,
    @ApplicationContext private val context: Context,
) : ViewModel() {
    val documents = dao.observeAll().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun create(type: DocumentType, onCreated: (Long) -> Unit) {
        val content = if (type == DocumentType.SHEET) Sheet().serialize() else RichDoc().serialize()
        val name = if (type == DocumentType.SHEET) "Untitled sheet" else "Untitled document"
        viewModelScope.launch {
            onCreated(dao.insert(DocumentEntity(name = name, type = type, content = content, updatedAt = System.currentTimeMillis())))
        }
    }

    fun delete(id: Long) {
        viewModelScope.launch { dao.delete(id) }
    }

    /** Reads a .xlsx file and creates a new Sheet document from it. */
    fun importXlsx(uri: Uri, onCreated: (Long) -> Unit) {
        viewModelScope.launch {
            try {
                val sheet = withContext(Dispatchers.IO) {
                    val input = context.contentResolver.openInputStream(uri) ?: return@withContext null
                    parseXlsxToSheet(input)
                } ?: return@launch
                val id = dao.insert(DocumentEntity(
                    name = "Imported sheet",
                    type = DocumentType.SHEET,
                    content = sheet.serialize(),
                    updatedAt = System.currentTimeMillis(),
                ))
                onCreated(id)
            } catch (_: Exception) {
                // Silently fail for unsupported files
            }
        }
    }

    /** Reads a .docx file and creates a new Doc document from it. */
    fun importDocx(uri: Uri, onCreated: (Long) -> Unit) {
        viewModelScope.launch {
            try {
                val doc = withContext(Dispatchers.IO) {
                    val input = context.contentResolver.openInputStream(uri) ?: return@withContext null
                    parseDocxToRichDoc(input)
                } ?: return@launch
                val id = dao.insert(DocumentEntity(
                    name = "Imported document",
                    type = DocumentType.DOC,
                    content = doc.serialize(),
                    updatedAt = System.currentTimeMillis(),
                ))
                onCreated(id)
            } catch (_: Exception) {
                // Silently fail
            }
        }
    }
}

@HiltViewModel(assistedFactory = EditorViewModel.Factory::class)
class EditorViewModel @AssistedInject constructor(
    @Assisted private val id: Long,
    private val dao: DocumentDao,
    private val scope: AppScope,
    @ApplicationContext private val context: Context,
) : ViewModel() {
    @AssistedFactory
    interface Factory {
        fun create(id: Long): EditorViewModel
    }

    var document by mutableStateOf<DocumentEntity?>(null)
        private set
    var message by mutableStateOf<String?>(null)
    private val writes = Mutex()

    init {
        viewModelScope.launch { document = dao.get(id) }
    }

    fun change(name: String? = null, content: String? = null) {
        val old = document ?: return
        val new = old.copy(name = name ?: old.name, content = content ?: old.content, updatedAt = System.currentTimeMillis())
        document = new
        scope.launch { writes.withLock { dao.update(new.id, new.name, new.content, new.updatedAt) } }
    }

    fun export(uri: Uri?, write: (OutputStream) -> Unit) {
        if (uri == null) return
        viewModelScope.launch {
            message = try {
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri, "wt").use { write(requireNotNull(it)) }
                }
                "Exported"
            } catch (e: Exception) {
                "Export failed: ${e.message}"
            }
        }
    }
}
