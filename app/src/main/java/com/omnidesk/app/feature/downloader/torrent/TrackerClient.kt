package com.omnidesk.app.feature.downloader.torrent

import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.ByteBuffer

data class Peer(val ip: String, val port: Int)

object TrackerClient {
    private val peerId = "-OD0001-${(1..12).map { (('0'..'9') + ('a'..'z')).random() }.joinToString("")}".toByteArray()

    fun getPeerId(): ByteArray = peerId

    fun announce(meta: TorrentMeta, downloaded: Long, port: Int = 6881): List<Peer> {
        for (trackerUrl in meta.announceList) {
            try {
                return announceOne(trackerUrl, meta, downloaded, port)
            } catch (_: Exception) {
                continue
            }
        }
        return emptyList()
    }

    private fun announceOne(trackerUrl: String, meta: TorrentMeta, downloaded: Long, port: Int): List<Peer> {
        val hash = meta.infoHash.joinToString("") { "%${"%02x".format(it)}" }
        val pid = URLEncoder.encode(String(peerId, Charsets.ISO_8859_1), "ISO-8859-1")
        val left = (meta.totalLength - downloaded).coerceAtLeast(0)

        val sep = if ('?' in trackerUrl) '&' else '?'
        val url = "${trackerUrl}${sep}info_hash=$hash&peer_id=$pid&port=$port&uploaded=0&downloaded=$downloaded&left=$left&compact=1&event=started&numwant=80"

        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 10_000
        conn.readTimeout = 10_000
        conn.connect()

        val response = conn.inputStream.readBytes()
        conn.disconnect()

        val dict = Bencode.decode(response) as BDict
        val failure = dict.string("failure reason")
        if (failure != null) throw RuntimeException(failure)

        val peersValue = dict["peers"]
        val peers = mutableListOf<Peer>()

        when (peersValue) {
            is BString -> {
                // Compact format: 6 bytes per peer (4 IP + 2 port)
                val bytes = peersValue.bytes
                for (i in bytes.indices step 6) {
                    if (i + 5 >= bytes.size) break
                    val ip = "${bytes[i].toInt() and 0xFF}.${bytes[i+1].toInt() and 0xFF}.${bytes[i+2].toInt() and 0xFF}.${bytes[i+3].toInt() and 0xFF}"
                    val p = ((bytes[i+4].toInt() and 0xFF) shl 8) or (bytes[i+5].toInt() and 0xFF)
                    if (p > 0) peers.add(Peer(ip, p))
                }
            }
            is BList -> {
                peersValue.items.forEach { item ->
                    val pd = item as? BDict ?: return@forEach
                    val ip = pd.string("ip") ?: return@forEach
                    val p = pd.int("port")?.toInt() ?: return@forEach
                    peers.add(Peer(ip, p))
                }
            }
            else -> {}
        }
        return peers
    }
}
