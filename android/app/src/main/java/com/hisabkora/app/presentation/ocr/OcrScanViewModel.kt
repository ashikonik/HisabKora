package com.hisabkora.app.presentation.ocr

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.hisabkora.app.domain.ocr.ParsedReceipt
import com.hisabkora.app.domain.ocr.ReceiptParser
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.Clock
import javax.inject.Inject

@HiltViewModel
class OcrScanViewModel @Inject constructor(
    private val recognizer: ImageTextRecognizer,
    private val parser: ReceiptParser,
    private val clock: Clock,
    private val captureFileStore: CaptureFileStoreBase,
) : ViewModel() {

    private val _state = MutableStateFlow(OcrScanUiState())
    val state: StateFlow<OcrScanUiState> = _state.asStateFlow()

    val captureFiles: CaptureFileStoreBase get() = captureFileStore

    fun onCapturedForPreview(captureFile: File) {
        _state.value.pendingPreviewFile?.let { previous ->
            if (previous != captureFile) captureFileStore.release(previous)
        }
        _state.update { it.copy(pendingPreviewFile = captureFile, error = null) }
    }

    fun onGalleryUriSelected(uri: Uri) {
        if (_state.value.recognising) return
        viewModelScope.launch {
            val copied = withContext(Dispatchers.IO) {
                captureFileStore.copyUriToTemp(uri)
            }
            if (copied == null) {
                _state.update {
                    it.copy(
                        error = OcrScanError.CaptureFailed(
                            IllegalStateException("Could not read selected image"),
                        ),
                    )
                }
            } else {
                onCapturedForPreview(copied)
            }
        }
    }

    fun discardPreview() {
        _state.value.pendingPreviewFile?.let { captureFileStore.release(it) }
        _state.update { it.copy(pendingPreviewFile = null) }
    }

    fun scanPendingPreview() {
        val file = _state.value.pendingPreviewFile ?: return
        _state.update { it.copy(pendingPreviewFile = null) }
        recognise(file)
    }

    fun recognise(captureFile: File) {
        if (_state.value.recognising) return

        _state.update { it.copy(recognising = true, error = null) }

        viewModelScope.launch {
            var stagedPath: String? = null
            val result = runCatching {
                val rawText = recognizer.recognise(captureFile)
                stagedPath = captureFileStore.stageForReview(captureFile)
                parser.parse(rawText, clock.instant())
            }

            captureFileStore.release(captureFile)

            _state.update { current ->
                result.fold(
                    onSuccess = { parsed ->
                        current.copy(
                            recognising = false,
                            parsed = parsed,
                            stagedReceiptPath = stagedPath,
                            error = null,
                        )
                    },
                    onFailure = { throwable ->
                        captureFileStore.discardStaged(stagedPath)
                        current.copy(
                            recognising = false,
                            parsed = null,
                            stagedReceiptPath = null,
                            error = OcrScanError.RecognitionFailed(throwable),
                        )
                    },
                )
            }
        }
    }

    fun reportCameraBindFailure(cause: Throwable) {
        _state.update {
            it.copy(error = OcrScanError.CameraBindFailed(cause))
        }
    }

    fun reportCaptureFailure(cause: Throwable) {
        _state.update {
            it.copy(error = OcrScanError.CaptureFailed(cause))
        }
    }

    fun clearError() = _state.update { it.copy(error = null) }

    fun consumeParsed() = _state.update { it.copy(parsed = null, stagedReceiptPath = null) }
}

data class OcrScanUiState(
    val recognising: Boolean = false,
    val pendingPreviewFile: File? = null,
    val parsed: ParsedReceipt? = null,
    val stagedReceiptPath: String? = null,
    val error: OcrScanError? = null,
)

sealed interface OcrScanError {
    data class RecognitionFailed(val cause: Throwable) : OcrScanError
    data class CameraBindFailed(val cause: Throwable) : OcrScanError
    data class CaptureFailed(val cause: Throwable) : OcrScanError
}
