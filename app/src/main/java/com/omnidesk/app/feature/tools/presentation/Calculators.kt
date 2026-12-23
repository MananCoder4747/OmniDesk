package com.omnidesk.app.feature.tools.presentation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.omnidesk.app.core.money.formatMoney
import com.omnidesk.app.feature.calculator.presentation.DimensionCalculator
import com.omnidesk.app.ui.components.BackButton
import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import java.time.LocalDate
import java.time.Period

private fun num(text: String): Double? =
    text.replace(',', '.').toDoubleOrNull()?.takeIf { it > 0 && it.isFinite() }

@Composable
private fun Field(value: String, onChange: (String) -> Unit, label: String, modifier: Modifier = Modifier) {
    OutlinedTextField(
        value, onChange, label = { Text(label) }, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        modifier = modifier,
    )
}

@Composable
private fun Result(vararg lines: String) {
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            lines.forEach { Text(it) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ToolsScreen(onBack: () -> Unit) {
    var tab by rememberSaveable { mutableStateOf(0) }
    val tabs = listOf("Dimensions", "EMI", "GST", "Age", "Percentage")

    Scaffold(topBar = { TopAppBar(title = { Text("Calculators") }, navigationIcon = { BackButton(onBack) }) }) { inner ->
        Column(Modifier.fillMaxSize().padding(inner)) {
            PrimaryTabRow(selectedTabIndex = tab) {
                tabs.forEachIndexed { i, label -> Tab(selected = tab == i, onClick = { tab = i }, text = { Text(label) }) }
            }
            when (tab) {
                0 -> DimensionCalculator()
                1 -> EmiCalculator()
                2 -> GstCalculator()
                3 -> AgeCalculator()
                4 -> PercentageCalculator()
            }
        }
    }
}

@Composable
private fun EmiCalculator() {
    var principal by rememberSaveable { mutableStateOf("") }
    var rate by rememberSaveable { mutableStateOf("") }
    var years by rememberSaveable { mutableStateOf("") }

    Column(
        Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Equated Monthly Instalment", style = MaterialTheme.typography.titleMedium)
        Field(principal, { principal = it }, "Loan amount (₹)")
        Field(rate, { rate = it }, "Annual interest rate (%)")
        Field(years, { years = it }, "Loan period (years)")

        val p = num(principal)
        val r = num(rate)
        val y = num(years)
        if (p != null && r != null && y != null && y <= 50) {
            val months = (y * 12).toInt()
            val monthlyRate = r / 12 / 100
            val emi = if (monthlyRate == 0.0) p / months
            else p * monthlyRate * Math.pow(1 + monthlyRate, months.toDouble()) /
                (Math.pow(1 + monthlyRate, months.toDouble()) - 1)
            val totalPayment = emi * months
            val totalInterest = totalPayment - p
            Result(
                "Monthly EMI: ${formatMoney((emi * 100).toLong())}",
                "Total interest: ${formatMoney((totalInterest * 100).toLong())}",
                "Total payment: ${formatMoney((totalPayment * 100).toLong())}",
                "Tenure: $months months",
            )
        }
    }
}

@Composable
private fun GstCalculator() {
    var amount by rememberSaveable { mutableStateOf("") }
    var gstRate by rememberSaveable { mutableStateOf("18") }
    var inclusive by rememberSaveable { mutableStateOf(false) }

    Column(
        Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("GST Calculator", style = MaterialTheme.typography.titleMedium)
        Field(amount, { amount = it }, if (inclusive) "Amount with GST (₹)" else "Amount without GST (₹)")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("5", "12", "18", "28").forEach {
                androidx.compose.material3.FilterChip(gstRate == it, { gstRate = it }, { Text("$it%") })
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            androidx.compose.material3.FilterChip(!inclusive, { inclusive = false }, { Text("Exclusive") })
            androidx.compose.material3.FilterChip(inclusive, { inclusive = true }, { Text("Inclusive") })
        }

        val a = num(amount)
        val g = num(gstRate)
        if (a != null && g != null) {
            val bd = BigDecimal.valueOf(a)
            val rate = BigDecimal.valueOf(g)
            val hundred = BigDecimal(100)
            if (inclusive) {
                val base = bd.multiply(hundred).divide(hundred.add(rate), MathContext(10))
                val gst = bd.subtract(base)
                val cgst = gst.divide(BigDecimal(2), 2, RoundingMode.HALF_UP)
                Result(
                    "Base price: ${formatMoney(base.movePointRight(2).toLong())}",
                    "CGST (${g.toBigDecimal().divide(BigDecimal(2))}%): ${formatMoney(cgst.movePointRight(2).toLong())}",
                    "SGST (${g.toBigDecimal().divide(BigDecimal(2))}%): ${formatMoney(cgst.movePointRight(2).toLong())}",
                    "Total GST: ${formatMoney(gst.movePointRight(2).toLong())}",
                    "Total: ${formatMoney(bd.movePointRight(2).toLong())}",
                )
            } else {
                val gst = bd.multiply(rate).divide(hundred, 2, RoundingMode.HALF_UP)
                val cgst = gst.divide(BigDecimal(2), 2, RoundingMode.HALF_UP)
                val total = bd.add(gst)
                Result(
                    "Base price: ${formatMoney(bd.movePointRight(2).toLong())}",
                    "CGST (${g.toBigDecimal().divide(BigDecimal(2))}%): ${formatMoney(cgst.movePointRight(2).toLong())}",
                    "SGST (${g.toBigDecimal().divide(BigDecimal(2))}%): ${formatMoney(cgst.movePointRight(2).toLong())}",
                    "Total GST: ${formatMoney(gst.movePointRight(2).toLong())}",
                    "Total with GST: ${formatMoney(total.movePointRight(2).toLong())}",
                )
            }
        }
    }
}

@Composable
private fun AgeCalculator() {
    var year by rememberSaveable { mutableStateOf("") }
    var month by rememberSaveable { mutableStateOf("") }
    var day by rememberSaveable { mutableStateOf("") }

    Column(
        Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Age Calculator", style = MaterialTheme.typography.titleMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Field(day, { day = it }, "Day", Modifier.weight(1f))
            Field(month, { month = it }, "Month", Modifier.weight(1f))
            Field(year, { year = it }, "Year", Modifier.weight(1f))
        }

        val d = day.toIntOrNull()
        val m = month.toIntOrNull()
        val y = year.toIntOrNull()
        if (d != null && m != null && y != null && m in 1..12 && d in 1..31 && y in 1900..2100) {
            val lines: Array<String>? = remember(d, m, y) {
                runCatching {
                    val dob = LocalDate.of(y, m, d)
                    val today = LocalDate.now()
                    val age = Period.between(dob, today)
                    val totalDays = java.time.temporal.ChronoUnit.DAYS.between(dob, today)
                    val totalMonths = java.time.temporal.ChronoUnit.MONTHS.between(dob, today)
                    val nextBirthday = dob.withYear(today.year).let { if (it.isBefore(today) || it == today) it.plusYears(1) else it }
                    val daysUntilBirthday = java.time.temporal.ChronoUnit.DAYS.between(today, nextBirthday)
                    arrayOf(
                        "Age: ${age.years} years, ${age.months} months, ${age.days} days",
                        "Total months: $totalMonths",
                        "Total days: $totalDays",
                        "Next birthday: in $daysUntilBirthday days",
                        "Day of birth: ${dob.dayOfWeek.name.lowercase().replaceFirstChar(Char::uppercase)}",
                    )
                }.getOrNull()
            }
            if (lines != null) {
                Result(*lines)
            }
        }
    }
}

@Composable
private fun PercentageCalculator() {
    var value by rememberSaveable { mutableStateOf("") }
    var total by rememberSaveable { mutableStateOf("") }
    var pct by rememberSaveable { mutableStateOf("") }
    var increase by rememberSaveable { mutableStateOf("") }

    Column(
        Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Percentage", style = MaterialTheme.typography.titleMedium)
        Text("What is X% of Y?")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Field(pct, { pct = it }, "X %", Modifier.weight(1f))
            Field(total, { total = it }, "of Y", Modifier.weight(1f))
        }
        val p = num(pct); val t = num(total)
        if (p != null && t != null) Result("$pct% of $total = ${"%.4f".format(p * t / 100).trimEnd('0').trimEnd('.')}")

        Text("X is what % of Y?")
        var partA by rememberSaveable { mutableStateOf("") }
        var wholeA by rememberSaveable { mutableStateOf("") }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Field(partA, { partA = it }, "X", Modifier.weight(1f))
            Field(wholeA, { wholeA = it }, "of Y", Modifier.weight(1f))
        }
        val pa = num(partA); val wa = num(wholeA)
        if (pa != null && wa != null) Result("$partA is ${"%.4f".format(pa / wa * 100).trimEnd('0').trimEnd('.')}% of $wholeA")

        Text("Increase / Decrease %")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Field(value, { value = it }, "From", Modifier.weight(1f))
            Field(increase, { increase = it }, "To", Modifier.weight(1f))
        }
        val v = num(value); val i = num(increase)
        if (v != null && i != null) {
            val change = (i - v) / v * 100
            Result("${if (change >= 0) "Increase" else "Decrease"}: ${"%.2f".format(kotlin.math.abs(change))}%")
        }
    }
}
