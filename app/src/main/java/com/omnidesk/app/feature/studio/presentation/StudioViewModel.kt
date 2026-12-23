package com.omnidesk.app.feature.studio.presentation

import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.omnidesk.app.feature.studio.data.ImagePage
import com.omnidesk.app.feature.studio.data.PdfEngine
import com.omnidesk.app.feature.studio.data.PdfOptions
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class LoadedPdf(val file: File, val pages: Int)

@HiltViewModel
class StudioViewModel @Inject constructor(
    private val engine: PdfEngine,
    private val saved: SavedStateHandle,
) : ViewModel() {
    var busy by mutableStateOf(false)
        private set
    var message by mutableStateOf<String?>(null)

    // Saved as "path|rotation" so the list survives Android closing the app while the camera is open.
    val pages = saved.getStateFlow("pages", arrayListOf<String>())
        .map { list -> list.map { ImagePage(it.substringBefore('|'), it.substringAfter('|').toInt()) } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    var pdf by mutableStateOf<LoadedPdf?>(null)
        private set
    var mergeList by mutableStateOf(listOf<LoadedPdf>())
        private set
    var preview by mutableStateOf<Bitmap?>(null)
        private set

    /** What to do once the user has chosen where to save. */
    private var pending: ((File) -> Unit)? = null

    private fun current() = saved.get<ArrayList<String>>("pages").orEmpty()

    private fun setPages(list: List<String>) {
        saved["pages"] = ArrayList(list)
    }

    private fun work(done: String? = null, block: suspend () -> Unit) {
        if (busy) return
        busy = true
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { block() }
                if (done != null) message = done
            } catch (e: Exception) {
                message = "Failed: ${e.message ?: "unsupported or protected file"}"
            } catch (e: OutOfMemoryError) {
                message = "Not enough memory. Try fewer pages or a lower quality."
            } finally {
                busy = false
            }
        }
    }

    fun newCameraFile(): File = engine.newCacheFile("jpg")

    private suspend fun append(files: List<File>) = withContext(Dispatchers.Main) {
        setPages(current() + files.map { "${it.path}|0" })
    }

    /** Keeps the full-resolution photo in the gallery as well as in the page list. */
    fun addCameraPhoto(path: String) {
        viewModelScope.launch {
            val file = File(path)
            setPages(current() + "$path|0")
            try {
                withContext(Dispatchers.IO) {
                    engine.saveToGallery("photo_${System.currentTimeMillis()}.jpg", "image/jpeg") { out ->
                        file.inputStream().use { it.copyTo(out) }
                    }
                }
                message = "Full-quality photo also saved to Pictures/OmniDesk"
            } catch (e: Exception) {
                message = "Added, but could not copy to the gallery"
            }
        }
    }

    fun addImages(uris: List<Uri>) = work { append(uris.map { engine.importToCache(it, "img") }) }

    fun move(index: Int, by: Int) {
        val list = current().toMutableList()
        val to = index + by
        if (index in list.indices && to in list.indices) {
            list.add(to, list.removeAt(index))
            setPages(list)
        }
    }

    fun rotatePage(index: Int) {
        val list = current().toMutableList()
        val item = list[index]
        list[index] = "${item.substringBefore('|')}|${(item.substringAfter('|').toInt() + 90) % 360}"
        setPages(list)
    }

    fun removePage(index: Int) {
        val list = current().toMutableList()
        File(list.removeAt(index).substringBefore('|')).delete()
        setPages(list)
    }

    fun thumbnail(path: String): Bitmap? = runCatching { engine.decodeScaled(File(path), 320) }.getOrNull()

    fun choosePdf(uri: Uri) = work {
        val file = engine.importToCache(uri, "pdf")
        val loaded = LoadedPdf(file, engine.pageCount(file))
        withContext(Dispatchers.Main) {
            pdf = loaded
            preview = null
        }
    }

    fun chooseMerge(uris: List<Uri>) = work {
        val loaded = uris.map { uri ->
            engine.importToCache(uri, "pdf").let { LoadedPdf(it, engine.pageCount(it)) }
        }
        withContext(Dispatchers.Main) { mergeList = mergeList + loaded }
    }

    fun moveMerge(index: Int) {
        if (index > 0) mergeList = mergeList.toMutableList().apply { add(index - 1, removeAt(index)) }
    }

    fun clearMerge() {
        mergeList = emptyList()
    }

    fun showPage(index: Int) {
        val file = pdf?.file ?: return
        work {
            val bitmap = engine.preview(file, index)
            withContext(Dispatchers.Main) { preview = bitmap }
        }
    }

    fun exportImages(png: Boolean, dpi: Int) {
        val file = pdf?.file ?: return
        work("Pages saved to Pictures/OmniDesk") { engine.pdfToImages(file, png, dpi) }
    }

    fun prepare(action: (File) -> Unit) {
        pending = action
    }

    fun preparePhotosPdf(options: PdfOptions, enhance: Boolean = false, grayscale: Boolean = false) {
        val list = pages.value
        prepare { engine.imagesToPdf(list, options, it, enhance, grayscale) }
    }

    fun prepareMerge() {
        val files = mergeList.map { it.file }
        prepare { engine.merge(files, it) }
    }

    fun prepareExtract(indexes: List<Int>) = pdf?.file?.let { f -> prepare { engine.extract(f, indexes, it) } }

    fun prepareRotate(indexes: List<Int>) = pdf?.file?.let { f -> prepare { engine.rotate(f, indexes, it) } }

    fun prepareText(page: Int, x: Float, y: Float, text: String, size: Float) =
        pdf?.file?.let { f -> prepare { engine.addText(f, page, x, y, text, size, it) } }

    var lastCompressed by mutableStateOf<java.io.File?>(null)
        private set

    fun compressLastPhoto(targetKb: Int) {
        val list = pages.value
        if (list.isEmpty()) return
        val path = list.last().path
        work("Compressed! Save or share from Pictures/OmniDesk") {
            val source = java.io.File(path)
            val bitmap = withContext(Dispatchers.IO) { engine.decodeScaled(source, 4096) }
            val result = com.omnidesk.app.feature.compress.domain.fitToSize(
                bitmap.width, bitmap.height, targetKb * 1024, false,
            ) { w, h, quality ->
                val scaled = if (w == bitmap.width && h == bitmap.height) bitmap
                else android.graphics.Bitmap.createScaledBitmap(bitmap, w, h, true)
                java.io.ByteArrayOutputStream().also {
                    scaled.compress(android.graphics.Bitmap.CompressFormat.JPEG, quality, it)
                }.toByteArray()
            }
            bitmap.recycle()
            if (result == null) {
                withContext(Dispatchers.Main) { message = "Cannot fit in ${targetKb} KB. Try a larger size." }
                return@work
            }
            val bytes = com.omnidesk.app.feature.compress.domain.setJpegDpi(result.bytes, 300)
            engine.saveToGallery("compressed_${System.currentTimeMillis()}.jpg", "image/jpeg") { it.write(bytes) }
            val file = engine.newCacheFile("jpg")
            file.writeBytes(bytes)
            withContext(Dispatchers.Main) {
                lastCompressed = file
                message = "${result.width}×${result.height}, ${bytes.size / 1024} KB — saved to gallery"
            }
        }
    }

    fun save(uri: Uri?) {
        val action = pending
        pending = null
        if (uri == null) return
        if (action == null) {
            message = "Please try again."
            return
        }
        work("PDF saved") { engine.writeTo(uri, action) }
    }
    fun prepareWatermark(text: String, opacity: Float) = pdf?.file?.let { f -> prepare { engine.addWatermark(f, text, opacity, it) } }
    fun preparePageNumbers() = pdf?.file?.let { f -> prepare { engine.addPageNumbers(f, it) } }
    fun prepareProtect(password: String) = pdf?.file?.let { f -> prepare { engine.protectPdf(f, password, it) } }
    fun prepareReverse() = pdf?.file?.let { f -> prepare { engine.reversePages(f, it) } }
    fun prepareDelete(indexes: List<Int>) = pdf?.file?.let { f -> prepare { engine.deletePages(f, indexes, it) } }
    fun prepareDuplicate(indexes: List<Int>) = pdf?.file?.let { f -> prepare { engine.duplicatePages(f, indexes, it) } }
    fun prepareGrayscale() = pdf?.file?.let { f -> prepare { engine.convertToGrayscale(f, it) } }
    fun prepareHeaderFooter(header: String, footer: String) = pdf?.file?.let { f -> prepare { engine.addHeaderFooter(f, header, footer, it) } }
}
