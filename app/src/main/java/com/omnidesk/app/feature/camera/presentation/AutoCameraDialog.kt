package com.omnidesk.app.feature.camera.presentation

import android.util.Size
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.view.CameraController
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.omnidesk.app.feature.camera.domain.AutoCaptureDetector
import com.omnidesk.app.feature.camera.domain.CaptureState
import java.io.File
import java.util.concurrent.Executors

private const val GRID = 48

/** Samples the brightness plane down to a small square grid. */
private fun ImageProxy.sample(): IntArray {
    val plane = planes[0]
    val buffer = plane.buffer
    return IntArray(GRID * GRID) { i ->
        val x = (i % GRID) * (width - 1) / (GRID - 1)
        val y = (i / GRID) * (height - 1) / (GRID - 1)
        buffer.get(y * plane.rowStride + x * plane.pixelStride).toInt() and 0xFF
    }
}

/** Full-screen camera that takes a maximum-quality photo by itself once the page is held still. */
@Composable
fun AutoCameraDialog(newFile: () -> File, onPhoto: (String) -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    var auto by remember { mutableStateOf(true) }
    var torch by remember { mutableStateOf(false) }
    var hint by remember { mutableStateOf("Point at the document") }
    var progress by remember { mutableStateOf(0f) }
    var taken by remember { mutableStateOf(0) }
    var saving by remember { mutableStateOf(false) }
    val autoNow by rememberUpdatedState(auto)

    val controller = remember {
        LifecycleCameraController(context).apply {
            setEnabledUseCases(CameraController.IMAGE_CAPTURE or CameraController.IMAGE_ANALYSIS)
            imageCaptureMode = ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY
            imageCaptureResolutionSelector = ResolutionSelector.Builder()
                .setAllowedResolutionMode(ResolutionSelector.PREFER_HIGHER_RESOLUTION_OVER_CAPTURE_RATE)
                .setResolutionStrategy(ResolutionStrategy.HIGHEST_AVAILABLE_STRATEGY)
                .build()
            imageAnalysisBackpressureStrategy = ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST
            imageAnalysisResolutionSelector = ResolutionSelector.Builder()
                .setResolutionStrategy(
                    ResolutionStrategy(Size(640, 480), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER)
                )
                .build()
        }
    }
    val mainExecutor = remember { ContextCompat.getMainExecutor(context) }

    fun shoot() {
        if (saving) return
        saving = true
        val file = newFile()
        controller.takePicture(
            ImageCapture.OutputFileOptions.Builder(file).build(),
            mainExecutor,
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(results: ImageCapture.OutputFileResults) {
                    saving = false
                    taken++
                    onPhoto(file.path)
                }

                override fun onError(exception: ImageCaptureException) {
                    saving = false
                    hint = "Could not take the photo"
                }
            },
        )
    }

    DisposableEffect(owner) {
        val analysis = Executors.newSingleThreadExecutor()
        val detector = AutoCaptureDetector(GRID)
        var frames = 0
        controller.setImageAnalysisAnalyzer(analysis) { image ->
            val frame = image.use { it.sample() }
            // Check about five times a second.
            if (++frames % 6 == 0) {
                val state = detector.feed(frame)
                val level = detector.progress
                mainExecutor.execute {
                    if (!autoNow) {
                        hint = "Tap Capture when ready"
                        progress = 0f
                        return@execute
                    }
                    progress = level
                    hint = when (state) {
                        CaptureState.TOO_DARK -> "Too dark: add light or turn on the torch"
                        CaptureState.MOVING -> "Hold still"
                        CaptureState.NOT_SHARP -> "Move closer and tap to focus"
                        CaptureState.HOLDING -> "Keep holding…"
                        CaptureState.CAPTURE -> "Captured"
                        CaptureState.WAITING_FOR_NEW_PAGE -> "Change the page for the next photo"
                    }
                    if (state == CaptureState.CAPTURE) shoot()
                }
            }
        }
        controller.bindToLifecycle(owner)
        onDispose {
            controller.clearImageAnalysisAnalyzer()
            controller.unbind()
            analysis.shutdown()
        }
    }

    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            AndroidView(
                factory = {
                    PreviewView(it).apply {
                        implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                        scaleType = PreviewView.ScaleType.FIT_CENTER
                        this.controller = controller
                    }
                },
                modifier = Modifier.fillMaxSize(),
            )
            Column(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                    .background(Color(0xB0000000)).navigationBarsPadding().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(hint, color = Color.White)
                LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    FilterChip(auto, { auto = !auto }, { Text("Auto", color = if (auto) Color.Unspecified else Color.White) })
                    Button(onClick = ::shoot, enabled = !saving) { Text("Capture") }
                    FilterChip(torch, {
                        torch = !torch
                        controller.enableTorch(torch)
                    }, { Text("Torch", color = if (torch) Color.Unspecified else Color.White) })
                }
                TextButton(onClick = onClose) { Text("Done ($taken)", color = Color.White) }
            }
        }
    }
}
