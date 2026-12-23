package com.omnidesk.app.feature.reader

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.graphics.pdf.LoadParams
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import java.io.File
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface ReaderState {
    data object Loading : ReaderState
    data class NeedsPassword(val wrong: Boolean) : ReaderState
    data class Ready(val name: String, val pages: Int, val file: File) : ReaderState
    data class Failed(val reason: String) : ReaderState
}

/** Info about one page. */
data class PageInfo(val widthPt: Int, val heightPt: Int) {
    val widthMm: Float get() = widthPt * 25.4f / 72f
    val heightMm: Float get() = heightPt * 25.4f / 72f
}

class PdfViewerViewModel(application: Application) : AndroidViewModel(application) {
    var state by mutableStateOf<ReaderState>(ReaderState.Loading)
        private set

    private val lock = Any()
    private var renderer: PdfRenderer? = null
    private var file: File? = null
    private var name = "Document.pdf"
    private var started = false

    // Brightness applied by the reader UI (0 = dim, 1 = normal, 2 = bright)
    var brightness by mutableStateOf(1f)
    var scrollMode by mutableStateOf(ScrollMode.CONTINUOUS)

    fun open(uri: Uri) {
        if (started) return
        started = true
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    val app = getApplication<Application>()
                    app.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                        if (it.moveToFirst()) name = it.getString(0) ?: name
                    }
                    val folder = File(app.cacheDir, "studio/reader").apply { mkdirs() }
                    val safeName = name.replace(Regex("[^\\p{L}\\p{N}._ -]"), "_").takeLast(80)
                    val copy = File(folder, safeName)
                    app.contentResolver.openInputStream(uri).use { input ->
                        requireNotNull(input)
                        copy.outputStream().use { input.copyTo(it) }
                    }
                    file = copy
                    addToRecent(app, name, copy.absolutePath)
                }
                load(null)
            } catch (e: Exception) {
                state = ReaderState.Failed("Could not open this file.")
            }
        }
    }

    fun load(password: String?) {
        val source = file ?: return
        state = ReaderState.Loading
        viewModelScope.launch {
            state = withContext(Dispatchers.IO) {
                var fd: ParcelFileDescriptor? = null
                try {
                    fd = ParcelFileDescriptor.open(source, ParcelFileDescriptor.MODE_READ_ONLY)
                    val opened = if (password == null) PdfRenderer(fd)
                    else PdfRenderer(fd, LoadParams.Builder().setPassword(password).build())
                    synchronized(lock) { renderer = opened }
                    ReaderState.Ready(name, opened.pageCount, source)
                } catch (e: SecurityException) {
                    fd?.close()
                    ReaderState.NeedsPassword(wrong = password != null)
                } catch (e: Exception) {
                    fd?.close()
                    ReaderState.Failed("This PDF is damaged or not supported.")
                }
            }
        }
    }

    /** PdfRenderer allows one open page at a time, hence the lock. */
    fun render(index: Int, width: Int): Bitmap? = synchronized(lock) {
        val current = renderer ?: return null
        runCatching {
            current.openPage(index).use { page ->
                val scale = min(width.toFloat() / page.width, 4000f / max(page.width, page.height))
                val bitmap = Bitmap.createBitmap(
                    max(1, (page.width * scale).roundToInt()),
                    max(1, (page.height * scale).roundToInt()),
                    Bitmap.Config.ARGB_8888,
                )
                bitmap.eraseColor(Color.WHITE)
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                bitmap
            }
        }.getOrNull()
    }

    fun pageInfo(index: Int): PageInfo? = synchronized(lock) {
        val current = renderer ?: return null
        runCatching {
            current.openPage(index).use { PageInfo(it.width, it.height) }
        }.getOrNull()
    }

    /** Small thumbnails for the grid view. */
    fun thumbnail(index: Int): Bitmap? = render(index, 240)

    fun sharePageAsImage(index: Int, width: Int, onReady: (File) -> Unit) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                val bitmap = render(index, width) ?: return@withContext
                val folder = File(getApplication<Application>().cacheDir, "studio").apply { mkdirs() }
                val file = File(folder, "page_${index + 1}.png")
                file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
                bitmap.recycle()
                withContext(Dispatchers.Main) { onReady(file) }
            }
        }
    }

    fun saveAllPagesAsImages(onDone: (Int) -> Unit) {
        val count = (state as? ReaderState.Ready)?.pages ?: return
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                val folder = File(getApplication<Application>().cacheDir, "studio").apply { mkdirs() }
                for (i in 0 until count) {
                    val bitmap = render(i, 2400) ?: continue
                    val file = File(folder, "page_${i + 1}.png")
                    file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
                    bitmap.recycle()
                }
            }
            onDone(count)
        }
    }

    override fun onCleared() {
        synchronized(lock) {
            renderer?.close()
            renderer = null
        }
    }

    fun saveBookmark(page: Int) {
        val f = file ?: return
        val app = getApplication<Application>()
        app.getSharedPreferences("bookmarks", 0).edit().putInt(f.name, page).apply()
    }

    fun loadBookmark(): Int {
        val f = file ?: return 0
        val app = getApplication<Application>()
        return app.getSharedPreferences("bookmarks", 0).getInt(f.name, 0)
    }

    companion object {
        private const val PREFS = "recent_pdfs"
        private const val MAX_RECENT = 20

        fun addToRecent(context: Context, name: String, path: String) {
            val prefs = context.getSharedPreferences(PREFS, 0)
            val list = prefs.getStringSet("files", emptySet())!!.toMutableSet()
            // Remove old entry for the same file
            list.removeAll { it.substringAfter('\t') == path }
            list.add("${System.currentTimeMillis()}\t$name\t$path")
            // Keep only the most recent
            val trimmed = list.sortedByDescending { it.substringBefore('\t').toLongOrNull() ?: 0 }.take(MAX_RECENT).toSet()
            prefs.edit().putStringSet("files", trimmed).apply()
        }

        data class RecentPdf(val name: String, val path: String, val time: Long)

        fun getRecent(context: Context): List<RecentPdf> {
            val prefs = context.getSharedPreferences(PREFS, 0)
            return prefs.getStringSet("files", emptySet())!!
                .mapNotNull { entry ->
                    val parts = entry.split('\t')
                    if (parts.size != 3) return@mapNotNull null
                    RecentPdf(parts[1], parts[2], parts[0].toLongOrNull() ?: 0)
                }
                .filter { File(it.path).exists() }
                .sortedByDescending { it.time }
        }
    }
}

enum class ScrollMode { CONTINUOUS, SINGLE_PAGE }
