package com.omnidesk.app.feature.compress.domain

class Encoded(val bytes: ByteArray, val width: Int, val height: Int, val quality: Int)

/**
 * Finds the best quality JPEG no larger than [maxBytes]. Quality is lowered first; pixels are
 * only reduced if the size was not fixed by the user. Returns null if it cannot fit.
 */
fun fitToSize(
    width: Int,
    height: Int,
    maxBytes: Int,
    fixedSize: Boolean,
    encode: (width: Int, height: Int, quality: Int) -> ByteArray,
): Encoded? {
    var w = width
    var h = height
    val floor = if (fixedSize) 5 else 40
    while (true) {
        var low = floor
        var high = 100
        var best: Encoded? = null
        while (low <= high) {
            val quality = (low + high) / 2
            val bytes = encode(w, h, quality)
            if (bytes.size <= maxBytes) {
                best = Encoded(bytes, w, h, quality)
                low = quality + 1
            } else {
                high = quality - 1
            }
        }
        if (best != null) return best
        if (fixedSize || minOf(w, h) <= 32) return null
        w = (w * 0.85).toInt()
        h = (h * 0.85).toInt()
    }
}

/** Grows a JPEG to at least [minBytes] with comment blocks, which do not change the picture. */
fun padJpeg(jpeg: ByteArray, minBytes: Int): ByteArray {
    if (jpeg.size >= minBytes || jpeg.size < 2) return jpeg
    val out = java.io.ByteArrayOutputStream()
    out.write(jpeg, 0, 2)
    var missing = minBytes - jpeg.size
    while (missing > 0) {
        val data = minOf(maxOf(missing - 4, 0), 65_533)
        val length = data + 2
        out.write(0xFF); out.write(0xFE); out.write(length shr 8); out.write(length and 0xFF)
        out.write(ByteArray(data))
        missing -= data + 4
    }
    out.write(jpeg, 2, jpeg.size - 2)
    return out.toByteArray()
}

/** Writes the print resolution into the JPEG header, for portals that check DPI. */
fun setJpegDpi(jpeg: ByteArray, dpi: Int): ByteArray {
    val isJfif = jpeg.size > 18 && jpeg[2] == 0xFF.toByte() && jpeg[3] == 0xE0.toByte() &&
        String(jpeg, 6, 4, Charsets.US_ASCII) == "JFIF"
    if (!isJfif) return jpeg
    return jpeg.copyOf().also {
        it[13] = 1
        it[14] = (dpi shr 8).toByte(); it[15] = dpi.toByte()
        it[16] = (dpi shr 8).toByte(); it[17] = dpi.toByte()
    }
}
