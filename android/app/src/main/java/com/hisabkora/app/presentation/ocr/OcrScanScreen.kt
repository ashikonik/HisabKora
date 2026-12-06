package com.hisabkora.app.presentation.ocr

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.hisabkora.app.R
import com.hisabkora.app.presentation.util.BitmapLoader
import java.io.File
import java.util.concurrent.Executor

private val ScannerBg = Color(0xFF0E130F)
private val ScannerMint = Color(0xFFA6F2C2)
private val ScannerPill = Color(0xFFDDE5DB)
private val ScannerTextMuted = Color(0xFFC0C9BE)
private val ScannerSeed = Color(0xFF1F6F3F)

@Composable
fun OcrScanScreen(
    onRecognised: (rawText: String, stagedReceiptPath: String?) -> Unit,
    onEnterManually: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: OcrScanViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val backDispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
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

    var captureAction by remember { mutableStateOf<(() -> Unit)?>(null) }

    Scaffold(
        modifier = modifier,
        contentWindowInsets = WindowInsets(0),
        containerColor = ScannerBg,
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // M3 Top header: circle × + "Scan receipt"
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(ScannerPill)
                        .clickable {
                            viewModel.discardPreview()
                            backDispatcher?.onBackPressed()
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = stringResource(R.string.action_back),
                        tint = Color(0xFF191D19),
                        modifier = Modifier.size(18.dp),
                    )
                }
                Text(
                    text = stringResource(R.string.ocr_scan_title),
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                )
            }

            // On-device privacy pill + align instruction matching M3
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Surface(
                    color = ScannerPill,
                    shape = RoundedCornerShape(999.dp),
                ) {
                    Text(
                        text = stringResource(R.string.ocr_scan_privacy_badge),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = ScannerSeed,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                    )
                }
                Text(
                    text = "Align all four corners of the receipt",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White,
                )
            }

            val previewFile = state.pendingPreviewFile
            val bindFailed = state.error is OcrScanError.CameraBindFailed

            when {
                previewFile != null -> ImagePreviewPane(
                    file = previewFile,
                    onRetake = viewModel::discardPreview,
                    onScan = viewModel::scanPendingPreview,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                )

                hasPermission && !bindFailed -> {
                    Surface(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        shape = RoundedCornerShape(20.dp),
                        color = Color(0xFF171E18),
                        border = BorderStroke(2.dp, ScannerMint),
                    ) {
                        CameraPreview(
                            createTarget = viewModel.captureFiles::create,
                            onCaptured = viewModel::onCapturedForPreview,
                            onCaptureFailure = viewModel::reportCaptureFailure,
                            onBindFailure = viewModel::reportCameraBindFailure,
                            onCaptureActionReady = { trigger -> captureAction = trigger },
                            modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(20.dp)),
                        )
                    }
                }

                else -> PermissionRationale(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    onRequest = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                    onOpenSettings = {
                        context.startActivity(
                            Intent(
                                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.fromParts("package", context.packageName, null),
                            ),
                        )
                    },
                )
            }

            if (state.recognising) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CircularProgressIndicator(
                        color = ScannerMint,
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.5.dp,
                    )
                    Text(
                        text = stringResource(R.string.ocr_scan_status_recognising),
                        style = MaterialTheme.typography.bodyMedium,
                        color = ScannerMint,
                    )
                }
            } else {
                Text(
                    text = "Good light helps. Avoid glare and folded edges.",
                    style = MaterialTheme.typography.labelMedium,
                    color = ScannerTextMuted,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            when (state.error) {
                is OcrScanError.RecognitionFailed,
                is OcrScanError.CaptureFailed, -> Text(
                    text = stringResource(R.string.ocr_scan_status_capture_failed),
                    color = Color(0xFFF2B8B5),
                    style = MaterialTheme.typography.bodySmall,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
                is OcrScanError.CameraBindFailed -> Text(
                    text = stringResource(R.string.ocr_scan_permission_denied),
                    color = Color(0xFFF2B8B5),
                    style = MaterialTheme.typography.bodySmall,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
                null -> Unit
            }

            // Bottom 3-button dock matching M3: [ Gallery ]  ( o )  [ Enter manually ]
            if (previewFile == null) {
                val captureLabel = stringResource(R.string.ocr_scan_action_capture)
                Row(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Button(
                        onClick = {
                            galleryLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                            )
                        },
                        enabled = !state.recognising,
                        shape = RoundedCornerShape(999.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ScannerPill,
                            contentColor = Color(0xFF191D19),
                        ),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 12.dp),
                        modifier = Modifier.weight(1f).height(50.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.ocr_scan_action_gallery),
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    Button(
                        onClick = { captureAction?.invoke() },
                        enabled = hasPermission && !bindFailed && !state.recognising && captureAction != null,
                        shape = RoundedCornerShape(999.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ScannerSeed,
                            contentColor = Color.White,
                        ),
                        contentPadding = PaddingValues(0.dp),
                        modifier = Modifier
                            .weight(0.95f)
                            .height(50.dp)
                            .semantics { contentDescription = captureLabel },
                    ) {
                        Box(
                            modifier = Modifier
                                .size(18.dp)
                                .clip(CircleShape)
                                .background(Color.White),
                        )
                    }

                    Button(
                        onClick = {
                            viewModel.discardPreview()
                            onEnterManually()
                        },
                        shape = RoundedCornerShape(999.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ScannerPill,
                            contentColor = Color(0xFF191D19),
                        ),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 12.dp),
                        modifier = Modifier.weight(1.1f).height(50.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.ocr_scan_action_manual),
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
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
    val bitmap by produceState<Bitmap?>(initialValue = null, file.absolutePath) {
        value = BitmapLoader.loadSampled(file.absolutePath, maxDimensionPx = 1440)
    }

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Surface(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            color = Color(0xFF171E18),
            border = BorderStroke(1.5.dp, ScannerMint),
        ) {
            Box(
                modifier = Modifier.fillMaxSize().padding(8.dp),
                contentAlignment = Alignment.Center,
            ) {
                val loaded = bitmap
                if (loaded != null) {
                    Image(
                        bitmap = loaded.asImageBitmap(),
                        contentDescription = stringResource(R.string.ocr_scan_preview_desc),
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(12.dp)),
                    )
                } else {
                    CircularProgressIndicator(color = ScannerMint)
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Button(
                onClick = onRetake,
                shape = RoundedCornerShape(999.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = ScannerPill,
                    contentColor = Color(0xFF191D19),
                ),
                modifier = Modifier.weight(1f).height(48.dp),
            ) {
                Text(stringResource(R.string.ocr_scan_action_recapture), fontWeight = FontWeight.SemiBold)
            }
            Button(
                onClick = onScan,
                shape = RoundedCornerShape(999.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = ScannerSeed,
                    contentColor = Color.White,
                ),
                modifier = Modifier.weight(1f).height(48.dp),
            ) {
                Text(stringResource(R.string.ocr_scan_action_scan_now), fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun CameraPreview(
    createTarget: () -> File,
    onCaptured: (File) -> Unit,
    onCaptureFailure: (Throwable) -> Unit,
    onBindFailure: (Throwable) -> Unit,
    onCaptureActionReady: (() -> Unit) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val executor: Executor = ContextCompat.getMainExecutor(context)

    var imageCapture by remember { mutableStateOf<ImageCapture?>(null) }

    LaunchedEffect(imageCapture) {
        val capture = imageCapture
        onCaptureActionReady {
            if (capture == null) return@onCaptureActionReady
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
                        onCaptureFailure(exception)
                    }
                },
            )
        }
    }

    AndroidView(
        modifier = modifier,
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
}

@Composable
private fun PermissionRationale(
    modifier: Modifier = Modifier,
    onRequest: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(20.dp),
        color = Color(0xFF171E18),
        border = BorderStroke(1.dp, ScannerMint.copy(alpha = 0.4f)),
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = stringResource(R.string.ocr_scan_permission_rationale),
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White,
                textAlign = TextAlign.Center,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(
                    onClick = onRequest,
                    shape = RoundedCornerShape(999.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = ScannerSeed, contentColor = Color.White),
                ) {
                    Text(stringResource(R.string.ocr_scan_action_capture))
                }
                Button(
                    onClick = onOpenSettings,
                    shape = RoundedCornerShape(999.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = ScannerPill, contentColor = Color(0xFF191D19)),
                ) {
                    Text(stringResource(R.string.ocr_scan_action_settings))
                }
            }
            Text(
                text = stringResource(R.string.ocr_scan_permission_denied),
                style = MaterialTheme.typography.bodySmall,
                color = ScannerTextMuted,
                textAlign = TextAlign.Center,
            )
        }
    }
}
