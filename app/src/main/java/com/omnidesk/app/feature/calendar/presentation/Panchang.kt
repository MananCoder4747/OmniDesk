package com.omnidesk.app.feature.calendar.presentation

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

// ============================================================
// TITHI — Vad (Krishna Paksha), Sud (Shukla Paksha), Amaas, Poonam
// ============================================================

data class TithiInfo(
    val tithi: Int,          // 1–30 (1–15 = Sud, 16–30 = Vad)
    val pakshaGujarati: String,
    val pakshaEnglish: String,
    val tithiName: String,
    val tithiGujarati: String,
    val isAmavasya: Boolean, // New moon
    val isPurnima: Boolean,  // Full moon
)

private val TITHI_NAMES_GUJARATI = listOf(
    "પડવો", "બીજ", "ત્રીજ", "ચોથ", "પાંચમ",
    "છઠ", "સાતમ", "આઠમ", "નોમ", "દશમ",
    "અગિયારસ", "બારસ", "તેરસ", "ચૌદશ", "પૂનમ / અમાસ",
)

private val TITHI_NAMES_ENGLISH = listOf(
    "Pratipada", "Dwitiya", "Tritiya", "Chaturthi", "Panchami",
    "Shashthi", "Saptami", "Ashtami", "Navami", "Dashami",
    "Ekadashi", "Dwadashi", "Trayodashi", "Chaturdashi", "Purnima/Amavasya",
)

/** Approximate tithi from the Sun-Moon elongation. Good enough for a calendar display. */
fun tithiFor(date: LocalDate): TithiInfo {
    // Julian Day Number
    val y = date.year; val m = date.monthValue; val d = date.dayOfMonth
    val jd = 367.0 * y - floor(7.0 * (y + floor((m + 9.0) / 12.0)) / 4.0) +
        floor(275.0 * m / 9.0) + d + 1721013.5

    // Mean Sun and Moon longitudes (simplified)
    val T = (jd - 2451545.0) / 36525.0
    val sunLong = (280.46646 + 36000.76983 * T) % 360
    val moonLong = (218.3165 + 481267.8813 * T) % 360
    var elongation = ((moonLong - sunLong) % 360 + 360) % 360

    val tithi = (elongation / 12.0).toInt() + 1 // 1–30
    val tithiInPaksha = ((tithi - 1) % 15) // 0–14

    val isSud = tithi in 1..15 // Shukla Paksha (waxing)
    val isPurnima = tithi == 15
    val isAmavasya = tithi == 30

    return TithiInfo(
        tithi = tithi,
        pakshaGujarati = if (isSud) "સુદ" else "વદ",
        pakshaEnglish = if (isSud) "Shukla (Sud)" else "Krishna (Vad)",
        tithiName = TITHI_NAMES_ENGLISH[tithiInPaksha],
        tithiGujarati = TITHI_NAMES_GUJARATI[tithiInPaksha],
        isAmavasya = isAmavasya,
        isPurnima = isPurnima,
    )
}

// ============================================================
// CHOGHADIYA — 8 slots day, 8 slots night
// ============================================================

enum class ChoghadiyaType(val gujarati: String, val english: String, val quality: ChoghadiyaQuality) {
    UDVEG("ઉદ્વેગ", "Udveg", ChoghadiyaQuality.BAD),
    CHAR("ચલ", "Char", ChoghadiyaQuality.GOOD),
    LABH("લાભ", "Labh", ChoghadiyaQuality.BEST),
    AMRIT("અમૃત", "Amrit", ChoghadiyaQuality.BEST),
    KAAL("કાળ", "Kaal", ChoghadiyaQuality.BAD),
    SHUBH("શુભ", "Shubh", ChoghadiyaQuality.BEST),
    ROG("રોગ", "Rog", ChoghadiyaQuality.BAD),
}

enum class ChoghadiyaQuality { BEST, GOOD, BAD }

data class ChoghadiyaSlot(
    val type: ChoghadiyaType,
    val start: LocalTime,
    val end: LocalTime,
    val isDay: Boolean,
    val isCurrent: Boolean,
)

// Day Choghadiya sequence by weekday (Sunday=0 to Saturday=6)
// Row = slot 1–8, Column = day of week
private val DAY_TABLE = arrayOf(
    // Sun    Mon     Tue     Wed     Thu     Fri     Sat
    intArrayOf(0, 3, 6, 2, 5, 1, 4), // slot 1
    intArrayOf(1, 4, 0, 3, 6, 2, 5), // slot 2
    intArrayOf(2, 5, 1, 4, 0, 3, 6), // slot 3
    intArrayOf(3, 6, 2, 5, 1, 4, 0), // slot 4
    intArrayOf(4, 0, 3, 6, 2, 5, 1), // slot 5
    intArrayOf(5, 1, 4, 0, 3, 6, 2), // slot 6
    intArrayOf(6, 2, 5, 1, 4, 0, 3), // slot 7
    intArrayOf(0, 3, 6, 2, 5, 1, 4), // slot 8
)

