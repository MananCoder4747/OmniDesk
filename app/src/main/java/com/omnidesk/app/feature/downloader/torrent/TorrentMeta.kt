package com.omnidesk.app.feature.downloader.torrent

import java.security.MessageDigest

data class TorrentFile(val path: String, val length: Long)

data class TorrentMeta(
    val name: String,
    val announce: String,
    val announceList: List<String>,
    val pieceLength: Int,
    val pieces: List<ByteArray>, // SHA-1 hashes, 20 bytes each
    val files: List<TorrentFile>,
    val totalLength: Long,
    val infoHash: ByteArray, // 20-byte SHA-1 of the bencoded info dict
) {
    val pieceCount: Int get() = pieces.size

    companion object {
        fun parse(data: ByteArray): TorrentMeta {
            val root = Bencode.decode(data) as BDict
            val info = root.dict("info") ?: throw IllegalArgumentException("No info dict")

            // Compute info_hash
            val infoHash = MessageDigest.getInstance("SHA-1").digest(info.encode())

            val name = info.string("name") ?: "unknown"
            val pieceLength = info.int("piece length")?.toInt() ?: throw IllegalArgumentException("No piece length")
            val piecesBytes = info.bytes("pieces") ?: throw IllegalArgumentException("No pieces")
            val pieces = (0 until piecesBytes.size / 20).map { i ->
                piecesBytes.copyOfRange(i * 20, i * 20 + 20)
            }

            val files: List<TorrentFile>
            val totalLength: Long

            val singleLength = info.int("length")
            if (singleLength != null) {
                files = listOf(TorrentFile(name, singleLength))
                totalLength = singleLength
            } else {
                val fileList = info.list("files") ?: throw IllegalArgumentException("No files")
                files = fileList.map { f ->
                    val fd = f as BDict
                    val path = (fd.list("path") ?: emptyList()).joinToString("/") { (it as BString).text }
                    val length = fd.int("length") ?: 0
                    TorrentFile("$name/$path", length)
                }
                totalLength = files.sumOf { it.length }
            }

            val announce = root.string("announce") ?: ""
            val announceList = mutableListOf<String>()
            if (announce.isNotBlank()) announceList.add(announce)
            root.list("announce-list")?.forEach { tier ->
                (tier as? BList)?.items?.forEach { url ->
                    val s = (url as? BString)?.text
                    if (s != null && s.startsWith("http") && s !in announceList) announceList.add(s)
                }
            }

            return TorrentMeta(name, announce, announceList, pieceLength, pieces, files, totalLength, infoHash)
        }
    }
}
