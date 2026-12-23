package com.omnidesk.app.feature.downloader.torrent

import java.io.ByteArrayInputStream
import java.io.InputStream
import java.nio.charset.Charset

sealed interface BValue {
    fun encode(): ByteArray
}

data class BString(val bytes: ByteArray) : BValue {
    val text: String get() = bytes.toString(Charsets.UTF_8)
    override fun encode(): ByteArray = "${bytes.size}:".toByteArray() + bytes
    override fun equals(other: Any?) = other is BString && bytes.contentEquals(other.bytes)
    override fun hashCode() = bytes.contentHashCode()
}

data class BInt(val value: Long) : BValue {
    override fun encode(): ByteArray = "i${value}e".toByteArray()
}

data class BList(val items: List<BValue>) : BValue {
    override fun encode(): ByteArray = byteArrayOf('l'.code.toByte()) + items.flatMap { it.encode().toList() }.toByteArray() + byteArrayOf('e'.code.toByte())
}

data class BDict(val map: LinkedHashMap<String, BValue>) : BValue {
    operator fun get(key: String): BValue? = map[key]
    fun string(key: String): String? = (map[key] as? BString)?.text
    fun int(key: String): Long? = (map[key] as? BInt)?.value
    fun bytes(key: String): ByteArray? = (map[key] as? BString)?.bytes
    fun list(key: String): List<BValue>? = (map[key] as? BList)?.items
    fun dict(key: String): BDict? = map[key] as? BDict
    override fun encode(): ByteArray {
        val out = mutableListOf<Byte>()
        out.add('d'.code.toByte())
        map.entries.sortedBy { it.key }.forEach { (k, v) ->
            out.addAll(BString(k.toByteArray()).encode().toList())
            out.addAll(v.encode().toList())
        }
        out.add('e'.code.toByte())
        return out.toByteArray()
    }
}

object Bencode {
    fun decode(data: ByteArray): BValue = decode(ByteArrayInputStream(data))

    fun decode(input: InputStream): BValue {
        val c = input.read()
        return when {
            c == 'i'.code -> {
                val sb = StringBuilder()
                while (true) { val b = input.read(); if (b == 'e'.code) break; sb.append(b.toChar()) }
                BInt(sb.toString().toLong())
            }
            c == 'l'.code -> {
                val list = mutableListOf<BValue>()
                while (true) {
                    input.mark(1)
                    if (input.read() == 'e'.code) break
                    input.reset()
                    list.add(decode(input))
                }
                BList(list)
            }
            c == 'd'.code -> {
                val map = LinkedHashMap<String, BValue>()
                while (true) {
                    input.mark(1)
                    if (input.read() == 'e'.code) break
                    input.reset()
                    val key = (decode(input) as BString).text
                    map[key] = decode(input)
                }
                BDict(map)
            }
            c.toChar().isDigit() -> {
                val sb = StringBuilder().append(c.toChar())
                while (true) { val b = input.read(); if (b == ':'.code) break; sb.append(b.toChar()) }
                val len = sb.toString().toInt()
                val bytes = ByteArray(len)
                var read = 0
                while (read < len) read += input.read(bytes, read, len - read)
                BString(bytes)
            }
            else -> throw IllegalArgumentException("Invalid bencode at byte $c")
        }
    }
}
