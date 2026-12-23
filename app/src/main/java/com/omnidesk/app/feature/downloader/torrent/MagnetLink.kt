package com.omnidesk.app.feature.downloader.torrent

import java.net.URLDecoder

/**
 * Parses magnet:?xt=urn:btih:<hash>&dn=<name>&tr=<tracker>
 */
data class MagnetInfo(
    val infoHash: ByteArray,
    val name: String,
    val trackers: List<String>,
) {
    override fun equals(other: Any?) = other is MagnetInfo && infoHash.contentEquals(other.infoHash)
    override fun hashCode() = infoHash.contentHashCode()
}

fun parseMagnet(uri: String): MagnetInfo? {
    if (!uri.startsWith("magnet:?")) return null
    val params = uri.substringAfter("magnet:?").split('&')

    var hash: ByteArray? = null
    var name = "torrent"
    val trackers = mutableListOf<String>()

    for (param in params) {
        val (key, value) = param.split('=', limit = 2).let {
            if (it.size == 2) it[0] to URLDecoder.decode(it[1], "UTF-8") else continue
        }
        when (key) {
            "xt" -> {
                // urn:btih:<hex or base32>
                val btih = value.substringAfter("urn:btih:", "")
                if (btih.isEmpty()) continue
                hash = when (btih.length) {
                    40 -> btih.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
                    32 -> base32Decode(btih)
                    else -> null
                }
            }
            "dn" -> name = value
            "tr" -> trackers.add(value)
        }
    }

    return hash?.let { MagnetInfo(it, name, trackers) }
}

private fun base32Decode(input: String): ByteArray {
    val alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"
    val upper = input.uppercase()
    val bits = upper.map { alphabet.indexOf(it) }
        .filter { it >= 0 }
        .flatMap { value -> (4 downTo 0).map { bit -> (value shr bit) and 1 } }
    return bits.chunked(8)
        .filter { it.size == 8 }
        .map { byte -> byte.fold(0) { acc, bit -> (acc shl 1) or bit }.toByte() }
        .toByteArray()
}
