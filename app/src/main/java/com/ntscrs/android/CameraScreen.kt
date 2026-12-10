/* SPDX-License-Identifier: GPL-2.0-or-later */
package com.ntscrs.android

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Matrix
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong

@Composable
fun CameraScreen(
    vm: EditorViewModel,
    engine: NtscEngine,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var granted by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
    }
    var showSettings by remember { mutableStateOf(false) }
    var cameraError by remember { mutableStateOf<String?>(null) }
    var processedFrame by remember { mutableStateOf<Bitmap?>(null) }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        granted = it
        if (!it) cameraError = "Camera permission is required for live preview."
    }

    LaunchedEffect(Unit) {
        if (!granted) permissionLauncher.launch(Manifest.permission.CAMERA)
    }

    Box(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color.Black)) {
        if (granted) {
            val previewView = remember {
                PreviewView(context).apply {
                    scaleType = PreviewView.ScaleType.FILL_CENTER
                    implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                }
            }
            AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())
            DisposableEffect(previewView, lifecycleOwner, engine) {
                val executor = Executors.newSingleThreadExecutor()
                val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
                var provider: ProcessCameraProvider? = null
                var disposed = false
                cameraProviderFuture.addListener({
                    if (disposed) return@addListener
                    try {
                        provider = cameraProviderFuture.get()
                        val preview = Preview.Builder().build().also {
                            it.setSurfaceProvider(previewView.surfaceProvider)
                        }
                        val analyzer = ImageAnalysis.Builder()
                            .setTargetResolution(android.util.Size(640, 480))
                            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                            .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
                            .build()
                        val lastFrameAt = AtomicLong(0L)
                        analyzer.setAnalyzer(executor) { image ->
                            try {
                                val now = android.os.SystemClock.elapsedRealtime()
                                if (now - lastFrameAt.get() < 65L) return@setAnalyzer
                                lastFrameAt.set(now)
                                val frame = imageProxyToRgba(image) ?: return@setAnalyzer
                                val (frameWidth, frameHeight, rgba) = frame
                                val settings = vm.settingsJson.value
                                if (settings.isEmpty()) return@setAnalyzer
                                if (vm.effectEnabled.value) {
                                    val code = engine.processRgba(
                                        frameWidth, frameHeight, (now / 65L).toInt(),
                                        1f, 1f, settings, vm.easy.value, rgba
                                    )
                                    if (code != NtscBridge.OK) {
                                        cameraError = NtscBridge.errorMessage(code)
                                        return@setAnalyzer
                                    }
                                }
                                val bitmap = rgbaToBitmap(frameWidth, frameHeight, rgba)
                                val rotation = image.imageInfo.rotationDegrees
                                val display = if (rotation == 0) bitmap else {
                                    val matrix = Matrix().apply { postRotate(rotation.toFloat()) }
                                    Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
                                        .also { if (it !== bitmap) bitmap.recycle() }
                                }
                                processedFrame = display
                            } catch (e: Exception) {
                                cameraError = e.message ?: "Camera frame processing failed"
                            } finally {
                                image.close()
                            }
                        }
                        provider?.unbindAll()
                        provider?.bindToLifecycle(
                            lifecycleOwner,
                            CameraSelector.DEFAULT_BACK_CAMERA,
                            preview,
                            analyzer
                        )
                    } catch (e: Exception) {
                        cameraError = e.message ?: "Unable to start camera"
                    }
                }, ContextCompat.getMainExecutor(context))
                onDispose {
                    disposed = true
                    try { provider?.unbindAll() } catch (_: Exception) {}
                    executor.shutdown()
                }
            }
            processedFrame?.let { frame ->
                Image(
                    bitmap = frame.asImageBitmap(),
                    contentDescription = "Live NTSC processed camera preview",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        Column(
            Modifier.align(Alignment.TopStart).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text("LIVE CAMERA", color = androidx.compose.ui.graphics.Color.White, style = MaterialTheme.typography.labelLarge)
            cameraError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        }
        Row(
            Modifier.align(Alignment.BottomCenter).padding(18.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedButton(onClick = onBack) { Text("Back") }
            Button(onClick = { showSettings = true }) { Text("Effect settings") }
            OutlinedButton(onClick = { vm.setEffectEnabledForCamera(!vm.effectEnabled.value) }) {
                Text(if (vm.effectEnabled.value) "Effect: On" else "Effect: Off")
            }
        }
    }

    if (showSettings) {
        val descriptors by vm.descriptors.collectAsState()
        val settings by vm.settingsJson.collectAsState()
        AlertDialog(
            onDismissRequest = { showSettings = false },
            title = { Text("Live effect settings") },
            text = {
                Column(Modifier.width(560.dp).fillMaxHeight(0.72f)) {
                    SettingsListUi(descriptors, settings) { name, value ->
                        vm.updateValueForCamera(name, value)
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showSettings = false }) { Text("Done") } },
            dismissButton = { TextButton(onClick = { vm.resetSettings() }) { Text("Reset") } }
        )
    }
}


private fun imageProxyToRgba(image: ImageProxy): Triple<Int, Int, ByteArray>? {
    val plane = image.planes.firstOrNull() ?: return null
    val buffer = plane.buffer.duplicate()
    val rowStride = plane.rowStride
    val pixelStride = plane.pixelStride
    val baseOffset = buffer.position()
    val crop = image.cropRect
    val width = crop.width()
    val height = crop.height()
    if (width <= 0 || height <= 0 || pixelStride < 4) return null
    val out = ByteArray(width * height * 4)
    for (y in 0 until height) {
        val rowStart = baseOffset + (crop.top + y) * rowStride + crop.left * pixelStride
        for (x in 0 until width) {
            val src = rowStart + x * pixelStride
            if (src + 3 >= buffer.limit()) return null
            val dst = (y * width + x) * 4
            // CameraX RGBA_8888 plane is byte-ordered A, R, G, B.
            // The JNI bridge expects R, G, B, A.
            out[dst] = buffer.get(src + 1)
            out[dst + 1] = buffer.get(src + 2)
            out[dst + 2] = buffer.get(src + 3)
            out[dst + 3] = buffer.get(src)
        }
    }
    return Triple(width, height, out)
}
