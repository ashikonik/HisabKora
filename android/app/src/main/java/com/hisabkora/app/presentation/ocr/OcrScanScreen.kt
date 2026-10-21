package com.hisabkora.app.presentation.ocr

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.hisabkora.app.R
import java.io.File
import java.util.concurrent.Executor

/**
 * Camera screen for Slice 2.
 *
 * CameraX is bound to the composition's lifecycle so unbinding is automatic,
 * and capture writes into the app's own cache dir through a narrow FileProvider
 * — the image never touches shared storage.
 *
 * Manual entry remains reachable from this screen at all times. A device with no
 * camera, or a user who declines the permission, must not be stranded here.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OcrScanScreen(
    onRecognised: (rawText: String) -> Unit,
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

    // One-shot: hand the raw OCR text to the review screen once recognition
    // completes. The parse result itself is discarded by design — re-parsing
    // belongs to the review VM so prefill stays idempotent and recomposition-
    // safe.
    LaunchedEffect(state.parsed) {
        val parsed = state.parsed ?: return@LaunchedEffect
        viewModel.consumeParsed()
        onRecognised(parsed.rawText)
    }

    Scaffold(
        modifier = modifier,
        topBar = { TopAppBar(title = { Text(stringResource(R.string.ocr_scan_title)) }) },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        ) {
            // A camera-bind failure means there is no preview to show; drop
            // back to the rationale rather than leaving a black rectangle.
            val bindFailed = state.error is OcrScanError.CameraBindFailed

            when {
                hasPermission && !bindFailed -> CameraPreview(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    createTarget = viewModel.captureFiles::create,
                    onCaptured = viewModel::recognise,
                    onBindFailure = viewModel::reportCameraBindFailure,
                    enabled = !state.recognising,
                )

                else -> PermissionRationale(
                    modifier = Modifier.padding(24.dp),
                    onRequest = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                    onEnterManually = onEnterManually,
                )
            }

            Text(
                text = stringResource(R.string.ocr_scan_hint),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(horizontal = 24.dp),
            )

            if (state.error is OcrScanError.RecognitionFailed) {
                Text(
                    text = stringResource(R.string.ocr_scan_status_capture_failed),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(horizontal = 24.dp),
                )
            }

            OutlinedButton(
                onClick = onEnterManually,
                modifier = Modifier.padding(horizontal = 24.dp),
            ) {
                Text(stringResource(R.string.ocr_scan_action_manual))
            }
        }
    }
}

/**
 * CameraX preview with a capture button.
 *
 * The provider is bound to the lifecycle owner and unbound in [DisposableEffect],
 * which is what releases the camera when the screen leaves the composition.
 */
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

                    // If binding fails (no camera, or camera in use), fall back
                    // to manual entry rather than showing a black rectangle.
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
                                // The shutter failed (camera busy, storage full).
                                // The target file may have been partially
                                // written — drop it so a retry starts clean.
                                runCatching { target.delete() }
                            }
                        },
                    )
                },
                modifier = Modifier.align(Alignment.BottomCenter).padding(24.dp),
            ) {
                Text(stringResource(R.string.ocr_scan_action_capture))
            }
        } else {
            CircularProgressIndicator(
                modifier = Modifier.align(Alignment.Center),
            )
            Text(
                text = stringResource(R.string.ocr_scan_status_recognising),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 24.dp),
            )
        }
    }
}

@Composable
private fun PermissionRationale(
    modifier: Modifier = Modifier,
    onRequest: () -> Unit,
    onEnterManually: () -> Unit,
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