package com.omnidesk.app.feature.office.domain

import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.sqrt

private class FormulaError(val code: String) : RuntimeException(code)

/** Evaluates cells on demand: + - * / ^, brackets, references, functions and string formulas. */
class Evaluator(private val sheet: Sheet) {
    private val cache = HashMap<CellRef, Double>()
    private val visiting = HashSet<CellRef>()

    fun display(ref: CellRef): String {
        val raw = sheet.cells[ref] ?: return ""
        if (!raw.startsWith("=")) return raw
        return try {
            // Keep whitespace inside quoted strings: strip only outside quotes.
            val expr = uppercaseOutsideQuotes(raw.drop(1))
            textFunction(expr) ?: format(number(ref))
        } catch (e: FormulaError) {
            e.code
        }
    }

    /** Strips whitespace and uppercases letters outside of quoted strings. */
    private fun uppercaseOutsideQuotes(s: String): String {
        val sb = StringBuilder()
        var inQuote = false
        for (c in s) {
            if (c == '"') { inQuote = !inQuote; sb.append(c) }
            else if (c.isWhitespace() && !inQuote) continue
            else sb.append(if (inQuote) c else c.uppercaseChar())
        }
        return sb.toString()
    }

    private fun cellText(ref: CellRef): String = display(ref)

    private fun textFunction(expr: String): String? {
        fun extractArg(name: String): String? {
            if (!expr.startsWith("$name(") || !expr.endsWith(")")) return null
            val inner = expr.drop(name.length + 1).dropLast(1)
            val ref = CellRef.parse(inner)
            return if (ref != null) cellText(ref) else inner.removeSurrounding("\"")
        }
        fun extractArgs(name: String): List<String>? {
            if (!expr.startsWith("$name(") || !expr.endsWith(")")) return null
            return expr.drop(name.length + 1).dropLast(1).split(',').map { part ->
                val r = CellRef.parse(part.trim())
                if (r != null) cellText(r) else part.trim().removeSurrounding("\"")
            }
        }
        return when {
            expr.startsWith("UPPER(") -> extractArg("UPPER")?.uppercase()
            expr.startsWith("LOWER(") -> extractArg("LOWER")?.lowercase()
            expr.startsWith("TRIM(") -> extractArg("TRIM")?.trim()
            expr.startsWith("LEN(") -> extractArg("LEN")?.length?.toString()
            expr.startsWith("CONCATENATE(") -> extractArgs("CONCATENATE")?.joinToString("")
            expr.startsWith("CONCAT(") -> extractArgs("CONCAT")?.joinToString("")
            expr.startsWith("LEFT(") -> {
                val a = extractArgs("LEFT") ?: return null
                a[0].take(a.getOrNull(1)?.toIntOrNull() ?: 1)
            }
            expr.startsWith("RIGHT(") -> {
                val a = extractArgs("RIGHT") ?: return null
                a[0].takeLast(a.getOrNull(1)?.toIntOrNull() ?: 1)
            }
            expr.startsWith("MID(") -> {
                val a = extractArgs("MID") ?: return null
                val start = (a.getOrNull(1)?.toIntOrNull() ?: 1) - 1
                val len = a.getOrNull(2)?.toIntOrNull() ?: 1
                a[0].drop(start.coerceAtLeast(0)).take(len)
            }
            expr.startsWith("IF(") -> {
                val inner = expr.drop(3).dropLast(1)
                val parts = mutableListOf<String>()
                var depth = 0; var last = 0
                for (i in inner.indices) {
                    val c = inner[i]
                    if (c == '(') depth++ else if (c == ')') depth--
                    if (c == ',' && depth == 0) { parts += inner.substring(last, i); last = i + 1 }
                }
                parts += inner.substring(last)
                if (parts.size != 3) return "#ERROR!"
                val condition = try {
                    Parser(parts[0]).parse()
                } catch (_: FormulaError) {
                    return "#ERROR!"
                }
                val branch = if (condition != 0.0) parts[1].trim() else parts[2].trim()
                CellRef.parse(branch)?.let { return cellText(it) }
                branch.removeSurrounding("\"")
            }
            else -> null
        }
    }

    private fun numberOrNull(ref: CellRef): Double? {
        val raw = sheet.cells[ref] ?: return null
        return if (raw.startsWith("=")) number(ref) else raw.trim().toDoubleOrNull()?.takeIf { it.isFinite() }
    }

