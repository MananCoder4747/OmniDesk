package com.omnidesk.app.feature.downloader.presentation

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import androidx.compose.runtime.mutableStateListOf
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.omnidesk.app.R
import com.omnidesk.app.feature.downloader.data.DownloadEngine
import com.omnidesk.app.feature.downloader.data.DownloadProgress
import com.omnidesk.app.feature.downloader.data.DownloadStatus
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@HiltViewModel
class DownloadViewModel @Inject constructor(
    private val engine: DownloadEngine,
    @ApplicationContext private val context: Context,
) : ViewModel() {
    val downloads = mutableStateListOf<DownloadProgress>()
    private var nextId = 1L
    private val notificationManager = context.getSystemService(NotificationManager::class.java)

    init {
        notificationManager.createNotificationChannel(
            NotificationChannel("downloads", "Downloads", NotificationManager.IMPORTANCE_LOW)
        )
    }

    fun addDownload(url: String) {
        // Check if it's a magnet link
        if (url.startsWith("magnet:")) {
            addMagnet(url)
            return
        }
        val id = nextId++
        viewModelScope.launch {
            val fileName = withContext(Dispatchers.IO) { engine.detectFileName(url) }
            val progress = DownloadProgress(id = id, fileName = fileName, url = url, totalBytes = -1)
            downloads.add(progress)
            startDownload(progress)
        }
    }

    fun addMagnet(magnetUri: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val magnet = com.omnidesk.app.feature.downloader.torrent.parseMagnet(magnetUri)
            if (magnet == null) {
                withContext(Dispatchers.Main) {
                    torrents.add(com.omnidesk.app.feature.downloader.torrent.TorrentProgress(
                        name = "Invalid magnet link",
                        totalBytes = 0, piecesTotal = 0,
                        error = "Could not parse this magnet link",
                    ))
                }
                return@launch
            }

            withContext(Dispatchers.Main) {
                torrents.add(com.omnidesk.app.feature.downloader.torrent.TorrentProgress(
                    name = "${magnet.name} (finding peers...)",
                    totalBytes = 0, piecesTotal = 0,
                ))
            }
            val torrentIndex = torrents.lastIndex

            try {
                // Step 1: Find peers via DHT + trackers
                val dhtPeers = com.omnidesk.app.feature.downloader.torrent.DhtBootstrap.findPeers(magnet.infoHash)
                val trackerPeers = magnet.trackers.flatMap { tracker ->
                    try {
                        // Build a minimal meta just for the tracker announce
                        val dummyMeta = com.omnidesk.app.feature.downloader.torrent.TorrentMeta(
                            magnet.name, tracker, listOf(tracker), 0, emptyList(), emptyList(), 0, magnet.infoHash
                        )
                        com.omnidesk.app.feature.downloader.torrent.TrackerClient.announce(dummyMeta, 0)
                    } catch (_: Exception) { emptyList() }
                }
                val allPeers = (dhtPeers + trackerPeers).distinctBy { "${it.ip}:${it.port}" }

                if (allPeers.isEmpty()) {
                    withContext(Dispatchers.Main) {
                        if (torrentIndex in torrents.indices) {
                            torrents[torrentIndex] = torrents[torrentIndex].copy(error = "No peers found for this magnet link")
                        }
                    }
                    return@launch
                }

                // Step 2: Download metadata from peers (BEP-9)
                withContext(Dispatchers.Main) {
                    if (torrentIndex in torrents.indices) {
                        torrents[torrentIndex] = torrents[torrentIndex].copy(
                            name = "${magnet.name} (downloading metadata from ${allPeers.size} peers...)"
                        )
                    }
                }

                val meta = com.omnidesk.app.feature.downloader.torrent.MetadataDownloader.download(
                    allPeers, magnet.infoHash, com.omnidesk.app.feature.downloader.torrent.TrackerClient.getPeerId()
                )

                if (meta == null) {
                    withContext(Dispatchers.Main) {
                        if (torrentIndex in torrents.indices) {
                            torrents[torrentIndex] = torrents[torrentIndex].copy(
                                error = "Could not download torrent metadata. Try a .torrent file instead."
                            )
                        }
                    }
                    return@launch
                }

                // Step 3: Start the actual download
                withContext(Dispatchers.Main) {
                    if (torrentIndex in torrents.indices) torrents.removeAt(torrentIndex)
                }

                val outputDir = java.io.File(
                    android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS),
                    "OmniDesk"
                ).apply { mkdirs() }

                val downloader = com.omnidesk.app.feature.downloader.torrent.TorrentDownloader(meta, outputDir)
                withContext(Dispatchers.Main) { torrents.add(downloader.progress) }

                launch(Dispatchers.IO) { downloader.download() }
                launch(Dispatchers.IO) {
                    while (!downloader.progress.done && !downloader.progress.cancelled.get() && downloader.progress.error == null) {
                        withContext(Dispatchers.Main) {
                            val idx = torrents.indexOfFirst { it === downloader.progress }
                            if (idx >= 0) torrents[idx] = downloader.progress.copy()
                        }
                        Thread.sleep(1000)
                    }
                    withContext(Dispatchers.Main) {
                        val idx = torrents.indexOfFirst { it === downloader.progress }
                        if (idx >= 0) torrents[idx] = downloader.progress.copy()
                    }
                    if (downloader.progress.done) {
                        notificationManager.notify(
                            (1000 + torrents.size),
                            Notification.Builder(context, "downloads")
                                .setSmallIcon(R.drawable.ic_khata)
                                .setContentTitle(meta.name)
                                .setContentText("Torrent download complete")
                                .setAutoCancel(true)
                                .build()
                        )
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    if (torrentIndex in torrents.indices) {
                        torrents[torrentIndex] = torrents[torrentIndex].copy(error = "Error: ${e.message}")
                    }
                }
            }
        }
    }

    private fun startDownload(progress: DownloadProgress) {
        viewModelScope.launch(Dispatchers.IO) {
            val index = downloads.indexOfFirst { it.id == progress.id }
            if (index < 0) return@launch
            downloads[index] = progress.copy(status = DownloadStatus.DOWNLOADING)

            try {
                val file = engine.download(progress) { updated ->
                    val i = downloads.indexOfFirst { it.id == updated.id }
                    if (i >= 0) downloads[i] = updated

                    // Update notification
                    val pct = if (updated.totalBytes > 0) (updated.downloadedBytes.get() * 100 / updated.totalBytes).toInt() else 0
                    val speed = formatSpeed(updated.speed.get())
                    notificationManager.notify(
                        updated.id.toInt(),
                        Notification.Builder(context, "downloads")
                            .setSmallIcon(R.drawable.ic_khata)
                            .setContentTitle(updated.fileName)
                            .setContentText("$pct% · $speed")
                            .setProgress(100, pct, updated.totalBytes <= 0)
                            .setOngoing(true)
                            .build()
                    )
                }

                if (progress.cancelled.get()) {
                    file.delete()
                    val i = downloads.indexOfFirst { it.id == progress.id }
                    if (i >= 0) downloads[i] = downloads[i].copy(status = DownloadStatus.CANCELLED)
                    notificationManager.cancel(progress.id.toInt())
                    return@launch
                }

                val path = engine.moveToDownloads(file, progress.fileName)
                val i = downloads.indexOfFirst { it.id == progress.id }
                if (i >= 0) downloads[i] = downloads[i].copy(
                    status = DownloadStatus.COMPLETED,
                    filePath = path,
                )

                notificationManager.notify(
                    progress.id.toInt(),
                    Notification.Builder(context, "downloads")
                        .setSmallIcon(R.drawable.ic_khata)
                        .setContentTitle(progress.fileName)
                        .setContentText("Downloaded to Downloads/OmniDesk")
                        .setAutoCancel(true)
                        .build()
                )
            } catch (e: Exception) {
                val i = downloads.indexOfFirst { it.id == progress.id }
                if (i >= 0) downloads[i] = downloads[i].copy(
                    status = DownloadStatus.FAILED,
                    error = e.message ?: "Unknown error",
                )
                notificationManager.cancel(progress.id.toInt())
            }
        }
    }

    fun pause(id: Long) {
        downloads.firstOrNull { it.id == id }?.paused?.set(true)
    }

    fun resume(id: Long) {
        val item = downloads.firstOrNull { it.id == id } ?: return
        item.paused.set(false)
        if (item.status == DownloadStatus.FAILED) {
            // Retry
            val index = downloads.indexOf(item)
            val fresh = item.copy(
                status = DownloadStatus.QUEUED,
                error = null,
                downloadedBytes = AtomicLong(0),
            )
            downloads[index] = fresh
            startDownload(fresh)
        }
    }

    fun cancel(id: Long) {
        downloads.firstOrNull { it.id == id }?.cancelled?.set(true)
        notificationManager.cancel(id.toInt())
    }

    fun remove(id: Long) {
        cancel(id)
        downloads.removeAll { it.id == id }
    }

    fun clearCompleted() {
        downloads.removeAll { it.status in listOf(DownloadStatus.COMPLETED, DownloadStatus.CANCELLED, DownloadStatus.FAILED) }
    }

    // ---- Torrent support ----
    val torrents = mutableStateListOf<com.omnidesk.app.feature.downloader.torrent.TorrentProgress>()

    fun addTorrent(torrentBytes: ByteArray) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val meta = com.omnidesk.app.feature.downloader.torrent.TorrentMeta.parse(torrentBytes)
                val outputDir = java.io.File(
                    android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS),
                    "OmniDesk"
                ).apply { mkdirs() }

                val downloader = com.omnidesk.app.feature.downloader.torrent.TorrentDownloader(meta, outputDir)
                withContext(Dispatchers.Main) { torrents.add(downloader.progress) }

                // Run in background
                launch(Dispatchers.IO) {
                    downloader.download()
                    // Update notification
                    if (downloader.progress.done) {
                        notificationManager.notify(
                            (1000 + torrents.size),
                            Notification.Builder(context, "downloads")
                                .setSmallIcon(R.drawable.ic_khata)
                                .setContentTitle(meta.name)
                                .setContentText("Torrent download complete")
                                .setAutoCancel(true)
                                .build()
                        )
                    }
                }

                // Progress monitor
                launch(Dispatchers.IO) {
                    while (!downloader.progress.done && !downloader.progress.cancelled.get() && downloader.progress.error == null) {
                        withContext(Dispatchers.Main) {
                            val idx = torrents.indexOfFirst { it === downloader.progress }
                            if (idx >= 0) torrents[idx] = downloader.progress.copy()
                        }
                        Thread.sleep(1000)
                    }
                    withContext(Dispatchers.Main) {
                        val idx = torrents.indexOfFirst { it === downloader.progress }
                        if (idx >= 0) torrents[idx] = downloader.progress.copy()
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    torrents.add(com.omnidesk.app.feature.downloader.torrent.TorrentProgress(
                        name = "Invalid torrent",
                        totalBytes = 0,
                        piecesTotal = 0,
                        error = e.message ?: "Could not parse torrent file",
                    ))
                }
            }
        }
    }

    fun cancelTorrent(index: Int) {
        torrents.getOrNull(index)?.cancelled?.set(true)
    }

    fun pauseTorrent(index: Int) {
        torrents.getOrNull(index)?.paused?.let { it.set(!it.get()) }
    }

    fun removeTorrent(index: Int) {
        cancelTorrent(index)
        if (index in torrents.indices) torrents.removeAt(index)
    }
}

fun formatSpeed(bytesPerSec: Long): String = when {
    bytesPerSec >= 1_000_000 -> "${"%.1f".format(bytesPerSec / 1_000_000.0)} MB/s"
    bytesPerSec >= 1_000 -> "${"%.0f".format(bytesPerSec / 1_000.0)} KB/s"
    else -> "$bytesPerSec B/s"
}

fun formatSize(bytes: Long): String = when {
    bytes >= 1_000_000_000 -> "${"%.2f".format(bytes / 1_000_000_000.0)} GB"
    bytes >= 1_000_000 -> "${"%.1f".format(bytes / 1_000_000.0)} MB"
    bytes >= 1_000 -> "${"%.0f".format(bytes / 1_000.0)} KB"
    bytes >= 0 -> "$bytes B"
    else -> "Unknown"
}
