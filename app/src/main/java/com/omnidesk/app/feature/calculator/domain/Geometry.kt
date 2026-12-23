package com.omnidesk.app.feature.calculator.domain

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToLong

enum class LengthUnit(val symbol: String, val millimetres: Double) {
    MM("mm", 1.0), CM("cm", 10.0), INCH("in", 25.4), FOOT("ft", 304.8), METRE("m", 1000.0),
}

fun convert(value: Double, from: LengthUnit, to: LengthUnit): Double = value * from.millimetres / to.millimetres

data class Rectangle(val width: Double, val height: Double) {
    val area: Double get() = width * height
    val perimeter: Double get() = 2 * (width + height)
    val diagonal: Double get() = hypot(width, height)
}

/** "16:9" when the sides reduce to small whole numbers, otherwise "1.414:1". */
fun aspectRatio(width: Double, height: Double): String {
    val ratio = width / height
    for (h in 1..50) {
        val w = (ratio * h).roundToLong()
        if (w > 0 && abs(w.toDouble() / h - ratio) < 1e-6) return "$w:$h"
    }
    return "${trimNumber(ratio, 3)}:1"
}

fun pixelsFor(length: Double, unit: LengthUnit, dpi: Double): Long =
    (convert(length, unit, LengthUnit.INCH) * dpi).roundToLong()

fun printLength(pixels: Double, dpi: Double, unit: LengthUnit): Double = convert(pixels / dpi, LengthUnit.INCH, unit)

fun trimNumber(value: Double, decimals: Int = 4): String =
    java.math.BigDecimal.valueOf(value).setScale(decimals, java.math.RoundingMode.HALF_UP)
        .stripTrailingZeros().toPlainString()