private val NIGHT_TABLE = arrayOf(
    intArrayOf(6, 2, 5, 1, 4, 0, 3), // slot 1
    intArrayOf(0, 3, 6, 2, 5, 1, 4), // slot 2
    intArrayOf(1, 4, 0, 3, 6, 2, 5), // slot 3
    intArrayOf(2, 5, 1, 4, 0, 3, 6), // slot 4
    intArrayOf(3, 6, 2, 5, 1, 4, 0), // slot 5
    intArrayOf(4, 0, 3, 6, 2, 5, 1), // slot 6
    intArrayOf(5, 1, 4, 0, 3, 6, 2), // slot 7
    intArrayOf(6, 2, 5, 1, 4, 0, 3), // slot 8
)

private val TYPES = ChoghadiyaType.entries.toTypedArray()

/** Approximate sunrise and sunset for a given date and location. */
fun sunTimes(date: LocalDate, latitude: Double = 23.0, longitude: Double = 72.6): Pair<LocalTime, LocalTime> {
    // Ahmedabad defaults. Simplified equation of time.
    val dayOfYear = date.dayOfYear
    val declination = -23.44 * cos(2 * PI * (dayOfYear + 10) / 365.0)
    val decRad = Math.toRadians(declination)
    val latRad = Math.toRadians(latitude)

    val cosHourAngle = (-sin(Math.toRadians(-0.83)) - sin(latRad) * sin(decRad)) / (cos(latRad) * cos(decRad))
    val hourAngle = if (abs(cosHourAngle) > 1) 90.0 else Math.toDegrees(kotlin.math.acos(cosHourAngle))

    val solarNoon = 12.0 - longitude / 15.0 + 5.5 // IST offset
    val eot = -7.655 * sin(2 * PI * dayOfYear / 365.0) + 9.873 * sin(4 * PI * dayOfYear / 365.0 + 3.588)
    val noonCorrected = solarNoon - eot / 60.0

    val sunriseHours = noonCorrected - hourAngle / 15.0
    val sunsetHours = noonCorrected + hourAngle / 15.0

    fun toTime(h: Double): LocalTime {
        val hours = h.toInt().coerceIn(0, 23)
        val minutes = ((h - hours) * 60).toInt().coerceIn(0, 59)
        return LocalTime.of(hours, minutes)
    }
    return toTime(sunriseHours) to toTime(sunsetHours)
}

fun choghadiyaFor(date: LocalDate, now: LocalTime? = null, latitude: Double = 23.0, longitude: Double = 72.6): List<ChoghadiyaSlot> {
    val (sunrise, sunset) = sunTimes(date, latitude, longitude)
    val nextSunrise = sunTimes(date.plusDays(1), latitude, longitude).first

    val dayOfWeek = when (date.dayOfWeek) {
        DayOfWeek.SUNDAY -> 0; DayOfWeek.MONDAY -> 1; DayOfWeek.TUESDAY -> 2
        DayOfWeek.WEDNESDAY -> 3; DayOfWeek.THURSDAY -> 4; DayOfWeek.FRIDAY -> 5
        DayOfWeek.SATURDAY -> 6; else -> 0
    }

    val dayMinutes = (sunset.toSecondOfDay() - sunrise.toSecondOfDay()) / 60.0
    val daySlotMinutes = dayMinutes / 8.0
    val nightMinutes = (24 * 60 - sunset.toSecondOfDay() / 60.0) + (sunrise.toSecondOfDay() / 60.0 + /* next day roughly same */ 0)
    // More precise: from sunset to next sunrise
    val nightTotalSec = (24 * 3600 - sunset.toSecondOfDay() + nextSunrise.toSecondOfDay()).toDouble()
    val nightSlotMinutes = nightTotalSec / 60.0 / 8.0

    val slots = mutableListOf<ChoghadiyaSlot>()

    // Day slots
    for (i in 0 until 8) {
        val startSec = sunrise.toSecondOfDay() + (i * daySlotMinutes * 60).toInt()
        val endSec = sunrise.toSecondOfDay() + ((i + 1) * daySlotMinutes * 60).toInt()
        val start = LocalTime.ofSecondOfDay(startSec.toLong().coerceIn(0, 86399))
        val end = LocalTime.ofSecondOfDay(endSec.toLong().coerceIn(0, 86399))
        val type = TYPES[DAY_TABLE[i][dayOfWeek]]
        val isCurrent = now != null && !now.isBefore(start) && now.isBefore(end)
        slots.add(ChoghadiyaSlot(type, start, end, isDay = true, isCurrent = isCurrent))
    }

    // Night slots
    for (i in 0 until 8) {
        val startSec = sunset.toSecondOfDay() + (i * nightSlotMinutes * 60).toInt()
        val endSec = sunset.toSecondOfDay() + ((i + 1) * nightSlotMinutes * 60).toInt()
        val startAdj = if (startSec >= 86400) startSec - 86400 else startSec
        val endAdj = if (endSec >= 86400) endSec - 86400 else endSec
        val start = LocalTime.ofSecondOfDay(startAdj.toLong().coerceIn(0, 86399))
        val end = LocalTime.ofSecondOfDay(endAdj.toLong().coerceIn(0, 86399))
        val type = TYPES[NIGHT_TABLE[i][dayOfWeek]]
        val isCurrent = now != null && (
            (startSec < 86400 && !now.isBefore(start) && now.isBefore(end)) ||
            (startSec >= 86400 && (now.isAfter(LocalTime.MIDNIGHT) || now == LocalTime.MIDNIGHT) && now.isBefore(end))
        )
        slots.add(ChoghadiyaSlot(type, start, end, isDay = false, isCurrent = isCurrent))
    }

    return slots
}
