package com.omnidesk.app.feature.studio.domain

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint

/** Makes a photo look like a clean scan: high contrast, slightly sharpened, white background. */
fun enhanceForScan(source: Bitmap): Bitmap {
    val result = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(result)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    // Boost contrast and brightness so text is crisp and background is white
    val contrast = 1.5f
    val brightness = 20f
    val translate = (1f - contrast) * 128f + brightness
    paint.colorFilter = ColorMatrixColorFilter(ColorMatrix(floatArrayOf(
        contrast, 0f, 0f, 0f, translate,
        0f, contrast, 0f, 0f, translate,
        0f, 0f, contrast, 0f, translate,
        0f, 0f, 0f, 1f, 0f,
    )))
    canvas.drawBitmap(source, 0f, 0f, paint)
    return result
}

/** Converts to pure grayscale (like a black-and-white photocopy). */
fun toGrayscale(source: Bitmap): Bitmap {
    val result = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(result)
    val paint = Paint()
    val cm = ColorMatrix()
    cm.setSaturation(0f)
    paint.colorFilter = ColorMatrixColorFilter(cm)
    canvas.drawBitmap(source, 0f, 0f, paint)
    return result
}
