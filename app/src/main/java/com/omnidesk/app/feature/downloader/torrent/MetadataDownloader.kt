package com.omnidesk.app.feature.downloader.torrent

import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.security.MessageDigest

/**
 * Downloads the torrent metadata (info dict) from peers using BEP-9 (Extension for Peers to Send Metadata Files).
 * This is how magnet links work without a .torrent file.
 */
object MetadataDownloader {
    private const val BT_METADATA_ID = 2 // Our chosen extension message ID for ut_metadata
    private const val BLOCK_SIZE = 16384

    fun download(peers: List<Peer>, infoHash: ByteArray, peerId: ByteArray): TorrentMeta? {
        for (peer in peers.take(20)) {
            try {
                val meta = downloadFromPeer(peer, infoHash, peerId)
                if (meta != null) return meta
            } catch (_: Exception) {
                continue
            }
        }
        return null
    }

    private fun downloadFromPeer(peer: Peer, infoHash: ByteArray, peerId: ByteArray): TorrentMeta? {
        val socket = Socket()
        socket.connect(InetSocketAddress(peer.ip, peer.port), 8000)
        socket.soTimeout = 15_000
        val input = DataInputStream(socket.getInputStream())
        val output = DataOutputStream(socket.getOutputStream())

        try {
            // Extended handshake — set reserved bit 20 (extension protocol)
            val pstr = "BitTorrent protocol".toByteArray()
            val handshake = ByteArray(68)
            handshake[0] = 19
            System.arraycopy(pstr, 0, handshake, 1, 19)
            handshake[25] = 0x10.toByte() // Extension protocol support
            System.arraycopy(infoHash, 0, handshake, 28, 20)
            System.arraycopy(peerId, 0, handshake, 48, 20)
            output.write(handshake)
            output.flush()

            // Read handshake
            val resp = ByteArray(68)
            input.readFully(resp)
            if (!resp.copyOfRange(28, 48).contentEquals(infoHash)) return null
            // Check extension bit
            if ((resp[25].toInt() and 0x10) == 0) return null

            // Send extended handshake (message id 20, extension id 0)
            val extHandshake = BDict(linkedMapOf(
                "m" to BDict(linkedMapOf("ut_metadata" to BInt(BT_METADATA_ID.toLong()))),
            )).encode()
            sendExtended(output, 0, extHandshake)

            // Read messages until we get the extended handshake back
            var peerMetadataId = -1
            var metadataSize = -1

            repeat(30) {
                val msg = readMessage(input) ?: return@repeat
                if (msg.first == 20 && msg.second.isNotEmpty()) {
                    val extId = msg.second[0].toInt() and 0xFF
                    if (extId == 0) {
                        // Extended handshake response
                        val dict = Bencode.decode(msg.second.copyOfRange(1, msg.second.size)) as? BDict
                        peerMetadataId = dict?.dict("m")?.int("ut_metadata")?.toInt() ?: -1
                        metadataSize = dict?.int("metadata_size")?.toInt() ?: -1
                    }
                }
                if (peerMetadataId > 0) return@repeat
            }

            if (peerMetadataId < 0 || metadataSize <= 0) return null

            // Request metadata pieces
            val numPieces = (metadataSize + BLOCK_SIZE - 1) / BLOCK_SIZE
            val metadata = ByteArray(metadataSize)

            for (piece in 0 until numPieces) {
                val request = BDict(linkedMapOf(
                    "msg_type" to BInt(0), // request
                    "piece" to BInt(piece.toLong()),
                )).encode()
                sendExtended(output, peerMetadataId, request)

                // Read response
                var received = false
                repeat(20) {
                    val msg = readMessage(input) ?: return@repeat
                    if (msg.first == 20 && msg.second.isNotEmpty() && (msg.second[0].toInt() and 0xFF) == BT_METADATA_ID) {
                        val payload = msg.second.copyOfRange(1, msg.second.size)
                        // Find the end of the bencoded dict (the 'e' that closes it)
                        val dictEnd = findDictEnd(payload)
                        if (dictEnd > 0) {
                            val dict = Bencode.decode(payload.copyOf(dictEnd)) as? BDict
                            if (dict?.int("msg_type") == 1L && dict.int("piece") == piece.toLong()) {
                                val data = payload.copyOfRange(dictEnd, payload.size)
                                val offset = piece * BLOCK_SIZE
                                System.arraycopy(data, 0, metadata, offset, minOf(data.size, metadataSize - offset))
                                received = true
                            }
                        }
                    }
                    if (received) return@repeat
                }
                if (!received) return null
            }

            // Verify hash
            val hash = MessageDigest.getInstance("SHA-1").digest(metadata)
            if (!hash.contentEquals(infoHash)) return null

            // Parse the info dict and build a full torrent
            val infoDict = Bencode.decode(metadata) as? BDict ?: return null
            val name = infoDict.string("name") ?: "unknown"
            val pieceLength = infoDict.int("piece length")?.toInt() ?: return null
            val piecesBytes = infoDict.bytes("pieces") ?: return null
            val pieces = (0 until piecesBytes.size / 20).map { i ->
                piecesBytes.copyOfRange(i * 20, i * 20 + 20)
            }

            val files: List<TorrentFile>
            val totalLength: Long
            val singleLength = infoDict.int("length")
            if (singleLength != null) {
                files = listOf(TorrentFile(name, singleLength))
                totalLength = singleLength
            } else {
                val fileList = infoDict.list("files") ?: return null
                files = fileList.map { f ->
                    val fd = f as BDict
                    val path = (fd.list("path") ?: emptyList()).joinToString("/") { (it as BString).text }
                    TorrentFile("$name/$path", fd.int("length") ?: 0)
                }
                totalLength = files.sumOf { it.length }
            }

            return TorrentMeta(name, "", emptyList(), pieceLength, pieces, files, totalLength, infoHash)
        } finally {
            socket.close()
        }
    }

    private fun sendExtended(output: DataOutputStream, extId: Int, payload: ByteArray) {
        output.writeInt(2 + payload.size) // length
        output.writeByte(20) // extended message
        output.writeByte(extId)
        output.write(payload)
        output.flush()
    }

    private fun readMessage(input: DataInputStream): Pair<Int, ByteArray>? {
        val length = input.readInt()
        if (length == 0) return null
        val id = input.readByte().toInt() and 0xFF
        val payload = if (length > 1) {
            val buf = ByteArray(length - 1)
            input.readFully(buf)
            buf
        } else ByteArray(0)
        return id to payload
    }

    private fun findDictEnd(data: ByteArray): Int {
        // Simple scan for the matching 'e' of the opening 'd'
        var depth = 0
        var i = 0
        while (i < data.size) {
            when (data[i].toInt().toChar()) {
                'd', 'l' -> { depth++; i++ }
                'e' -> { depth--; i++; if (depth == 0) return i }
                'i' -> { i++; while (i < data.size && data[i].toInt().toChar() != 'e') i++; i++ }
                in '0'..'9' -> {
                    val start = i
                    while (i < data.size && data[i].toInt().toChar().isDigit()) i++
                    if (i < data.size && data[i].toInt().toChar() == ':') {
                        val len = String(data, start, i - start).toInt()
                        i += 1 + len
                    }
                }
                else -> i++
            }
        }
        return -1
    }
}
