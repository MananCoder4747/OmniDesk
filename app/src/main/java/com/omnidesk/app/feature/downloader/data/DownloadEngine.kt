package com.omnidesk.app.feature.downloader.data

import android.content.ContentValues
import android.content.Context
import android.os.Environment
import android.provider.MediaStore
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.min

data class DownloadProgress(
    val id: Long,
    val fileName: String,
    val url: String,
    val totalBytes: Long,
    val downloadedBytes: AtomicLong = AtomicLong(0),
    val speed: AtomicLong = AtomicLong(0), // bytes per second
    val status: DownloadStatus = DownloadStatus.QUEUED,
    val error: String? = null,
    val cancelled: AtomicBoolean = AtomicBoolean(false),
    val paused: AtomicBoolean = AtomicBoolean(false),
    val filePath: String? = null,
)

enum class DownloadStatus { QUEUED, DOWNLOADING, PAUSED, COMPLETED, FAILED, CANCELLED }

private const val CHUNK_SIZE = 256 * 1024 // 256 KB buffer
private const val MAX_THREADS = 32

@Singleton
class DownloadEngine @Inject constructor(@ApplicationContext private val context: Context) {

    private val tempDir get() = File(context.cacheDir, "downloads").apply { mkdirs() }

    /** Detects file name from URL or Content-Disposition header. */
    fun detectFileName(urlStr: String): String {
        try {
            val conn = URL(urlStr).openConnection() as HttpURLConnection
            conn.requestMethod = "HEAD"
            conn.instanceFollowRedirects = true
            conn.connectTimeout = 10_000
            conn.connect()
            val disposition = conn.getHeaderField("Content-Disposition")
            conn.disconnect()
            if (disposition != null) {
                val match = Regex("""filename[*]?=["']?([^"';\n]+)""").find(disposition)
                if (match != null) return sanitize(match.groupValues[1].trim())
            }
        } catch (_: Exception) {}
        val path = URL(urlStr).path
        val name = path.substringAfterLast('/')
        return if (name.isNotBlank() && name.contains('.')) sanitize(name) else "download_${System.currentTimeMillis()}"
    }

    private fun sanitize(name: String) = name.replace(Regex("[^\\p{L}\\p{N}._ -]"), "_").takeLast(100)

    /** Probes the server to get the file size and whether it supports range requests. */
    fun probe(urlStr: String): Pair<Long, Boolean> {
        val conn = URL(urlStr).openConnection() as HttpURLConnection
        conn.requestMethod = "HEAD"
        conn.instanceFollowRedirects = true
        conn.connectTimeout = 10_000
        conn.connect()
        val length = conn.getHeaderField("Content-Length")?.toLongOrNull() ?: -1
        val acceptRanges = conn.getHeaderField("Accept-Ranges")?.contains("bytes", true) == true
        conn.disconnect()
        return length to acceptRanges
    }

    /**
     * Downloads a file using multiple threads if the server supports range requests.
     * Falls back to single-threaded for small files or servers without range support.
     */
    fun download(progress: DownloadProgress, onUpdate: (DownloadProgress) -> Unit): File {
        val (totalBytes, supportsRange) = try {
            probe(progress.url)
        } catch (e: Exception) {
            -1L to false
        }

        val updatedProgress = progress.copy(totalBytes = if (totalBytes > 0) totalBytes else progress.totalBytes)
        val tempFile = File(tempDir, "${progress.id}_${progress.fileName}")

        if (supportsRange && totalBytes > 1_000_000) {
            multiThreadDownload(updatedProgress, tempFile, totalBytes, onUpdate)
        } else {
            singleThreadDownload(updatedProgress, tempFile, onUpdate)
        }

        return tempFile
    }

