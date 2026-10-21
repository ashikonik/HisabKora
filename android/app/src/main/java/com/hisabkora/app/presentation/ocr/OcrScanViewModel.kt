package com.hisabkora.app.presentation.ocr

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.hisabkora.app.domain.ocr.ParsedReceipt
import com.hisabkora.app.domain.ocr.ReceiptParser
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.time.Clock
import javax.inject.Inject

/**
 * Drives the capture screen: take a photo, run OCR, hand the text to the parser.
 *
 * Everything Android-specific — building the [InputImage], bridging ML Kit's
 * Task API — lives behind [ImageTextRecognizer], so this class is a plain
 * coroutine pipeline that can be tested on the JVM.
 */
@HiltViewModel
class OcrScanViewModel @Inject constructor(
    private val recognizer: ImageTextRecognizer,
    private val parser: ReceiptParser,
    private val clock: Clock,
    private val captureFileStore: CaptureFileStoreBase,
) : ViewModel() {

    private val _state = MutableStateFlow(OcrScanUiState())
    val state: StateFlow<OcrScanUiState> = _state.asStateFlow()

    /**
     * Exposed so the screen can hand CameraX a fresh, uniquely-named target
     * for each shutter press. The VM releases the file once OCR completes.
     */
    val captureFiles: CaptureFileStoreBase get() = captureFileStore

    /**
     * Runs OCR on [captureFile] and stores the parsed receipt in state.
     *
     * An unreadable image resolves to a result with
     * [com.hisabkora.app.domain.ocr.FieldConfidence.NOTHING] rather than an
     * error, because "no text found" is a normal outcome the user can act on,
     * not a failure — the Review screen offers Retake / Enter manually for it.
     *
     * The capture file is deleted once recognition finishes, success or
     * failure. Leaving them behind is what made the app crash on the Nth
     * capture: every retake stacked another JPEG into cache until the heap
     * died.
     */
    fun recognise(captureFile: File) {
        if (_state.value.recognising) return

        _state.update { it.copy(recognising = true, error = null) }

        viewModelScope.launch {
            val result = runCatching {
                val rawText = recognizer.recognise(captureFile)
                parser.parse(rawText, clock.instant())
            }

            // Always release the file. A recognition failure still leaves the
            // JPEG on disk, and skipping cleanup on the error path is exactly
            // how the cache filled up.
            captureFileStore.release(captureFile)

            _state.update { current ->
                result.fold(
                    onSuccess = { parsed ->
                        current.copy(recognising = false, parsed = parsed, error = null)
                    },
                    onFailure = { throwable ->
                        current.copy(
                            recognising = false,
                            parsed = null,
                            error = OcrScanError.RecognitionFailed(throwable),
                        )
                    },
                )
            }
        }
    }

    /**
     * Reports that the camera could not be bound (no camera, camera in use,
     * hardware error). Tracked separately from OCR failures because it is
     * actionable in a different way — the user may want to free the camera
     * or fall back to manual entry.
     */
    fun reportCameraBindFailure(cause: Throwable) {
        _state.update {
            it.copy(error = OcrScanError.CameraBindFailed(cause))
        }
    }

    /** Call when the user dismisses the error. */
    fun clearError() = _state.update { it.copy(error = null) }

    /** Call once the screen has navigated away with the result. */
    fun consumeParsed() = _state.update { it.copy(parsed = null) }
}

data class OcrScanUiState(
    val recognising: Boolean = false,
    val parsed: ParsedReceipt? = null,
    val error: OcrScanError? = null,
)

sealed interface OcrScanError {
    data class RecognitionFailed(val cause: Throwable) : OcrScanError
    data class CameraBindFailed(val cause: Throwable) : OcrScanError
}