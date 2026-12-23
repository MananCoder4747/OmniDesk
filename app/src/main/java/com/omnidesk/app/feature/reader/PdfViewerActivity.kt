package com.omnidesk.app.feature.reader

import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomAppBar
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.omnidesk.app.R
import com.omnidesk.app.ui.components.BackButton
import com.omnidesk.app.ui.components.shareFile
import com.omnidesk.app.ui.theme.OmniDeskTheme
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class PdfViewerActivity : ComponentActivity() {
    private val viewModel: PdfViewerViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val uri: Uri? = intent.data ?: intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
        if (uri == null) { finish(); return }
        viewModel.open(uri)
        setContent { OmniDeskTheme { Reader(viewModel, onClose = ::finish) } }
    }
}

// Color modes
enum class ColorMode(val label: String) {
    NORMAL("Normal"), NIGHT("Night"), SEPIA("Sepia")
}

private val INVERT = ColorFilter.colorMatrix(
    ColorMatrix(floatArrayOf(-1f,0f,0f,0f,255f, 0f,-1f,0f,0f,255f, 0f,0f,-1f,0f,255f, 0f,0f,0f,1f,0f))
)
private val SEPIA = ColorFilter.colorMatrix(
    ColorMatrix(floatArrayOf(
        0.393f,0.769f,0.189f,0f,0f,
        0.349f,0.686f,0.168f,0f,0f,
        0.272f,0.534f,0.131f,0f,0f,
        0f,0f,0f,1f,0f,
    ))
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Reader(viewModel: PdfViewerViewModel, onClose: () -> Unit) {
    val context = LocalContext.current
    val state = viewModel.state
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var colorMode by rememberSaveable { mutableStateOf(ColorMode.NORMAL) }
    var showJump by rememberSaveable { mutableStateOf(false) }
    var showGrid by rememberSaveable { mutableStateOf(false) }
    var showInfo by rememberSaveable { mutableStateOf(false) }
    var showSettings by rememberSaveable { mutableStateOf(false) }
    var fullScreen by rememberSaveable { mutableStateOf(false) }

    // Auto-save reading position
    LaunchedEffect(list.firstVisibleItemIndex) {
        if (state is ReaderState.Ready) viewModel.saveBookmark(list.firstVisibleItemIndex)
    }

    // Resume from last position on first load
    LaunchedEffect(state) {
        if (state is ReaderState.Ready && list.firstVisibleItemIndex == 0) {
            val saved = viewModel.loadBookmark()
            if (saved > 0) list.scrollToItem(saved)
        }
    }

    Scaffold(
        topBar = {
            if (!fullScreen) TopAppBar(
                title = { Text((state as? ReaderState.Ready)?.name ?: "PDF Reader", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = { BackButton(onClose) },
            )
        },
        bottomBar = {
            if (state is ReaderState.Ready && !fullScreen) {
                BottomAppBar {
                    TextButton(onClick = { showJump = true }) {
                        Text("${list.firstVisibleItemIndex + 1} / ${state.pages}")
                    }
                    IconButton(onClick = { showGrid = true }) { Text("▦") }
                    TextButton(onClick = {
                        colorMode = ColorMode.entries[(colorMode.ordinal + 1) % ColorMode.entries.size]
                    }) { Text(colorMode.label) }
                    IconButton(onClick = { showInfo = true }) { Text("ℹ") }
                    IconButton(onClick = {
                        viewModel.sharePageAsImage(list.firstVisibleItemIndex, 2400) { file ->
                            shareFile(context, file, "image/png")
                        }
                    }) { Icon(painterResource(R.drawable.ic_share), "Share page") }
                    IconButton(onClick = { shareFile(context, state.file, "application/pdf") }) {
                        Text("PDF")
                    }
                    TextButton(onClick = { fullScreen = !fullScreen }) {
                        Text(if (fullScreen) "Exit FS" else "Full")
                    }
                    IconButton(onClick = { showSettings = true }) {
                        Icon(painterResource(R.drawable.ic_settings), "Settings")
                    }
                }
            }
        },
    ) { inner ->
        Box(Modifier.fillMaxSize().padding(inner), Alignment.Center) {
            when (state) {
                ReaderState.Loading -> CircularProgressIndicator()
                is ReaderState.Failed -> Text(state.reason)
                is ReaderState.NeedsPassword -> PasswordPrompt(state.wrong, viewModel::load, onClose)
                is ReaderState.Ready -> {
                    val filter = when (colorMode) {
                        ColorMode.NORMAL -> null
                        ColorMode.NIGHT -> INVERT
                        ColorMode.SEPIA -> SEPIA
                    }
                    Box(Modifier.fillMaxSize().clickable { fullScreen = !fullScreen }) {
                        if (viewModel.scrollMode == ScrollMode.CONTINUOUS) {
                            ContinuousPages(viewModel, state.pages, list, filter, viewModel.brightness)
                        } else {
                            SinglePage(viewModel, state.pages, list, filter, viewModel.brightness)
                        }
                    }
                }
            }
        }
    }

    // Go-to-page dialog
    if (showJump && state is ReaderState.Ready) {
        var text by rememberSaveable { mutableStateOf("") }
        val page = text.toIntOrNull()?.takeIf { it in 1..state.pages }
        AlertDialog(
            onDismissRequest = { showJump = false },
            title = { Text("Go to page") },
            text = { OutlinedTextField(text, { text = it }, label = { Text("1 to ${state.pages}") }) },
            confirmButton = {
                TextButton(enabled = page != null, onClick = {
                    showJump = false; scope.launch { list.scrollToItem(page!! - 1) }
                }) { Text("Go") }
            },
        )
    }

    // Thumbnail grid
    if (showGrid && state is ReaderState.Ready) {
        ModalBottomSheet(onDismissRequest = { showGrid = false }) {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(100.dp),
                contentPadding = PaddingValues(16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                items(state.pages) { index ->
                    val thumb by produceState<Bitmap?>(null, index) {
                        value = withContext(Dispatchers.IO) { viewModel.thumbnail(index) }
                    }
                    Card(
                        onClick = {
                            showGrid = false
                            scope.launch { list.scrollToItem(index) }
                        },
                    ) {
                        Column(Modifier.padding(4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            if (thumb != null) {
                                Image(thumb!!.asImageBitmap(), "Page ${index + 1}", Modifier.size(80.dp))
                            } else {
                                Box(Modifier.size(80.dp), Alignment.Center) { CircularProgressIndicator(Modifier.size(24.dp)) }
                            }
                            Text("${index + 1}", style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center)
                        }
                    }
                }
            }
        }
    }

    // Page info
    if (showInfo && state is ReaderState.Ready) {
        val info = remember(list.firstVisibleItemIndex) { viewModel.pageInfo(list.firstVisibleItemIndex) }
        AlertDialog(
            onDismissRequest = { showInfo = false },
            title = { Text("Page ${list.firstVisibleItemIndex + 1} of ${state.pages}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("File: ${state.name}")
                    Text("File size: ${state.file.length() / 1024} KB")
                    if (info != null) {
                        Text("Page size: ${info.widthPt} × ${info.heightPt} pt")
                        Text("Print size: ${"%.1f".format(info.widthMm)} × ${"%.1f".format(info.heightMm)} mm")
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showInfo = false }) { Text("Close") } },
        )
    }

    // Settings sheet
    if (showSettings) {
        ModalBottomSheet(onDismissRequest = { showSettings = false }) {
            Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text("View settings", style = MaterialTheme.typography.titleLarge)
                Text("Scroll mode", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ScrollMode.entries.forEach {
                        FilterChip(
                            viewModel.scrollMode == it, { viewModel.scrollMode = it },
                            { Text(it.name.replace('_', ' ').lowercase().replaceFirstChar(Char::uppercase)) },
                        )
                    }
                }
                Text("Color mode", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ColorMode.entries.forEach {
                        FilterChip(colorMode == it, { colorMode = it }, { Text(it.label) })
                    }
                }
                Text("Brightness", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(0.6f to "Dim", 1f to "Normal", 1.4f to "Bright").forEach { (value, label) ->
                        FilterChip(viewModel.brightness == value, { viewModel.brightness = value }, { Text(label) })
                    }
                }
            }
        }
    }
}

@Composable
private fun PasswordPrompt(wrong: Boolean, onSubmit: (String) -> Unit, onCancel: () -> Unit) {
    var password by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text("Password protected PDF") },
        text = {
            OutlinedTextField(
                password, { password = it },
                label = { Text(if (wrong) "Wrong password, try again" else "Password") },
                isError = wrong, singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
            )
        },
        confirmButton = { TextButton(onClick = { onSubmit(password) }) { Text("Open") } },
        dismissButton = { TextButton(onClick = onCancel) { Text("Cancel") } },
    )
}

@Composable
private fun ContinuousPages(
    viewModel: PdfViewerViewModel, count: Int,
    list: androidx.compose.foundation.lazy.LazyListState,
    colorFilter: ColorFilter?, brightness: Float,
) {
    var zoom by remember { mutableStateOf(1f) }
    var shift by remember { mutableStateOf(0f) }

    BoxWithConstraints(Modifier.fillMaxSize().clipToBounds()) {
        val width = constraints.maxWidth
        val gestures = rememberTransformableState { change, pan, _ ->
            zoom = (zoom * change).coerceIn(1f, 5f)
            val limit = width * (zoom - 1) / 2
            shift = (shift + pan.x * zoom).coerceIn(-limit, limit)
        }
        val renderWidth = (width * zoom.roundToInt().coerceIn(1, 3)).coerceAtMost(3000)
        LazyColumn(
            state = list,
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.fillMaxSize()
                .transformable(gestures, canPan = { zoom > 1f && abs(it.x) > abs(it.y) })
                .graphicsLayer { scaleX = zoom; scaleY = zoom; translationX = shift; alpha = brightness.coerceIn(0.3f, 1.5f) },
        ) {
            items(count) { index -> PageItem(viewModel, index, renderWidth, colorFilter) }
        }
    }
}

@Composable
private fun SinglePage(
    viewModel: PdfViewerViewModel, count: Int,
    list: androidx.compose.foundation.lazy.LazyListState,
    colorFilter: ColorFilter?, brightness: Float,
) {
    val scope = rememberCoroutineScope()
    var zoom by remember { mutableStateOf(1f) }
    var shiftX by remember { mutableStateOf(0f) }
    var shiftY by remember { mutableStateOf(0f) }

    BoxWithConstraints(Modifier.fillMaxSize().clipToBounds()) {
        val width = constraints.maxWidth
        val gestures = rememberTransformableState { change, pan, _ ->
            zoom = (zoom * change).coerceIn(1f, 5f)
            val limitX = width * (zoom - 1) / 2
            val limitY = constraints.maxHeight * (zoom - 1) / 2
            shiftX = (shiftX + pan.x * zoom).coerceIn(-limitX, limitX)
            shiftY = (shiftY + pan.y * zoom).coerceIn(-limitY, limitY)
        }
        val renderWidth = (width * zoom.roundToInt().coerceIn(1, 3)).coerceAtMost(3000)
        val index = list.firstVisibleItemIndex

        Column(
            Modifier.fillMaxSize()
                .transformable(gestures)
                .graphicsLayer { scaleX = zoom; scaleY = zoom; translationX = shiftX; translationY = shiftY; alpha = brightness.coerceIn(0.3f, 1.5f) },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            PageItem(viewModel, index, renderWidth, colorFilter)
        }

        // Prev / Next buttons at the bottom
        Row(
            Modifier.align(Alignment.BottomCenter).padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(32.dp),
        ) {
            TextButton(enabled = index > 0, onClick = { scope.launch { list.scrollToItem(index - 1) } }) {
                Text("◀ Previous")
            }
            TextButton(enabled = index < count - 1, onClick = { scope.launch { list.scrollToItem(index + 1) } }) {
                Text("Next ▶")
            }
        }
    }
}

@Composable
private fun PageItem(viewModel: PdfViewerViewModel, index: Int, renderWidth: Int, colorFilter: ColorFilter?) {
    val bitmap by produceState<Bitmap?>(null, index, renderWidth) {
        value = withContext(Dispatchers.IO) { viewModel.render(index, renderWidth) }
    }
    val page = bitmap
    if (page == null) {
        Box(Modifier.fillMaxWidth().aspectRatio(0.707f), Alignment.Center) { CircularProgressIndicator() }
    } else {
        Image(
            page.asImageBitmap(), "Page ${index + 1}",
            Modifier.fillMaxWidth().aspectRatio(page.width.toFloat() / page.height),
            colorFilter = colorFilter,
        )
    }
}