    private fun singleThreadDownload(progress: DownloadProgress, outFile: File, onUpdate: (DownloadProgress) -> Unit) {
        val conn = URL(progress.url).openConnection() as HttpURLConnection
        conn.instanceFollowRedirects = true
        conn.connectTimeout = 15_000
        conn.readTimeout = 30_000

        // Resume support
        val existing = if (outFile.exists()) outFile.length() else 0L
        if (existing > 0) {
            conn.setRequestProperty("Range", "bytes=$existing-")
        }

        conn.connect()
        val code = conn.responseCode
        if (code !in listOf(200, 206)) throw RuntimeException("HTTP $code")

        val total = if (code == 206) existing + (conn.contentLengthLong) else conn.contentLengthLong
        progress.downloadedBytes.set(existing)

        val raf = RandomAccessFile(outFile, "rw")
        raf.seek(existing)

        val buffer = ByteArray(CHUNK_SIZE)
        val startTime = System.currentTimeMillis()
        var lastSpeedUpdate = startTime

        conn.inputStream.use { input ->
            while (!progress.cancelled.get()) {
                while (progress.paused.get() && !progress.cancelled.get()) {
                    Thread.sleep(200)
                }
                val read = input.read(buffer)
                if (read == -1) break
                raf.write(buffer, 0, read)
                val downloaded = progress.downloadedBytes.addAndGet(read.toLong())

                val now = System.currentTimeMillis()
                if (now - lastSpeedUpdate > 500) {
                    val elapsed = (now - startTime) / 1000.0
                    if (elapsed > 0) progress.speed.set(((downloaded - existing) / elapsed).toLong())
                    lastSpeedUpdate = now
                    onUpdate(progress.copy(
                        totalBytes = total,
                        status = if (progress.paused.get()) DownloadStatus.PAUSED else DownloadStatus.DOWNLOADING,
                    ))
                }
            }
        }
        raf.close()
        conn.disconnect()
    }

    private fun multiThreadDownload(progress: DownloadProgress, outFile: File, totalBytes: Long, onUpdate: (DownloadProgress) -> Unit) {
        val threads = min(MAX_THREADS, ((totalBytes / 250_000) + 1).toInt().coerceAtMost(MAX_THREADS))
        val chunkSize = totalBytes / threads
        val raf = RandomAccessFile(outFile, "rw")
        raf.setLength(totalBytes)

        val startTime = System.currentTimeMillis()
        val workers = (0 until threads).map { i ->
            val from = i * chunkSize
            val to = if (i == threads - 1) totalBytes - 1 else (i + 1) * chunkSize - 1
            Thread {
                try {
                    val conn = URL(progress.url).openConnection() as HttpURLConnection
                    conn.instanceFollowRedirects = true
                    conn.setRequestProperty("Range", "bytes=$from-$to")
                    conn.connectTimeout = 15_000
                    conn.readTimeout = 30_000
                    conn.connect()

                    val buffer = ByteArray(CHUNK_SIZE)
                    var position = from

                    conn.inputStream.use { input ->
                        while (!progress.cancelled.get() && position <= to) {
                            while (progress.paused.get() && !progress.cancelled.get()) Thread.sleep(200)
                            val read = input.read(buffer, 0, min(CHUNK_SIZE, (to - position + 1).toInt()))
                            if (read == -1) break
                            synchronized(raf) {
                                raf.seek(position)
                                raf.write(buffer, 0, read)
                            }
                            position += read
                            progress.downloadedBytes.addAndGet(read.toLong())
                        }
                    }
                    conn.disconnect()
                } catch (e: Exception) {
                    if (!progress.cancelled.get()) throw e
                }
            }.also { it.start() }
        }

        // Monitor progress
        Thread {
            while (workers.any { it.isAlive }) {
                val now = System.currentTimeMillis()
                val elapsed = (now - startTime) / 1000.0
                if (elapsed > 0) progress.speed.set((progress.downloadedBytes.get() / elapsed).toLong())
                onUpdate(progress.copy(
                    totalBytes = totalBytes,
                    status = if (progress.paused.get()) DownloadStatus.PAUSED else DownloadStatus.DOWNLOADING,
                ))
                Thread.sleep(500)
            }
        }.start()

        workers.forEach { it.join() }
        raf.close()
    }

    /** Moves the downloaded file to the public Downloads folder. */
    fun moveToDownloads(tempFile: File, fileName: String): String {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, fileName)
            put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/OmniDesk")
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val collection = MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val uri = resolver.insert(collection, values) ?: throw RuntimeException("Cannot create file")
        try {
            resolver.openOutputStream(uri).use { out ->
                requireNotNull(out)
                tempFile.inputStream().use { it.copyTo(out) }
            }
            resolver.update(uri, ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }, null, null)
        } catch (e: Exception) {
            resolver.delete(uri, null, null)
            throw e
        }
        tempFile.delete()
        return "${Environment.DIRECTORY_DOWNLOADS}/OmniDesk/$fileName"
    }
}
