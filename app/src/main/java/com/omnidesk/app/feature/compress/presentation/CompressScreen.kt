package com.omnidesk.app.feature.compress.presentation

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.omnidesk.app.feature.calculator.presentation.DimensionCalculator
import com.omnidesk.app.ui.components.BackButton
import com.omnidesk.app.ui.components.shareFile

/** Common starting points. Each portal states its own limits, so every value stays editable. */
private enum class Preset(val label: String, val w: String, val h: String, val maxKb: String, val minKb: String) {
    PHOTO("Passport photo", "413", "531", "50", "20"),
    SIGNATURE("Signature", "140", "60", "20", "10"),
    PAN_PHOTO("PAN card photo", "200", "200", "20", "5"),
    AADHAAR("Aadhaar size", "240", "320", "50", "15"),
    MARKSHEET("Marksheet / certificate", "", "", "300", ""),
    DOCUMENT("Scanned document", "", "", "200", ""),
    CUSTOM("Custom", "", "", "100", ""),
}

private fun sizeText(bytes: Long) =
    if (bytes >= 1024 * 1024) "%.2f MB".format(bytes / 1048576.0) else "${bytes / 1024} KB"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CompressScreen(onBack: () -> Unit, viewModel: CompressViewModel = hiltViewModel()) {
    var tab by rememberSaveable { mutableStateOf(0) }
    Scaffold(topBar = { TopAppBar(title = { Text("Reduce Size") }, navigationIcon = { BackButton(onBack) }) }) { inner ->
        Column(Modifier.fillMaxSize().padding(inner)) {
            PrimaryTabRow(selectedTabIndex = tab) {
                listOf("Photo / PDF size", "Dimensions").forEachIndexed { i, label ->
                    Tab(selected = tab == i, onClick = { tab = i }, text = { Text(label) })
                }
            }
            if (tab == 0) Reducer(viewModel) else DimensionCalculator()
        }
    }
}

@Composable
private fun NumberInput(value: String, onChange: (String) -> Unit, label: String, modifier: Modifier) {
    OutlinedTextField(
        value, { text -> onChange(text.filter(Char::isDigit).take(5)) },
        label = { Text(label) }, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = modifier,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Reducer(viewModel: CompressViewModel) {
    val context = LocalContext.current
    var preset by rememberSaveable { mutableStateOf(Preset.PHOTO) }
    var width by rememberSaveable { mutableStateOf(Preset.PHOTO.w) }
    var height by rememberSaveable { mutableStateOf(Preset.PHOTO.h) }
    var maxKb by rememberSaveable { mutableStateOf(Preset.PHOTO.maxKb) }
    var minKb by rememberSaveable { mutableStateOf(Preset.PHOTO.minKb) }
    var crop by rememberSaveable { mutableStateOf(true) }

    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(viewModel::pick) }
    val saveJpg = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/jpeg"), viewModel::save)
    val savePdf = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf"), viewModel::save)

    Column(
        Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Shrink a photo or PDF to fit a government form's upload limit.")
        Button(onClick = { open.launch(arrayOf("image/*", "application/pdf")) }, modifier = Modifier.fillMaxWidth()) {
            Text("Choose photo or PDF")
        }
        if (viewModel.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        viewModel.message?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
        val source = viewModel.source ?: return@Column
        Text("${source.name} · ${sizeText(source.bytes)}", style = MaterialTheme.typography.titleMedium)

        if (source.isPdf) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("100", "200", "300", "500", "1024", "2048").forEach {
                    FilterChip(maxKb == it, { maxKb = it }, { Text("$it KB") })
                }
            }
            NumberInput(maxKb, { maxKb = it }, "Maximum size (KB)", Modifier.fillMaxWidth())
            Text("Pages are saved as images, so text can no longer be selected.")
        } else {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Preset.entries.forEach {
                    FilterChip(preset == it, {
                        preset = it
                        width = it.w; height = it.h; maxKb = it.maxKb; minKb = it.minKb
                    }, { Text(it.label) })
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NumberInput(width, { width = it }, "Width px", Modifier.weight(1f))
                NumberInput(height, { height = it }, "Height px", Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NumberInput(maxKb, { maxKb = it }, "Max KB", Modifier.weight(1f))
                NumberInput(minKb, { minKb = it }, "Min KB (optional)", Modifier.weight(1f))
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(crop, { crop = true }, { Text("Crop to fill") })
                FilterChip(!crop, { crop = false }, { Text("Fit with white border") })
            }
            Text("Leave width and height empty to keep the photo's shape. Check the limits on your form.")
        }

        val max = maxKb.toIntOrNull() ?: 0
        val min = minKb.toIntOrNull() ?: 0
        val w = width.toIntOrNull()
        val h = height.toIntOrNull()
        val sizeValid = (width.isEmpty() && height.isEmpty()) || (w != null && h != null && w in 16..6000 && h in 16..6000)
        Button(
            enabled = !viewModel.busy && max in 5..20_000 && (source.isPdf || (sizeValid && min < max)),
            onClick = {
                if (source.isPdf) viewModel.reducePdf(max)
                else viewModel.reducePhoto(PhotoTarget(w, h, crop, max, min))
            },
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Reduce size") }

        viewModel.output?.let { result ->
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "${sizeText(source.bytes)} → ${sizeText(result.file.length())}",
                        style = MaterialTheme.typography.headlineSmall,
                    )
                    Text(result.detail)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = {
                            if (source.isPdf) savePdf.launch(result.file.name) else saveJpg.launch(result.file.name)
                        }) { Text("Save") }
                        OutlinedButton(onClick = {
                            shareFile(context, result.file, if (source.isPdf) "application/pdf" else "image/jpeg")
                        }) { Text("Share") }
                    }
                }
            }
        }
    }
}
