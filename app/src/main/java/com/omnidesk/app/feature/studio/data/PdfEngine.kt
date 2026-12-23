package com.omnidesk.app.feature.studio.data

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.graphics.pdf.PdfRenderer
import android.media.ExifInterface
import android.net.Uri
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.multipdf.PDFMergerUtility
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import com.tom_roush.pdfbox.util.Matrix
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID
import javax.inject.Inject
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

enum class PaperSize(val label: String) { A4("A4"), LETTER("Letter"), FIT("Fit photo") }
enum class Quality(val label: String, val maxSide: Int, val jpeg: Int) {
    ORIGINAL("Original", 0, 100), HIGH("High", 2480, 90), SMALL("Small file", 1600, 70)
}
data class PdfOptions(val paper: PaperSize, val marginPt: Float, val quality: Quality)
data class ImagePage(val path: String, val rotation: Int = 0)

/** All methods block: call them from Dispatchers.IO. */
class PdfEngine @Inject constructor(@ApplicationContext private val context: Context) {

    fun newCacheFile(extension: String): File =
        File(context.cacheDir, "studio").apply { mkdirs() }.resolve("${UUID.randomUUID()}.$extension")

    /** Copies the exact bytes, so nothing is lost and the file stays readable later. */
    fun importToCache(uri: Uri, extension: String): File {
        val file = newCacheFile(extension)
        context.contentResolver.openInputStream(uri).use { input ->
            requireNotNull(input) { "Cannot open file" }
            file.outputStream().use { input.copyTo(it) }
        }
        return file
    }

    fun writeTo(uri: Uri, block: (File) -> Unit) {
        val temp = newCacheFile("tmp")
        try {
            block(temp)
            context.contentResolver.openOutputStream(uri, "wt").use { out ->
                requireNotNull(out) { "Cannot save here" }
                temp.inputStream().use { it.copyTo(out) }
            }
        } finally {
            temp.delete()
        }
    }

