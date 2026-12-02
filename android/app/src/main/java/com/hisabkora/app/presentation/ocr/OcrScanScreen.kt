package com.hisabkora.app.presentation.ocr

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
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
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.hisabkora.app.R
import java.io.File
import java.util.concurrent.Executor

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OcrScanScreen(
    onRecognised: (rawText: String, stagedReceiptPath: String?) -> Unit,
    onEnterManually: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: OcrScanViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val state by viewModel.state.collectAsStateWithLifecycle()

    var hasPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED,
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
        onResult = { granted -> hasPermission = granted },
    )

    val galleryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
        onResult = { uri ->
            if (uri != null) {
                viewModel.onGalleryUriSelected(uri)
            }
        },
    )

    LaunchedEffect(state.parsed) {
        val parsed = state.parsed ?: return@LaunchedEffect
        val stagedPath = state.stagedReceiptPath
        viewModel.consumeParsed()
        onRecognised(parsed.rawText, stagedPath)
    }

    Scaffold(
        modifier = modifier,
        topBar = { TopAppBar(title = { Text(stringResource(R.string.ocr_scan_title)) }) },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        ) {
            val previewFile = state.pendingPreviewFile
            val bindFailed = state.error is OcrScanError.CameraBindFailed

            when {
                previewFile != null -> ImagePreviewPane(
                    file = previewFile,
                    onRetake = viewModel::discardPreview,
                    onScan = viewModel::scanPendingPreview,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                )

                hasPermission && !bindFailed -> CameraPreview(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    createTarget = viewModel.captureFiles::create,
                    onCaptured = viewModel::onCapturedForPreview,
                    onBindFailure = viewModel::reportCameraBindFailure,
                    enabled = !state.recognising,
                )

                else -> PermissionRationale(
                    modifier = Modifier.weight(1f).padding(24.dp),
                    onRequest = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                )
            }

            if (state.recognising) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CircularProgressIndicator()
                    Text(
                        text = stringResource(R.string.ocr_scan_status_recognising),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }

            if (state.error is OcrScanError.RecognitionFailed) {
                Text(
                    text = stringResource(R.string.ocr_scan_status_capture_failed),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(horizontal = 24.dp),
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = {
                        galleryLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                        )
                    },
                    enabled = !state.recognising,
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(imageVector = Icons.Filled.PhotoLibrary, contentDescription = null)
                    Text("  ${stringResource(R.string.ocr_scan_action_gallery)}")
                }
                OutlinedButton(
                    onClick = {
                        viewModel.discardPreview()
                        onEnterManually()
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Text(stringResource(R.string.ocr_scan_action_manual))
                }
            }
        }
    }
}

@Composable
private fun ImagePreviewPane(
    file: File,
    onRetake: () -> Unit,
    onScan: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val bitmap = remember(file.absolutePath) {
        runCatching { BitmapFactory.decodeFile(file.absolutePath) }.getOrNull()
    }

    Column(
        modifier = modifier.padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentAlignment = Alignment.Center,
        ) {
            if (bitmap != null) {
                Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = stringResource(R.string.ocr_scan_preview_desc),
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Text(stringResource(R.string.ocr_scan_status_capture_failed))
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OutlinedButton(onClick = onRetake, modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.ocr_scan_action_recapture))
            }
            Button(onClick = onScan, modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.ocr_scan_action_scan_now))
            }
        }
    }
}

@Composable
private fun CameraPreview(
    createTarget: () -> File,
    onCaptured: (File) -> Unit,
    onBindFailure: (Throwable) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val executor: Executor = ContextCompat.getMainExecutor(context)

    var imageCapture by remember { mutableStateOf<ImageCapture?>(null) }

    Box(modifier = modifier) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                val previewView = PreviewView(ctx).apply {
                    scaleType = PreviewView.ScaleType.FILL_CENTER
                }

                val providerFuture = ProcessCameraProvider.getInstance(ctx)
                providerFuture.addListener({
                    val provider = providerFuture.get()
                    val preview = Preview.Builder().build().also {
                        it.surfaceProvider = previewView.surfaceProvider
                    }
                    val capture = ImageCapture.Builder()
                        .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                        .build()

                    runCatching {
                        provider.unbindAll()
                        provider.bindToLifecycle(
                            lifecycleOwner,
                            CameraSelector.DEFAULT_BACK_CAMERA,
                            preview,
                            capture,
                        )
                    }.onSuccess {
                        imageCapture = capture
                    }.onFailure(onBindFailure)
                }, executor)

                previewView
            },
        )

        if (enabled) {
            Button(
                onClick = {
                    val capture = imageCapture ?: return@Button
                    val target = createTarget()
                    val options = ImageCapture.OutputFileOptions.Builder(target).build()
                    capture.takePicture(
                        options,
                        executor,
                        object : ImageCapture.OnImageSavedCallback {
                            override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                                onCaptured(target)
                            }

                            override fun onError(exception: ImageCaptureException) {
                                runCatching { target.delete() }
                            }
                        },
                    )
                },
                modifier = Modifier.align(Alignment.BottomCenter).padding(24.dp),
            ) {
                Text(stringResource(R.string.ocr_scan_action_capture))
            }
        }
    }
}

@Composable
private fun PermissionRationale(
    modifier: Modifier = Modifier,
    onRequest: () -> Unit,
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            text = stringResource(R.string.ocr_scan_permission_rationale),
            style = MaterialTheme.typography.bodyMedium,
        )
        Button(onClick = onRequest) {
            Text(stringResource(R.string.ocr_scan_action_capture))
        }
        Text(
            text = stringResource(R.string.ocr_scan_permission_denied),
            style = MaterialTheme.typography.bodySmall,
        )
    }
}
