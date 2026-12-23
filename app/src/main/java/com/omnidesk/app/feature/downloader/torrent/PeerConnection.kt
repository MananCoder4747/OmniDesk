package com.omnidesk.app.feature.downloader.torrent

import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.security.MessageDigest

private const val BLOCK_SIZE = 16384 // 16 KB — standard BitTorrent block size

class PeerConnection(
    private val peer: Peer,
    private val meta: TorrentMeta,
    private val peerId: ByteArray,
) : AutoCloseable {
    private var socket: Socket? = null
    private var input: DataInputStream? = null
    private var output: DataOutputStream? = null
    private var peerBitfield: BooleanArray = BooleanArray(meta.pieceCount)
    var connected = false
        private set

    fun connect(timeoutMs: Int = 8000) {
        val s = Socket()
        s.connect(InetSocketAddress(peer.ip, peer.port), timeoutMs)
        s.soTimeout = 15_000
        socket = s
        input = DataInputStream(s.getInputStream())
        output = DataOutputStream(s.getOutputStream())

        // Handshake: <pstrlen><pstr><reserved><info_hash><peer_id>
        val pstr = "BitTorrent protocol".toByteArray()
        val handshake = ByteArray(68)
        handshake[0] = 19
        System.arraycopy(pstr, 0, handshake, 1, 19)
        // reserved bytes 20-27 are zero
        System.arraycopy(meta.infoHash, 0, handshake, 28, 20)
        System.arraycopy(peerId, 0, handshake, 48, 20)
        output!!.write(handshake)
        output!!.flush()

        // Read peer handshake
        val response = ByteArray(68)
        input!!.readFully(response)
        // Verify info hash matches
        val theirHash = response.copyOfRange(28, 48)
        if (!theirHash.contentEquals(meta.infoHash)) {
            close()
            throw RuntimeException("Info hash mismatch")
        }
        connected = true

        // Send interested
        sendMessage(2, ByteArray(0)) // interested

        // Read messages until we get unchoke or bitfield
        repeat(20) {
            val msg = readMessage() ?: return@repeat
            when (msg.first) {
                1 -> {} // unchoke — good
                5 -> { // bitfield
                    for (i in peerBitfield.indices) {
                        val byteIndex = i / 8
                        val bitIndex = 7 - (i % 8)
                        if (byteIndex < msg.second.size) {
                            peerBitfield[i] = (msg.second[byteIndex].toInt() and (1 shl bitIndex)) != 0
                        }
                    }
                }
                4 -> { // have
                    if (msg.second.size >= 4) {
                        val pieceIndex = ((msg.second[0].toInt() and 0xFF) shl 24) or
                            ((msg.second[1].toInt() and 0xFF) shl 16) or
                            ((msg.second[2].toInt() and 0xFF) shl 8) or
                            (msg.second[3].toInt() and 0xFF)
                        if (pieceIndex in peerBitfield.indices) peerBitfield[pieceIndex] = true
                    }
                }
            }
            if (msg.first == 1) return // unchoked
        }
    }

    fun hasPiece(index: Int): Boolean = index in peerBitfield.indices && peerBitfield[index]

    /** Downloads a single piece and verifies its SHA-1 hash. Returns null if verification fails. */
    fun downloadPiece(pieceIndex: Int): ByteArray? {
        val pieceLength = if (pieceIndex == meta.pieceCount - 1) {
            (meta.totalLength - pieceIndex.toLong() * meta.pieceLength).toInt()
        } else {
            meta.pieceLength
        }

        val data = ByteArray(pieceLength)
        var offset = 0

        while (offset < pieceLength) {
            val blockSize = minOf(BLOCK_SIZE, pieceLength - offset)

            // Send request: <index><begin><length>
            val request = ByteArray(12)
            putInt(request, 0, pieceIndex)
            putInt(request, 4, offset)
            putInt(request, 8, blockSize)
            sendMessage(6, request) // request

            // Read piece message (id = 7)
            var received = false
            repeat(10) {
                val msg = readMessage() ?: return@repeat
                if (msg.first == 7 && msg.second.size >= 8) {
                    val idx = getInt(msg.second, 0)
                    val begin = getInt(msg.second, 4)
                    if (idx == pieceIndex && begin == offset) {
                        System.arraycopy(msg.second, 8, data, begin, msg.second.size - 8)
                        offset += msg.second.size - 8
                        received = true
                    }
                } else if (msg.first == 0) {
                    // Choked — re-send interested and wait
                    sendMessage(2, ByteArray(0))
                }
                if (received) return@repeat
            }
            if (!received) return null
        }

        // Verify SHA-1
        val hash = MessageDigest.getInstance("SHA-1").digest(data)
        return if (hash.contentEquals(meta.pieces[pieceIndex])) data else null
    }

    private fun sendMessage(id: Int, payload: ByteArray) {
        val out = output ?: return
        val length = 1 + payload.size
        out.writeInt(length)
        out.writeByte(id)
        out.write(payload)
        out.flush()
    }

    private fun readMessage(): Pair<Int, ByteArray>? {
        val inp = input ?: return null
        val length = inp.readInt()
        if (length == 0) return null // keep-alive
        val id = inp.readByte().toInt() and 0xFF
        val payload = if (length > 1) {
            val buf = ByteArray(length - 1)
            inp.readFully(buf)
            buf
        } else ByteArray(0)
        return id to payload
    }

    private fun putInt(arr: ByteArray, offset: Int, value: Int) {
        arr[offset] = (value shr 24).toByte()
        arr[offset + 1] = (value shr 16).toByte()
        arr[offset + 2] = (value shr 8).toByte()
        arr[offset + 3] = value.toByte()
    }

    private fun getInt(arr: ByteArray, offset: Int): Int =
        ((arr[offset].toInt() and 0xFF) shl 24) or
            ((arr[offset + 1].toInt() and 0xFF) shl 16) or
            ((arr[offset + 2].toInt() and 0xFF) shl 8) or
            (arr[offset + 3].toInt() and 0xFF)

    override fun close() {
        connected = false
        runCatching { socket?.close() }
        socket = null
        input = null
        output = null
    }
}
