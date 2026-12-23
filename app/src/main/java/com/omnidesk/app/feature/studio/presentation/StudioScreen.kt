package com.omnidesk.app.feature.studio.presentation

import android.Manifest
import android.app.Activity
import android.graphics.Bitmap
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions
import com.google.mlkit.vision.documentscanner.GmsDocumentScanning
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult
import com.omnidesk.app.R
import com.omnidesk.app.feature.camera.presentation.AutoCameraDialog
import com.omnidesk.app.feature.studio.data.ImagePage
import com.omnidesk.app.feature.studio.data.PaperSize
import com.omnidesk.app.feature.studio.data.PdfOptions
import com.omnidesk.app.feature.studio.data.Quality
import com.omnidesk.app.feature.studio.domain.parsePageRange
import com.omnidesk.app.ui.components.BackButton
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val PDF = arrayOf("application/pdf")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StudioScreen(onBack: () -> Unit, viewModel: StudioViewModel = hiltViewModel()) {
    var tab by rememberSaveable { mutableStateOf(0) }
    val snackbar = remember { SnackbarHostState() }
    val save = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/pdf"), viewModel::save,
    )
    val saveAs: (String) -> Unit = { save.launch(it) }

    LaunchedEffect(viewModel.message) {
        viewModel.message?.let {
            snackbar.showSnackbar(it)
            viewModel.message = null
        }
    }

    Scaffold(
        topBar = { TopAppBar(title = { Text("PDF Studio") }, navigationIcon = { BackButton(onBack) }) },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { inner ->
        Column(Modifier.fillMaxSize().padding(inner)) {
            PrimaryTabRow(selectedTabIndex = tab) {
                listOf("Photos to PDF", "PDF to Photos", "Edit PDF").forEachIndexed { i, label ->
                    Tab(selected = tab == i, onClick = { tab = i }, text = { Text(label) })
                }
            }
            if (viewModel.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                when (tab) {
                    0 -> PhotosTab(viewModel, saveAs)
                    1 -> ImagesTab(viewModel)
                    else -> EditTab(viewModel, saveAs)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> Choices(title: String, options: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit) {
    Column {
        Text(title, style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEach { FilterChip(it == selected, { onSelect(it) }, { Text(label(it)) }) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PhotosTab(viewModel: StudioViewModel, saveAs: (String) -> Unit) {
    val context = LocalContext.current
    val activity = LocalActivity.current
    val pages by viewModel.pages.collectAsStateWithLifecycle()
    var cameraPath by rememberSaveable { mutableStateOf<String?>(null) }
    var paper by rememberSaveable { mutableStateOf(PaperSize.A4) }
    var margin by rememberSaveable { mutableStateOf(18f) }
    var quality by rememberSaveable { mutableStateOf(Quality.ORIGINAL) }

    // The phone's camera app writes the full-resolution photo straight to our file.
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { taken ->
        val path = cameraPath
        if (taken && path != null) viewModel.addCameraPhoto(path)
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia()) {
        if (it.isNotEmpty()) viewModel.addImages(it)
    }
    val scanner = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val scanned = GmsDocumentScanningResult.fromActivityResultIntent(result.data)
            viewModel.addImages(scanned?.pages?.map { it.imageUri }.orEmpty())
        }
    }

    var autoCamera by rememberSaveable { mutableStateOf(false) }
    var wantsAuto by rememberSaveable { mutableStateOf(false) }

    fun openSystemCamera() {
        val file = viewModel.newCameraFile()
        cameraPath = file.path
        runCatching {
            camera.launch(FileProvider.getUriForFile(context, "${context.packageName}.files", file))
        }.onFailure { viewModel.message = "No camera app found" }
    }

    // Because the app declares CAMERA, it must be granted before using either camera.
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted) viewModel.message = "Camera permission is needed. Allow it in Settings."
        else if (wantsAuto) autoCamera = true
        else openSystemCamera()
    }

    if (autoCamera) {
        AutoCameraDialog(viewModel::newCameraFile, viewModel::addCameraPhoto) { autoCamera = false }
    }

    fun scan() {
        val host = activity ?: return
        val options = GmsDocumentScannerOptions.Builder()
            .setScannerMode(GmsDocumentScannerOptions.SCANNER_MODE_FULL)
            .setResultFormats(GmsDocumentScannerOptions.RESULT_FORMAT_JPEG)
            .setGalleryImportAllowed(true)
            .build()
        GmsDocumentScanning.getClient(options).getStartScanIntent(host)
            .addOnSuccessListener { scanner.launch(IntentSenderRequest.Builder(it).build()) }
            .addOnFailureListener { viewModel.message = "Scanner unavailable: ${it.message}" }
    }

    Button(onClick = ::scan, enabled = !viewModel.busy, modifier = Modifier.fillMaxWidth()) {
        Icon(painterResource(R.drawable.ic_scan), contentDescription = null)
        Text("  Scan document (auto edge crop)")
    }
    Button(
        onClick = { wantsAuto = true; permission.launch(Manifest.permission.CAMERA) },
        modifier = Modifier.fillMaxWidth(),
    ) { Text("Auto capture (original quality)") }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(
            onClick = { wantsAuto = false; permission.launch(Manifest.permission.CAMERA) },
            modifier = Modifier.weight(1f),
        ) { Text("Take photo") }
        OutlinedButton(
            onClick = {
                picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            },
            modifier = Modifier.weight(1f),
        ) { Text("From gallery") }
    }

    // Quick compress last photo
    if (pages.isNotEmpty()) {
        var targetKb by rememberSaveable { mutableStateOf("20") }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            listOf("10", "20", "50", "100", "200").forEach {
                FilterChip(targetKb == it, { targetKb = it }, { Text("${it}KB") })
            }
        }
        OutlinedButton(
            enabled = !viewModel.busy && targetKb.toIntOrNull() != null,
            onClick = { viewModel.compressLastPhoto(targetKb.toIntOrNull() ?: 20) },
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Compress last photo to ${targetKb} KB") }
        viewModel.lastCompressed?.let { file ->
            OutlinedButton(
                onClick = { com.omnidesk.app.ui.components.shareFile(context, file, "image/jpeg") },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Share compressed photo") }
        }
    }

    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        pages.forEachIndexed { index, page ->
            key(page.path) { PageCard(index, page, viewModel) }
        }
    }

    if (pages.isNotEmpty()) {
        // Scanner-like options
        var enhance by rememberSaveable { mutableStateOf(true) }
        var grayscale by rememberSaveable { mutableStateOf(false) }

        Text("Scan settings", style = MaterialTheme.typography.titleMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(enhance, { enhance = !enhance }, { Text("Auto enhance") })
            FilterChip(grayscale, { grayscale = !grayscale }, { Text("Black & white") })
        }

        Choices("Page size", PaperSize.entries, paper, { it.label }) { paper = it }
        Choices(
            "Margins", listOf(0f, 18f, 48f), margin,
            { if (it == 0f) "None" else if (it == 18f) "Small" else "Large" },
        ) { margin = it }
        Choices("Quality", Quality.entries, quality, { it.label }) { quality = it }

        Button(
            enabled = !viewModel.busy,
            onClick = {
                viewModel.preparePhotosPdf(PdfOptions(paper, margin, quality), enhance, grayscale)
                saveAs("scanned.pdf")
            },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Icon(painterResource(R.drawable.ic_scan), contentDescription = null)
            Text("  Create scanned PDF (${pages.size} pages)")
        }
        Button(
            enabled = !viewModel.busy,
            onClick = {
                viewModel.preparePhotosPdf(PdfOptions(paper, margin, quality), false, false)
                saveAs("OmniDesk.pdf")
            },
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Create PDF without enhancement") }
    }
}

@Composable
private fun PageCard(index: Int, page: ImagePage, viewModel: StudioViewModel) {
    val thumbnail by produceState<Bitmap?>(null, page.path) {
        value = withContext(Dispatchers.IO) { viewModel.thumbnail(page.path) }
    }
    Card {
        Column(Modifier.padding(8.dp)) {
            thumbnail?.let {
                Image(
                    it.asImageBitmap(), "Page ${index + 1}",
                    Modifier.size(144.dp),
                    contentScale = ContentScale.Fit,
                )
            }
            Text("Page ${index + 1}" + if (page.rotation != 0) " · turned ${page.rotation}°" else "")
            Row {
                TextButton(onClick = { viewModel.move(index, -1) }) { Text("◀") }
                TextButton(onClick = { viewModel.move(index, 1) }) { Text("▶") }
            }
            Row {
                IconButton(onClick = { viewModel.rotatePage(index) }) {
                    Icon(painterResource(R.drawable.ic_rotate), "Rotate")
                }
                IconButton(onClick = { viewModel.removePage(index) }) {
                    Icon(painterResource(R.drawable.ic_delete), "Remove")
                }
            }
        }
    }
}

@Composable
private fun ImagesTab(viewModel: StudioViewModel) {
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) {
        it?.let(viewModel::choosePdf)
    }
    var png by rememberSaveable { mutableStateOf(false) }
    var dpi by rememberSaveable { mutableStateOf(300) }

    Button(onClick = { open.launch(PDF) }, modifier = Modifier.fillMaxWidth()) { Text("Choose PDF") }
    viewModel.pdf?.let {
        Text("Pages: ${it.pages}")
        Choices("Format", listOf(false, true), png, { if (it) "PNG" else "JPG" }) { png = it }
        Choices("Resolution", listOf(150, 300), dpi, { "$it DPI" }) { dpi = it }
        Button(
            enabled = !viewModel.busy,
            onClick = { viewModel.exportImages(png, dpi) },
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Save all pages as images") }
    }
}

@Composable
private fun EditTab(viewModel: StudioViewModel, saveAs: (String) -> Unit) {
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) {
        it?.let(viewModel::choosePdf)
    }
    val openMany = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) {
        if (it.isNotEmpty()) viewModel.chooseMerge(it)
    }

    Text("Merge", style = MaterialTheme.typography.titleMedium)
    OutlinedButton(onClick = { openMany.launch(PDF) }, modifier = Modifier.fillMaxWidth()) { Text("Add PDFs") }
    viewModel.mergeList.forEachIndexed { index, item ->
        Row(Modifier.fillMaxWidth()) {
            Text("File ${index + 1}: ${item.pages} pages", Modifier.weight(1f).padding(top = 12.dp))
            TextButton(onClick = { viewModel.moveMerge(index) }, enabled = index > 0) { Text("Move up") }
        }
    }
    if (viewModel.mergeList.isNotEmpty()) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                enabled = viewModel.mergeList.size > 1 && !viewModel.busy,
                onClick = { viewModel.prepareMerge(); saveAs("merged.pdf") },
            ) { Text("Merge and save") }
            TextButton(onClick = viewModel::clearMerge) { Text("Clear") }
        }
    }

    Text("Split, rotate, add text", style = MaterialTheme.typography.titleMedium)
    OutlinedButton(onClick = { open.launch(PDF) }, modifier = Modifier.fillMaxWidth()) { Text("Choose PDF") }
    val pdf = viewModel.pdf ?: return

    var range by rememberSaveable(pdf.file.path) { mutableStateOf("1-${pdf.pages}") }
    val indexes = parsePageRange(range, pdf.pages)
    OutlinedTextField(
        range, { range = it },
        label = { Text("Pages, e.g. 1-3, 5 (of ${pdf.pages})") },
        isError = indexes == null,
        modifier = Modifier.fillMaxWidth(),
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(
            enabled = indexes != null && !viewModel.busy,
            onClick = { viewModel.prepareExtract(indexes!!); saveAs("split.pdf") },
        ) { Text("Extract pages") }
        Button(
            enabled = indexes != null && !viewModel.busy,
            onClick = { viewModel.prepareRotate(indexes!!); saveAs("rotated.pdf") },
        ) { Text("Rotate 90°") }
    }

    var page by rememberSaveable(pdf.file.path) { mutableStateOf(0) }
    var text by rememberSaveable { mutableStateOf("") }
    var size by rememberSaveable { mutableStateOf(14f) }
    var x by rememberSaveable { mutableStateOf(0.1f) }
    var y by rememberSaveable { mutableStateOf(0.1f) }

    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TextButton(enabled = page > 0, onClick = { page--; viewModel.showPage(page) }) { Text("Previous") }
        TextButton(onClick = { viewModel.showPage(page) }) { Text("Show page ${page + 1}") }
        TextButton(enabled = page < pdf.pages - 1, onClick = { page++; viewModel.showPage(page) }) { Text("Next") }
    }
    OutlinedTextField(text, { text = it }, label = { Text("Text to add") }, singleLine = true, modifier = Modifier.fillMaxWidth())
    Choices("Text size", listOf(8f, 10f, 12f, 14f, 18f, 20f, 24f, 32f, 48f), size, { "${it.roundToInt()} pt" }) { size = it }

    viewModel.preview?.let { bitmap ->
        Text("Tap the page to place the top-left corner of your text.")
        BoxWithConstraints(Modifier.fillMaxWidth().aspectRatio(bitmap.width.toFloat() / bitmap.height)) {
            Image(
                bitmap.asImageBitmap(), "Page preview",
                Modifier.fillMaxSize().pointerInput(bitmap) {
                    detectTapGestures { tap: Offset ->
                        x = tap.x / this.size.width
                        y = tap.y / this.size.height
                    }
                },
                contentScale = ContentScale.FillBounds,
            )
            Text(
                text.ifEmpty { "▸" },
                color = Color.Red,
                modifier = Modifier.offset(x = maxWidth * x, y = maxHeight * y),
            )
        }
        Button(
            enabled = text.isNotBlank() && !viewModel.busy,
            onClick = { viewModel.prepareText(page, x, y, text, size); saveAs("annotated.pdf") },
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Add text and save") }
    }

    // Watermark
    Text("Watermark", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 16.dp))
    var watermark by rememberSaveable { mutableStateOf("CONFIDENTIAL") }
    var opacity by rememberSaveable { mutableStateOf(0.3f) }
    OutlinedTextField(watermark, { watermark = it }, label = { Text("Watermark text") }, singleLine = true, modifier = Modifier.fillMaxWidth())
    Choices("Opacity", listOf(0.15f, 0.3f, 0.5f), opacity, { "${(it * 100).roundToInt()}%" }) { opacity = it }
    Button(
        enabled = watermark.isNotBlank() && !viewModel.busy && pdf != null,
        onClick = { viewModel.prepareWatermark(watermark, opacity); saveAs("watermarked.pdf") },
        modifier = Modifier.fillMaxWidth(),
    ) { Text("Add watermark") }

    // Page numbers
    Text("Other tools", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 16.dp))
    Button(
        enabled = !viewModel.busy && pdf != null,
        onClick = { viewModel.preparePageNumbers(); saveAs("numbered.pdf") },
        modifier = Modifier.fillMaxWidth(),
    ) { Text("Add page numbers") }

    // Password protect
    var password by rememberSaveable { mutableStateOf("") }
    OutlinedTextField(password, { password = it }, label = { Text("Set PDF password") }, singleLine = true, modifier = Modifier.fillMaxWidth())
    Button(
        enabled = password.length >= 4 && !viewModel.busy && pdf != null,
        onClick = { viewModel.prepareProtect(password); saveAs("protected.pdf") },
        modifier = Modifier.fillMaxWidth(),
    ) { Text("Password protect") }

    // Reverse page order
    Button(
        enabled = !viewModel.busy && pdf != null,
        onClick = { viewModel.prepareReverse(); saveAs("reversed.pdf") },
        modifier = Modifier.fillMaxWidth(),
    ) { Text("Reverse page order") }

    // Delete pages
    Button(
        enabled = indexes != null && indexes!!.size < pdf.pages && !viewModel.busy,
        onClick = { viewModel.prepareDelete(indexes!!); saveAs("trimmed.pdf") },
        modifier = Modifier.fillMaxWidth(),
    ) { Text("Delete selected pages") }

    // Duplicate pages
    Button(
        enabled = indexes != null && !viewModel.busy,
        onClick = { viewModel.prepareDuplicate(indexes!!); saveAs("duplicated.pdf") },
        modifier = Modifier.fillMaxWidth(),
    ) { Text("Duplicate selected pages") }

    // Convert to grayscale
    Button(
        enabled = !viewModel.busy && pdf != null,
        onClick = { viewModel.prepareGrayscale(); saveAs("grayscale.pdf") },
        modifier = Modifier.fillMaxWidth(),
    ) { Text("Convert to grayscale") }

    // Header / Footer
    Text("Header & Footer", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 16.dp))
    var header by rememberSaveable { mutableStateOf("") }
    var footer by rememberSaveable { mutableStateOf("") }
    OutlinedTextField(header, { header = it }, label = { Text("Header (use {page} and {total})") }, singleLine = true, modifier = Modifier.fillMaxWidth())
    OutlinedTextField(footer, { footer = it }, label = { Text("Footer") }, singleLine = true, modifier = Modifier.fillMaxWidth())
    Button(
        enabled = (header.isNotBlank() || footer.isNotBlank()) && !viewModel.busy && pdf != null,
        onClick = { viewModel.prepareHeaderFooter(header, footer); saveAs("headered.pdf") },
        modifier = Modifier.fillMaxWidth(),
    ) { Text("Add header / footer") }

}