    fun saveToGallery(name: String, mime: String, write: (java.io.OutputStream) -> Unit) {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, name)
            put(MediaStore.Images.Media.MIME_TYPE, mime)
            put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/OmniDesk")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val collection = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val uri = requireNotNull(resolver.insert(collection, values)) { "Cannot create image" }
        try {
            resolver.openOutputStream(uri).use { write(requireNotNull(it)) }
            resolver.update(uri, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null)
        } catch (e: Exception) {
            resolver.delete(uri, null, null)
            throw e
        }
    }

    fun decodeScaled(file: File, maxSide: Int): Bitmap =
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(file)) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val longest = max(info.size.width, info.size.height)
            if (maxSide > 0 && longest > maxSide) {
                val scale = maxSide.toFloat() / longest
                decoder.setTargetSize(
                    max(1, (info.size.width * scale).roundToInt()),
                    max(1, (info.size.height * scale).roundToInt()),
                )
            }
        }

    // ---------- photos to PDF ----------

    private class Embedded(val image: PDImageXObject, val rotation: Int)

    private fun embed(document: PDDocument, file: File, quality: Quality, enhance: Boolean, grayscale: Boolean): Embedded {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        if (quality == Quality.ORIGINAL && bounds.outMimeType == "image/jpeg") {
            val rotation = when (ExifInterface(file.path).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1)) {
                ExifInterface.ORIENTATION_UNDEFINED, ExifInterface.ORIENTATION_NORMAL -> 0
                ExifInterface.ORIENTATION_ROTATE_90 -> 90
                ExifInterface.ORIENTATION_ROTATE_180 -> 180
                ExifInterface.ORIENTATION_ROTATE_270 -> 270
                else -> null // mirrored: needs re-encoding
            }
            // The camera's JPEG goes into the PDF byte for byte: no recompression.
            if (rotation != null) {
                return file.inputStream().use { Embedded(JPEGFactory.createFromStream(document, it), rotation) }
            }
        }
        var bitmap = decodeScaled(file, quality.maxSide) // ImageDecoder applies EXIF rotation
        if (enhance) {
            val enhanced = com.omnidesk.app.feature.studio.domain.enhanceForScan(bitmap)
            bitmap.recycle()
            bitmap = enhanced
        }
        if (grayscale) {
            val gray = com.omnidesk.app.feature.studio.domain.toGrayscale(bitmap)
            bitmap.recycle()
            bitmap = gray
        }
        try {
            if (quality == Quality.ORIGINAL && bounds.outMimeType == "image/png") {
                return Embedded(LosslessFactory.createFromImage(document, bitmap), 0)
            }
            val bytes = ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.JPEG, quality.jpeg, it) }
            return Embedded(JPEGFactory.createFromStream(document, ByteArrayInputStream(bytes.toByteArray())), 0)
        } finally {
            bitmap.recycle()
        }
    }

    fun imagesToPdf(pages: List<ImagePage>, options: PdfOptions, out: File, enhance: Boolean = false, grayscale: Boolean = false) {
        PDDocument(MemoryUsageSetting.setupTempFileOnly()).use { document ->
            for (item in pages) {
                val embedded = embed(document, File(item.path), options.quality, enhance, grayscale)
                val image = embedded.image
                val rotation = (embedded.rotation + item.rotation) % 360
                val sideways = rotation == 90 || rotation == 270
                val shownW = (if (sideways) image.height else image.width).toFloat()
                val shownH = (if (sideways) image.width else image.height).toFloat()
                val margin = options.marginPt

                val size = when (options.paper) {
                    PaperSize.FIT -> PDRectangle(shownW * 72f / 300f + 2 * margin, shownH * 72f / 300f + 2 * margin)
                    else -> {
                        val base = if (options.paper == PaperSize.A4) PDRectangle.A4 else PDRectangle.LETTER
                        if (shownW > shownH) PDRectangle(base.height, base.width) else base
                    }
                }
                val page = PDPage(size)
                document.addPage(page)

                val scale = min((size.width - 2 * margin) / shownW, (size.height - 2 * margin) / shownH)
                val w = shownW * scale
                val h = shownH * scale
                val x = (size.width - w) / 2
                val y = (size.height - h) / 2
                // Maps the image's unit square onto the page, turned clockwise by `rotation`.
                val matrix = when (rotation) {
                    90 -> Matrix(0f, -h, w, 0f, x, y + h)
                    180 -> Matrix(-w, 0f, 0f, -h, x + w, y + h)
                    270 -> Matrix(0f, h, -w, 0f, x + w, y)
                    else -> Matrix(w, 0f, 0f, h, x, y)
                }
                PDPageContentStream(document, page).use {
                    it.saveGraphicsState()
                    it.transform(matrix)
                    it.drawImage(image, 0f, 0f, 1f, 1f)
                    it.restoreGraphicsState()
                }
            }
            document.save(out)
        }
    }

    // ---------- PDF to photos ----------

    private fun <T> withRenderer(pdf: File, block: (PdfRenderer) -> T): T =
        ParcelFileDescriptor.open(pdf, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
            PdfRenderer(fd).use(block)
        }

    fun pageCount(pdf: File): Int = withRenderer(pdf) { it.pageCount }

    private fun PdfRenderer.bitmapOf(index: Int, scaleFor: (Int, Int) -> Float): Bitmap =
        openPage(index).use { page ->
            val scale = scaleFor(page.width, page.height)
            val bitmap = Bitmap.createBitmap(
                max(1, (page.width * scale).roundToInt()),
                max(1, (page.height * scale).roundToInt()),
                Bitmap.Config.ARGB_8888,
            )
            bitmap.eraseColor(Color.WHITE)
            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
            bitmap
        }

    fun preview(pdf: File, index: Int): Bitmap =
        withRenderer(pdf) { it.bitmapOf(index) { w, h -> 1200f / max(w, h) } }

    fun pdfToImages(pdf: File, png: Boolean, dpi: Int): Int = withRenderer(pdf) { renderer ->
        val stamp = System.currentTimeMillis()
        for (index in 0 until renderer.pageCount) {
            val bitmap = renderer.bitmapOf(index) { w, h -> min(dpi / 72f, 6000f / max(w, h)) }
            saveToGallery(
                "page_${stamp}_${index + 1}.${if (png) "png" else "jpg"}",
                if (png) "image/png" else "image/jpeg",
            ) { bitmap.compress(if (png) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG, 95, it) }
            bitmap.recycle()
        }
        renderer.pageCount
    }

    // ---------- editing ----------

    private fun load(file: File): PDDocument = PDDocument.load(file, MemoryUsageSetting.setupTempFileOnly())

    fun merge(files: List<File>, out: File) {
        val sources = mutableListOf<PDDocument>()
        try {
            PDDocument(MemoryUsageSetting.setupTempFileOnly()).use { result ->
                val merger = PDFMergerUtility()
                files.forEach { file -> load(file).also { sources += it }.also { merger.appendDocument(result, it) } }
                result.save(out)
            }
        } finally {
            sources.forEach { it.close() }
        }
    }

    fun extract(pdf: File, pages: List<Int>, out: File) {
        load(pdf).use { source ->
            PDDocument(MemoryUsageSetting.setupTempFileOnly()).use { result ->
                pages.forEach { result.importPage(source.getPage(it)) }
                result.save(out)
            }
        }
    }

    fun rotate(pdf: File, pages: List<Int>, out: File) {
        load(pdf).use { document ->
            pages.forEach { document.getPage(it).apply { rotation = (rotation + 90) % 360 } }
            document.save(out)
        }
    }

    fun addWatermark(pdf: File, text: String, opacity: Float, out: File) {
        load(pdf).use { document ->
            for (i in 0 until document.numberOfPages) {
                val page = document.getPage(i)
                val box = page.cropBox
                PDPageContentStream(document, page, PDPageContentStream.AppendMode.APPEND, true, true).use { stream ->
                    stream.saveGraphicsState()
                    val state = com.tom_roush.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState()
                    state.nonStrokingAlphaConstant = opacity
                    stream.setGraphicsStateParameters(state)
                    // Draw as a rotated image so any script works without font embedding
                    val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                        textSize = 72f; color = android.graphics.Color.GRAY
                    }
                    val metrics = paint.fontMetrics
                    val bitmap = android.graphics.Bitmap.createBitmap(
                        kotlin.math.max(1, paint.measureText(text).roundToInt()),
                        kotlin.math.max(1, (metrics.descent - metrics.ascent).roundToInt()),
                        android.graphics.Bitmap.Config.ARGB_8888,
                    )
                    android.graphics.Canvas(bitmap).drawText(text, 0f, -metrics.ascent, paint)
                    val image = LosslessFactory.createFromImage(document, bitmap)
                    val cx = box.width / 2; val cy = box.height / 2
                    val angle = Math.toRadians(45.0)
                    val cos = Math.cos(angle).toFloat(); val sin = Math.sin(angle).toFloat()
                    val w = bitmap.width * 0.5f; val h = bitmap.height * 0.5f
                    stream.transform(Matrix(cos * w, sin * w, -sin * h, cos * h, cx - w * cos / 2 + h * sin / 2, cy - w * sin / 2 - h * cos / 2))
                    stream.drawImage(image, 0f, 0f, 1f, 1f)
                    bitmap.recycle()
                    stream.restoreGraphicsState()
                }
            }
            document.save(out)
        }
    }

    fun addPageNumbers(pdf: File, out: File) {
        load(pdf).use { document ->
            val total = document.numberOfPages
            for (i in 0 until total) {
                val page = document.getPage(i)
                val box = page.cropBox
                val text = "Page ${i + 1} of $total"
                val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                    textSize = 36f; color = android.graphics.Color.BLACK; textAlign = android.graphics.Paint.Align.CENTER
                }
                val metrics = paint.fontMetrics
                val bitmap = android.graphics.Bitmap.createBitmap(
                    kotlin.math.max(1, paint.measureText(text).roundToInt() + 20),
                    kotlin.math.max(1, (metrics.descent - metrics.ascent).roundToInt()),
                    android.graphics.Bitmap.Config.ARGB_8888,
                )
                android.graphics.Canvas(bitmap).drawText(text, bitmap.width / 2f, -metrics.ascent, paint)
                val image = LosslessFactory.createFromImage(document, bitmap)
                val scale = 0.25f
                PDPageContentStream(document, page, PDPageContentStream.AppendMode.APPEND, true, true).use {
                    it.drawImage(image, (box.width - bitmap.width * scale) / 2, 18f, bitmap.width * scale, bitmap.height * scale)
                }
                bitmap.recycle()
            }
            document.save(out)
        }
    }

    fun protectPdf(pdf: File, password: String, out: File) {
        load(pdf).use { document ->
            val policy = com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission()
            val protection = com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy(password, password, policy)
            protection.encryptionKeyLength = 256
            document.protect(protection)
            document.save(out)
        }
    }

    /** Stamps text at a point given as fractions of the page as it appears on screen. */
    fun addText(pdf: File, pageIndex: Int, fx: Float, fy: Float, text: String, sizePt: Float, out: File) {
        // Drawn as an image so that any language and symbol works without embedding fonts.
        val scale = 4f
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = sizePt * scale; color = Color.BLACK }
        val metrics = paint.fontMetrics
        val bitmap = Bitmap.createBitmap(
            max(1, paint.measureText(text).roundToInt()),
            max(1, (metrics.descent - metrics.ascent).roundToInt()),
            Bitmap.Config.ARGB_8888,
        )
        Canvas(bitmap).drawText(text, 0f, -metrics.ascent, paint)

        load(pdf).use { document ->
            val page = document.getPage(pageIndex)
            val box = page.cropBox
            val turn = ((page.rotation % 360) + 360) % 360
            val w = box.width
            val h = box.height
            val visibleW = if (turn % 180 == 0) w else h
            val visibleH = if (turn % 180 == 0) h else w
            val left = box.lowerLeftX
            val bottom = box.lowerLeftY
            // Converts "as displayed" coordinates into the page's own coordinates.
            val toPage = when (turn) {
                90 -> Matrix(0f, 1f, -1f, 0f, left + w, bottom)
                180 -> Matrix(-1f, 0f, 0f, -1f, left + w, bottom + h)
                270 -> Matrix(0f, -1f, 1f, 0f, left, bottom + h)
                else -> Matrix(1f, 0f, 0f, 1f, left, bottom)
            }
            val image = LosslessFactory.createFromImage(document, bitmap)
            PDPageContentStream(document, page, PDPageContentStream.AppendMode.APPEND, true, true).use {
                it.transform(toPage)
                val height = bitmap.height / scale
                it.drawImage(image, fx * visibleW, visibleH - fy * visibleH - height, bitmap.width / scale, height)
            }
            document.save(out)
        }
    }

    fun reversePages(pdf: File, out: File) {
        load(pdf).use { document ->
            val pages = (0 until document.numberOfPages).map { document.getPage(it) }.reversed()
            val result = PDDocument(MemoryUsageSetting.setupTempFileOnly())
            pages.forEach { result.importPage(it) }
            result.save(out)
            result.close()
        }
    }

    fun deletePages(pdf: File, indexes: List<Int>, out: File) {
        load(pdf).use { document ->
            val keep = (0 until document.numberOfPages).filterNot { it in indexes }
            require(keep.isNotEmpty()) { "Cannot delete all pages" }
            val result = PDDocument(MemoryUsageSetting.setupTempFileOnly())
            keep.forEach { result.importPage(document.getPage(it)) }
            result.save(out)
            result.close()
        }
    }

    fun duplicatePages(pdf: File, indexes: List<Int>, out: File) {
        load(pdf).use { document ->
            val result = PDDocument(MemoryUsageSetting.setupTempFileOnly())
            for (i in 0 until document.numberOfPages) {
                result.importPage(document.getPage(i))
                if (i in indexes) result.importPage(document.getPage(i))
            }
            result.save(out)
            result.close()
        }
    }

    fun convertToGrayscale(pdf: File, out: File) {
        // Render each page as a grayscale image
        withRenderer(pdf) { renderer ->
            PDDocument(MemoryUsageSetting.setupTempFileOnly()).use { document ->
                for (i in 0 until renderer.pageCount) {
                    val bitmap = renderer.bitmapOf(i) { w, h -> min(300f / 72f, 4000f / max(w, h)) }
                    // Convert to grayscale
                    val gray = Bitmap.createBitmap(bitmap.width, bitmap.height, Bitmap.Config.ARGB_8888)
                    val canvas = Canvas(gray)
                    val paint = Paint()
                    val cm = android.graphics.ColorMatrix()
                    cm.setSaturation(0f)
                    paint.colorFilter = android.graphics.ColorMatrixColorFilter(cm)
                    canvas.drawBitmap(bitmap, 0f, 0f, paint)
                    bitmap.recycle()

                    val page = PDPage(PDRectangle(gray.width * 72f / 300f, gray.height * 72f / 300f))
                    document.addPage(page)
                    val jpeg = java.io.ByteArrayOutputStream()
                    gray.compress(Bitmap.CompressFormat.JPEG, 85, jpeg)
                    gray.recycle()
                    val image = JPEGFactory.createFromStream(document, java.io.ByteArrayInputStream(jpeg.toByteArray()))
                    PDPageContentStream(document, page).use {
                        it.drawImage(image, 0f, 0f, page.cropBox.width, page.cropBox.height)
                    }
                }
                document.save(out)
            }
        }
    }

    fun addHeaderFooter(pdf: File, header: String, footer: String, out: File) {
        load(pdf).use { document ->
            for (i in 0 until document.numberOfPages) {
                val page = document.getPage(i)
                val box = page.cropBox
                PDPageContentStream(document, page, PDPageContentStream.AppendMode.APPEND, true, true).use { stream ->
                    val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                        textSize = 32f; color = android.graphics.Color.DKGRAY; textAlign = android.graphics.Paint.Align.CENTER
                    }
                    if (header.isNotBlank()) {
                        val text = header.replace("{page}", "${i + 1}").replace("{total}", "${document.numberOfPages}")
                        val hBitmap = textToBitmap(text, paint)
                        val hImage = LosslessFactory.createFromImage(document, hBitmap)
                        val scale = 0.25f
                        stream.drawImage(hImage, (box.width - hBitmap.width * scale) / 2, box.height - 36f, hBitmap.width * scale, hBitmap.height * scale)
                        hBitmap.recycle()
                    }
                    if (footer.isNotBlank()) {
                        val text = footer.replace("{page}", "${i + 1}").replace("{total}", "${document.numberOfPages}")
                        val fBitmap = textToBitmap(text, paint)
                        val fImage = LosslessFactory.createFromImage(document, fBitmap)
                        val scale = 0.25f
                        stream.drawImage(fImage, (box.width - fBitmap.width * scale) / 2, 12f, fBitmap.width * scale, fBitmap.height * scale)
                        fBitmap.recycle()
                    }
                }
            }
            document.save(out)
        }
    }

    private fun textToBitmap(text: String, paint: android.graphics.Paint): Bitmap {
        val metrics = paint.fontMetrics
        val bitmap = Bitmap.createBitmap(
            max(1, paint.measureText(text).roundToInt() + 20),
            max(1, (metrics.descent - metrics.ascent).roundToInt()),
            Bitmap.Config.ARGB_8888,
        )
        Canvas(bitmap).drawText(text, bitmap.width / 2f, -metrics.ascent, paint)
        return bitmap
    }

}
