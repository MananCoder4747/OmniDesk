package com.omnidesk.app.feature.compress.presentation

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.omnidesk.app.feature.compress.domain.fitToSize
import com.omnidesk.app.feature.compress.domain.padJpeg
import com.omnidesk.app.feature.compress.domain.setJpegDpi
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import javax.inject.Inject
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class Source(val file: File, val name: String, val isPdf: Boolean) {
    val bytes: Long get() = file.length()
}

data class Output(val file: File, val detail: String)

/** Null width and height keep the photo's own shape. */
data class PhotoTarget(val width: Int?, val height: Int?, val crop: Boolean, val maxKb: Int, val minKb: Int)

private const val DPI = 300

@HiltViewModel
class CompressViewModel @Inject constructor(@ApplicationContext private val context: Context) : ViewModel() {
    var source by mutableStateOf<Source?>(null)
        private set
    var output by mutableStateOf<Output?>(null)
        private set
    var busy by mutableStateOf(false)
        private set
    var message by mutableStateOf<String?>(null)

    private val folder get() = File(context.cacheDir, "studio/compress").apply { mkdirs() }

    private fun work(block: suspend () -> Unit) {
        if (busy) return
        busy = true
        message = null
        viewModelScope.launch {
            try {
                block()
            } catch (e: Exception) {
                message = "Could not process this file. Password-protected PDFs are not supported here."
            } catch (e: OutOfMemoryError) {
                message = "This file is too large for the phone's memory."
            } finally {
                busy = false
            }
        }
    }

    fun pick(uri: Uri) = work {
        source = withContext(Dispatchers.IO) {
            var name = "file"
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                if (it.moveToFirst()) name = it.getString(0) ?: name
            }
            val isPdf = context.contentResolver.getType(uri) == "application/pdf"
            val file = File(folder, "input")
            context.contentResolver.openInputStream(uri).use { input ->
                requireNotNull(input)
                file.outputStream().use { input.copyTo(it) }
            }
            Source(file, name.substringBeforeLast('.'), isPdf)
        }
        output = null
    }

    fun reducePhoto(target: PhotoTarget) = work {
        val input = source ?: return@work
        output = null
        val result = withContext(Dispatchers.Default) { photo(input, target) }
        if (result == null) message = "Cannot reach ${target.maxKb} KB at this pixel size. Raise the limit or reduce the pixels."
        output = result
    }

    private fun photo(input: Source, target: PhotoTarget): Output? {
        val original = ImageDecoder.decodeBitmap(ImageDecoder.createSource(input.file)) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val longest = max(info.size.width, info.size.height)
            if (longest > 4096) {
                decoder.setTargetSize(info.size.width * 4096 / longest, info.size.height * 4096 / longest)
            }
        }
        val fixed = target.width != null && target.height != null
        val width = if (fixed) target.width!! else original.width
        val height = if (fixed) target.height!! else original.height

        // Draw on white (JPEG has no transparency), either filling the frame or fitting inside it.
        fun render(w: Int, h: Int): Bitmap {
            val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            canvas.drawColor(Color.WHITE)
            val sx = w.toFloat() / original.width
            val sy = h.toFloat() / original.height
            val scale = if (target.crop) max(sx, sy) else min(sx, sy)
            val dw = original.width * scale
            val dh = original.height * scale
            val left = (w - dw) / 2
            val top = (h - dh) / 2
            canvas.drawBitmap(original, null, RectF(left, top, left + dw, top + dh), Paint(Paint.FILTER_BITMAP_FLAG))
            return bitmap
        }

        var cached: Pair<Pair<Int, Int>, Bitmap>? = null
        val encoded = fitToSize(width, height, target.maxKb * 1024, fixed) { w, h, quality ->
            val bitmap = cached?.takeIf { it.first == w to h }?.second
                ?: render(w, h).also { cached = (w to h) to it }
            ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.JPEG, quality, it) }.toByteArray()
        } ?: return null

        var bytes = setJpegDpi(encoded.bytes, DPI)
        if (target.minKb > 0) bytes = padJpeg(bytes, target.minKb * 1024)
        val file = File(folder, "${input.name}_${bytes.size / 1024}KB.jpg")
        file.writeBytes(bytes)
        return Output(file, "${encoded.width} × ${encoded.height} px, $DPI DPI, JPG")
    }

    fun reducePdf(maxKb: Int) = work {
        val input = source ?: return@work
        output = null
        if (input.bytes <= maxKb * 1024L) {
            message = "This PDF is already under $maxKb KB."
            return@work
        }
        val result = withContext(Dispatchers.IO) { pdf(input, maxKb) }
        if (result == null) message = "Cannot reach $maxKb KB. Try removing pages first (PDF Studio, Edit PDF)."
        output = result
    }

    private fun pdf(input: Source, maxKb: Int): Output? {
        val file = File(folder, "${input.name}_small.pdf")
        // From sharpest to smallest; stop at the first that fits.
        val steps = listOf(200 to 85, 150 to 80, 150 to 60, 120 to 60, 100 to 55, 96 to 40, 72 to 45, 72 to 25, 55 to 20)
        for ((dpi, quality) in steps) {
            rebuild(input.file, file, dpi, quality)
            if (file.length() <= maxKb * 1024L) return Output(file, "PDF at $dpi DPI")
        }
        file.delete()
        return null
    }

    private fun rebuild(from: File, to: File, dpi: Int, quality: Int) {
        ParcelFileDescriptor.open(from, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
            PdfRenderer(fd).use { renderer ->
                PDDocument(MemoryUsageSetting.setupTempFileOnly()).use { document ->
                    for (index in 0 until renderer.pageCount) {
                        renderer.openPage(index).use { page ->
                            val scale = min(dpi / 72f, 3000f / max(page.width, page.height))
                            val bitmap = Bitmap.createBitmap(
                                max(1, (page.width * scale).roundToInt()),
                                max(1, (page.height * scale).roundToInt()),
                                Bitmap.Config.ARGB_8888,
                            )
                            bitmap.eraseColor(Color.WHITE)
                            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                            val jpeg = ByteArrayOutputStream()
                            bitmap.compress(Bitmap.CompressFormat.JPEG, quality, jpeg)
                            bitmap.recycle()

                            val size = PDRectangle(page.width.toFloat(), page.height.toFloat())
                            val newPage = PDPage(size)
                            document.addPage(newPage)
                            val image = JPEGFactory.createFromStream(document, ByteArrayInputStream(jpeg.toByteArray()))
                            PDPageContentStream(document, newPage).use {
                                it.drawImage(image, 0f, 0f, size.width, size.height)
                            }
                        }
                    }
                    document.save(to)
                }
            }
        }
    }

    fun save(uri: Uri?) {
        val result = output ?: return
        if (uri == null) return
        work {
            withContext(Dispatchers.IO) {
                context.contentResolver.openOutputStream(uri, "wt").use { out ->
                    requireNotNull(out)
                    result.file.inputStream().use { it.copyTo(out) }
                }
            }
            message = "Saved"
        }
    }
}