    private fun number(ref: CellRef): Double {
        cache[ref]?.let { return it }
        val raw = sheet.cells[ref] ?: return 0.0
        if (!raw.startsWith("=")) return raw.trim().toDoubleOrNull() ?: throw FormulaError("#VALUE!")
        if (!visiting.add(ref) || visiting.size > 200) throw FormulaError("#CYCLE!")
        try {
            val result = Parser(raw.drop(1).filterNot { it.isWhitespace() }.uppercase()).parse()
            if (!result.isFinite()) throw FormulaError("#NUM!")
            cache[ref] = result
            return result
        } finally {
            visiting.remove(ref)
        }
    }

    private inner class Parser(private val s: String) {
        private var i = 0
        private var depth = 0

        fun parse(): Double {
            val value = expression()
            if (i != s.length) throw FormulaError("#ERROR!")
            return value
        }

        private fun eat(c: Char): Boolean = if (i < s.length && s[i] == c) { i++; true } else false

        private fun expression(): Double {
            var value = term()
            while (true) value = when {
                eat('+') -> value + term()
                eat('-') -> value - term()
                else -> return value
            }
        }

        private fun term(): Double {
            var value = power()
            while (true) value = when {
                eat('*') -> value * power()
                eat('/') -> {
                    val divisor = power()
                    if (divisor == 0.0) throw FormulaError("#DIV/0!")
                    value / divisor
                }
                else -> return value
            }
        }

        private fun power(): Double {
            var value = unary()
            while (eat('^')) value = value.pow(unary())
            return value
        }

        private fun unary(): Double {
            if (++depth > 100) throw FormulaError("#ERROR!")
            val value = when {
                eat('-') -> -unary()
                eat('+') -> unary()
                else -> primary()
            }
            depth--
            return value
        }

        private fun primary(): Double {
            if (eat('(')) {
                val value = expression()
                if (!eat(')')) throw FormulaError("#ERROR!")
                return value
            }
            val start = i
            if (i < s.length && s[i] in 'A'..'Z') {
                while (i < s.length && s[i] in 'A'..'Z') i++
                if (eat('(')) return function(s.substring(start, i - 1))
                while (i < s.length && s[i].isDigit()) i++
                return number(CellRef.parse(s.substring(start, i)) ?: throw FormulaError("#REF!"))
            }
            while (i < s.length && (s[i].isDigit() || s[i] == '.')) i++
            return s.substring(start, i).toDoubleOrNull() ?: throw FormulaError("#ERROR!")
        }

        private fun function(name: String): Double {
            // Zero-argument functions
            if (name == "PI") {
                if (!eat(')')) throw FormulaError("#ERROR!")
                return kotlin.math.PI
            }
            val values = mutableListOf<Double>()
            do {
                val range = Regex("([A-Z][0-9]+):([A-Z][0-9]+)").matchAt(s, i)
                if (range != null) {
                    val a = CellRef.parse(range.groupValues[1]) ?: throw FormulaError("#REF!")
                    val b = CellRef.parse(range.groupValues[2]) ?: throw FormulaError("#REF!")
                    for (row in minOf(a.row, b.row)..maxOf(a.row, b.row)) {
                        for (col in minOf(a.col, b.col)..maxOf(a.col, b.col)) {
                            numberOrNull(CellRef(row, col))?.let(values::add)
                        }
                    }
                    i = range.range.last + 1
                } else {
                    values += expression()
                }
            } while (eat(','))
            if (!eat(')')) throw FormulaError("#ERROR!")
            return when (name) {
                "SUM" -> values.sum()
                "AVERAGE" -> if (values.isEmpty()) throw FormulaError("#DIV/0!") else values.average()
                "MIN" -> values.minOrNull() ?: 0.0
                "MAX" -> values.maxOrNull() ?: 0.0
                "COUNT" -> values.size.toDouble()
                "ABS" -> abs(values.singleOrNull() ?: throw FormulaError("#VALUE!"))
                "ROUND" -> {
                    if (values.size != 2) throw FormulaError("#VALUE!")
                    BigDecimal(values[0]).setScale(values[1].toInt(), RoundingMode.HALF_UP).toDouble()
                }
                "INT" -> floor(values.singleOrNull() ?: throw FormulaError("#VALUE!"))
                "SQRT" -> {
                    val v = values.singleOrNull() ?: throw FormulaError("#VALUE!")
                    if (v < 0) throw FormulaError("#NUM!") else sqrt(v)
                }
                "MOD" -> {
                    if (values.size != 2 || values[1] == 0.0) throw FormulaError("#DIV/0!")
                    values[0] % values[1]
                }
                "POWER" -> {
                    if (values.size != 2) throw FormulaError("#VALUE!")
                    values[0].pow(values[1])
                }
                else -> throw FormulaError("#NAME?")
            }
        }
    }

    private fun format(value: Double): String =
        BigDecimal(value).round(MathContext(12)).stripTrailingZeros().toPlainString()
}
