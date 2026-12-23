package com.omnidesk.app.feature.downloader.torrent

import java.io.File
import java.io.RandomAccessFile
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

data class TorrentProgress(
    val name: String,
    val totalBytes: Long,
    val downloadedBytes: AtomicLong = AtomicLong(0),
    val speed: AtomicLong = AtomicLong(0),
    val piecesTotal: Int,
    val piecesComplete: AtomicInteger = AtomicInteger(0),
    val peersConnected: AtomicInteger = AtomicInteger(0),
    val cancelled: AtomicBoolean = AtomicBoolean(false),
    val paused: AtomicBoolean = AtomicBoolean(false),
    var error: String? = null,
    var done: Boolean = false,
)

class TorrentDownloader(
    private val meta: TorrentMeta,
    private val outputDir: File,
    private val maxPeers: Int = 16,
) {
    private val completed = BooleanArray(meta.pieceCount)
    private val pending = ConcurrentLinkedQueue<Int>()
    val progress = TorrentProgress(
        name = meta.name,
        totalBytes = meta.totalLength,
        piecesTotal = meta.pieceCount,
    )

    fun download() {
        outputDir.mkdirs()

        // Initialize pending pieces
        for (i in 0 until meta.pieceCount) pending.add(i)

        // Create output file(s)
        val raf = RandomAccessFile(File(outputDir, meta.name), "rw")
        raf.setLength(meta.totalLength)

        val startTime = System.currentTimeMillis()

        // Get peers from tracker
        val peers = try {
            TrackerClient.announce(meta, 0)
        } catch (e: Exception) {
            progress.error = "Tracker error: ${e.message}"
            raf.close()
            return
        }

        if (peers.isEmpty()) {
            progress.error = "No peers found"
            raf.close()
            return
        }

        // Connect to peers and download in parallel
        val threads = peers.take(maxPeers).map { peer ->
            Thread {
                try {
                    val conn = PeerConnection(peer, meta, TrackerClient.getPeerId())
                    conn.connect()
                    progress.peersConnected.incrementAndGet()

                    while (!progress.cancelled.get()) {
                        while (progress.paused.get() && !progress.cancelled.get()) Thread.sleep(500)

                        val pieceIndex = pending.poll() ?: break
                        if (completed[pieceIndex]) continue
                        if (!conn.hasPiece(pieceIndex)) {
                            pending.add(pieceIndex) // put it back for another peer
                            continue
                        }

                        val data = conn.downloadPiece(pieceIndex)
                        if (data != null) {
                            synchronized(raf) {
                                raf.seek(pieceIndex.toLong() * meta.pieceLength)
                                raf.write(data)
                            }
                            completed[pieceIndex] = true
                            progress.piecesComplete.incrementAndGet()
                            progress.downloadedBytes.addAndGet(data.size.toLong())

                            val elapsed = (System.currentTimeMillis() - startTime) / 1000.0
                            if (elapsed > 0) progress.speed.set((progress.downloadedBytes.get() / elapsed).toLong())
                        } else {
                            pending.add(pieceIndex) // retry with another peer
                        }
                    }

                    progress.peersConnected.decrementAndGet()
                    conn.close()
                } catch (_: Exception) {
                    // Peer disconnected, that's normal
                }
            }.also { it.isDaemon = true; it.start() }
        }

        // Wait for all threads
        threads.forEach { it.join() }
        raf.close()

        if (progress.cancelled.get()) {
            progress.done = false
        } else if (completed.all { it }) {
            progress.done = true
        } else if (progress.error == null) {
            progress.error = "Download incomplete: ${progress.piecesComplete.get()}/${meta.pieceCount} pieces"
        }
    }
}
