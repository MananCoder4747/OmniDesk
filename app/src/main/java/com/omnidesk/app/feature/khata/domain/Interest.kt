package com.omnidesk.app.feature.khata.domain

import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.pow

data class InterestResult(
    val principalMinor: Long,
    val interestMinor: Long,
    val totalMinor: Long,
    val days: Long,
    val ratePercent: Double,
)

/** Simple interest from the entry date until [today], at a given annual percentage. */
fun simpleInterest(principalMinor: Long, startDate: LocalDate, today: LocalDate, annualRate: Double): InterestResult {
    val days = ChronoUnit.DAYS.between(startDate, today).coerceAtLeast(0)
    val principal = BigDecimal.valueOf(principalMinor)
    val interest = principal.multiply(BigDecimal.valueOf(annualRate))
        .multiply(BigDecimal.valueOf(days))
        .divide(BigDecimal.valueOf(365 * 100), MathContext(12))
        .setScale(0, RoundingMode.HALF_UP)
    return InterestResult(
        principalMinor = principalMinor,
        interestMinor = interest.toLong(),
        totalMinor = principalMinor + interest.toLong(),
        days = days,
        ratePercent = annualRate,
    )
}

fun compoundInterest(principalMinor: Long, startDate: LocalDate, today: LocalDate, annualRate: Double, timesPerYear: Int = 12): InterestResult {
    val days = ChronoUnit.DAYS.between(startDate, today).coerceAtLeast(0)
    val years = days.toDouble() / 365
    val principal = BigDecimal.valueOf(principalMinor)
    val rate = BigDecimal.valueOf(annualRate).divide(BigDecimal.valueOf(100), MathContext(12))
    val n = BigDecimal.valueOf(timesPerYear.toLong())
    // A = P * (1 + r/n)^(n*t)
    val base = BigDecimal.ONE.add(rate.divide(n, MathContext(12)))
    val exponent = n.multiply(BigDecimal.valueOf(years))
    val amount = principal.multiply(base.toDouble().pow(exponent.toDouble()).toBigDecimal())
        .setScale(0, RoundingMode.HALF_UP)
    val interest = amount.subtract(principal)
    return InterestResult(
        principalMinor = principalMinor,
        interestMinor = interest.toLong(),
        totalMinor = principalMinor + interest.toLong(),
        days = days,
        ratePercent = annualRate,
    )
}
