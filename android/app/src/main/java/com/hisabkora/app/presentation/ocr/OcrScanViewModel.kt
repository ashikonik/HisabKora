package com.hisabkora.app.presentation.ocr

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognizer
import com.hisabkora.app.domain.ocr.ParsedReceipt
import com.hisabkora.app.domain.ocr.ReceiptParser
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import java.time.Clock
import javax.inject.Inject
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Drives the capture screen: take a photo, run OCR, hand the text to the parser.
 *
 * ML Kit is callback-based and not coroutine-native, so [awaitImageText]
 * bridges it with suspendCancellableCoroutine. That keeps the rest of the app on
 * structured concurrency instead of nested callbacks.
 */
@HiltViewModel
class OcrScanViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val recognizer: TextRecognizer,
    private val parser: ReceiptParser,
    private val clock: Clock,
) : ViewModel() {

    private val _state = MutableStateFlow(OcrScanUiState())
    val state: StateFlow<OcrScanUiState> = _state.asStateFlow()

    /**
     * Runs OCR on [uri] and stores the parsed receipt in state.
     *
     * [OcrScanUiState.recognising] tracks the in-flight state so the screen can
     * show progress. An unreadable image resolves to a result with
     * [com.hisabkora.app.domain.ocr.FieldConfidence.NOTHING] rather than an
     * error, because "no text found" is a normal outcome the user can act on,
     * not a failure — the Review screen offers Retake / Enter manually for it.
     */
    fun recognise(uri: Uri) {
        if (_state.value.recognising) return

        _state.update { it.copy(recognising = true, error = null) }

        viewModelScope.launch {
            val result = runCatching {
                val rawText = awaitImageText(uri)
                parser.parse(rawText, clock.instant())
            }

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

    /** Call when the user dismisses the error. */
    fun clearError() = _state.update { it.copy(error = null) }

    /** Call once the screen has navigated away with the result. */
    fun consumeParsed() = _state.update { it.copy(parsed = null) }

    /**
     * Bridges ML Kit's Task-based API to a suspending call.
     *
     * The continuation is cancelled if the ViewModel scope dies mid-recognition,
     * which matters because OCR on a large image can take a noticeable moment.
     */
    private suspend fun awaitImageText(uri: Uri): String =
        suspendCancellableCoroutine { continuation ->
            val image = InputImage.fromFilePath(context, uri)
            recognizer.process(image)
                .addOnSuccessListener { result ->
                    if (continuation.isActive) continuation.resume(result.text)
                }
                .addOnFailureListener { throwable ->
                    if (continuation.isActive) continuation.resumeWithException(throwable)
                }
            continuation.invokeOnCancellation { /* ML Kit owns the task; nothing to release */ }
        }
}

data class OcrScanUiState(
    val recognising: Boolean = false,
    val parsed: ParsedReceipt? = null,
    val error: OcrScanError? = null,
)

sealed interface OcrScanError {
    data class RecognitionFailed(val cause: Throwable) : OcrScanError
}