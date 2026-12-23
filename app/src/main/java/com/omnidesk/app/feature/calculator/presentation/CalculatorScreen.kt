package com.omnidesk.app.feature.calculator.presentation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.omnidesk.app.feature.calculator.domain.LengthUnit
import com.omnidesk.app.feature.calculator.domain.Rectangle
import com.omnidesk.app.feature.calculator.domain.aspectRatio
import com.omnidesk.app.feature.calculator.domain.convert
import com.omnidesk.app.feature.calculator.domain.pixelsFor
import com.omnidesk.app.feature.calculator.domain.printLength
import com.omnidesk.app.feature.calculator.domain.trimNumber

private fun positive(text: String): Double? =
    text.replace(',', '.').toDoubleOrNull()?.takeIf { it > 0 && it <= 1e9 }

@Composable
private fun NumberField(value: String, onChange: (String) -> Unit, label: String, modifier: Modifier = Modifier) {
    OutlinedTextField(
        value, onChange,
        label = { Text(label) }, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        modifier = modifier,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DimensionCalculator() {
    var width by rememberSaveable { mutableStateOf("") }
    var height by rememberSaveable { mutableStateOf("") }
    var unit by rememberSaveable { mutableStateOf(LengthUnit.CM) }
    var dpi by rememberSaveable { mutableStateOf("300") }
    var pixelWidth by rememberSaveable { mutableStateOf("") }
    var pixelHeight by rememberSaveable { mutableStateOf("") }

        Column(
            Modifier.fillMaxSize().imePadding()
                .verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                LengthUnit.entries.forEach { FilterChip(unit == it, { unit = it }, { Text(it.symbol) }) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NumberField(width, { width = it }, "Width (${unit.symbol})", Modifier.weight(1f))
                NumberField(height, { height = it }, "Height (${unit.symbol})", Modifier.weight(1f))
            }
            val w = positive(width)
            val h = positive(height)
            val d = positive(dpi)
            if (w != null && h != null) {
                val shape = Rectangle(w, h)
                Result(
                    "Area: ${trimNumber(shape.area)} ${unit.symbol}²",
                    "Perimeter: ${trimNumber(shape.perimeter)} ${unit.symbol}",
                    "Diagonal: ${trimNumber(shape.diagonal)} ${unit.symbol}",
                    "Aspect ratio: ${aspectRatio(w, h)}",
                )
                Result(
                    *LengthUnit.entries.filter { it != unit }.map {
                        "${trimNumber(convert(w, unit, it))} × ${trimNumber(convert(h, unit, it))} ${it.symbol}"
                    }.toTypedArray(),
                )
            }

            Text("Print size and DPI", style = MaterialTheme.typography.titleMedium)
            NumberField(dpi, { dpi = it }, "DPI", Modifier.fillMaxWidth())
            if (w != null && h != null && d != null) {
                Result("Pixels needed: ${pixelsFor(w, unit, d)} × ${pixelsFor(h, unit, d)}")
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NumberField(pixelWidth, { pixelWidth = it }, "Width (px)", Modifier.weight(1f))
                NumberField(pixelHeight, { pixelHeight = it }, "Height (px)", Modifier.weight(1f))
            }
            val pw = positive(pixelWidth)
            val ph = positive(pixelHeight)
            if (pw != null && ph != null && d != null) {
                Result(
                    "Prints at: ${trimNumber(printLength(pw, d, unit), 2)} × " +
                        "${trimNumber(printLength(ph, d, unit), 2)} ${unit.symbol}",
                )
            }
        }
}

@Composable
private fun Result(vararg lines: String) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            lines.forEach { Text(it) }
        }
    }
}
