package com.omnidesk.app.core.money

import java.math.BigDecimal
import java.text.NumberFormat
import java.util.Locale

private val MAX_AMOUNT = BigDecimal("999999999.99")

/** Turns typed text into minor units. Returns null unless it is a positive amount with at most 2 decimals. */
fun parseMoney(
    text: String,
    decimalSeparator: Char = '.',
): Long? {
    val cleaned = if (decimalSeparator == ',') {
        text.trim().replace(".", "").replace(',', '.')
    } else {
        text.replace("₹", "").trim().replace(",", "")
    }
    if (!cleaned.matches(Regex("""\d+(\.\d{0,2})?|\.\d{1,2}"""))) return null
    val value = BigDecimal(cleaned)
    if (value.signum() <= 0 || value > MAX_AMOUNT) return null
    return value.movePointRight(2).longValueExact()
}

private val INDIA: Locale = Locale.forLanguageTag("en-IN")

/** Always Indian rupees with lakh and crore grouping, whatever the phone's region. */
fun formatMoney(minor: Long): String =
    NumberFormat.getCurrencyInstance(INDIA).format(BigDecimal.valueOf(minor, 2))

/** Plain form used to pre-fill a text field. */
fun toInputText(
    minor: Long,
    decimalSeparator: Char = '.',
): String = BigDecimal.valueOf(minor, 2).toPlainString().replace('.', decimalSeparator)
