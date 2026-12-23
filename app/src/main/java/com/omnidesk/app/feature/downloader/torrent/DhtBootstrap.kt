package com.omnidesk.app.feature.downloader.torrent

import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetSocketAddress
import java.security.MessageDigest
import kotlin.random.Random

/**
 * Minimal DHT client that finds peers for a given info_hash using the BitTorrent DHT network.
 * Uses the standard bootstrap nodes and the BEP-5 get_peers query.
 */
object DhtBootstrap {
    private val BOOTSTRAP_NODES = listOf(
        "router.bittorrent.com" to 6881,
        "dht.transmissionbt.com" to 6881,
        "router.utorrent.com" to 6881,
        "dht.aelitis.com" to 6881,
    )

    private val nodeId = Random.nextBytes(20)

    fun findPeers(infoHash: ByteArray, timeoutMs: Int = 15_000): List<Peer> {
        val peers = mutableSetOf<Peer>()
        val socket = DatagramSocket()
        socket.soTimeout = 3000

        try {
            val nodesToQuery = mutableListOf<InetSocketAddress>()
            BOOTSTRAP_NODES.forEach { (host, port) ->
                try { nodesToQuery.add(InetSocketAddress(host, port)) } catch (_: Exception) {}
            }

            val deadline = System.currentTimeMillis() + timeoutMs
            val queried = mutableSetOf<String>()

            while (nodesToQuery.isNotEmpty() && System.currentTimeMillis() < deadline && peers.size < 50) {
                val target = nodesToQuery.removeFirst()
                val key = "${target.hostString}:${target.port}"
                if (key in queried) continue
                queried.add(key)

                try {
                    val txId = Random.nextBytes(2)
                    val query = buildGetPeersQuery(txId, nodeId, infoHash)
                    val packet = DatagramPacket(query, query.size, target)
                    socket.send(packet)

                    val buf = ByteArray(4096)
                    val response = DatagramPacket(buf, buf.size)
                    socket.receive(response)

                    val data = buf.copyOf(response.length)
                    val dict = Bencode.decode(data) as? BDict ?: continue
                    val r = dict.dict("r") ?: continue

                    // Extract peers (compact format)
                    r.bytes("values")?.let { /* non-compact not used */ }
                    (r["values"] as? BList)?.items?.forEach { item ->
                        val bytes = (item as? BString)?.bytes ?: return@forEach
                        if (bytes.size == 6) {
                            val ip = "${bytes[0].toInt() and 0xFF}.${bytes[1].toInt() and 0xFF}.${bytes[2].toInt() and 0xFF}.${bytes[3].toInt() and 0xFF}"
                            val port = ((bytes[4].toInt() and 0xFF) shl 8) or (bytes[5].toInt() and 0xFF)
                            if (port > 0) peers.add(Peer(ip, port))
                        }
                    }

                    // Extract closer nodes to query next
                    r.bytes("nodes")?.let { nodesBytes ->
                        for (i in nodesBytes.indices step 26) {
                            if (i + 25 >= nodesBytes.size) break
                            val ip = "${nodesBytes[i+20].toInt() and 0xFF}.${nodesBytes[i+21].toInt() and 0xFF}.${nodesBytes[i+22].toInt() and 0xFF}.${nodesBytes[i+23].toInt() and 0xFF}"
                            val port = ((nodesBytes[i+24].toInt() and 0xFF) shl 8) or (nodesBytes[i+25].toInt() and 0xFF)
                            if (port > 0) nodesToQuery.add(InetSocketAddress(ip, port))
                        }
                    }
                } catch (_: Exception) {
                    continue
                }
            }
        } finally {
            socket.close()
        }

        return peers.toList()
    }

    private fun buildGetPeersQuery(txId: ByteArray, nodeId: ByteArray, infoHash: ByteArray): ByteArray {
        val dict = BDict(linkedMapOf(
            "t" to BString(txId),
            "y" to BString("q".toByteArray()),
            "q" to BString("get_peers".toByteArray()),
            "a" to BDict(linkedMapOf(
                "id" to BString(nodeId),
                "info_hash" to BString(infoHash),
            )),
        ))
        return dict.encode()
    }
}
