package com.hisabkora.app.presentation.ocr

import android.content.Context
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognizer
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Indirection over ML Kit's [TextRecognizer] so the scan VM can be unit-tested
 * without booting the native model or holding a Context.
 *
 * Why an interface: `TextRecognizer` is a final class shipped by Play Services
 * with no constructor we can stub cheaply, and `process()` returns a GMS `Task`
 * that needs Android's main looper. Driving it in a JVM unit test is more
 * ceremony than the production code warrants, so we move the seam here and
 * pay for it once.
 */
fun interface ImageTextRecognizer {
    /**
     * Runs OCR on a file on disk and returns the recognised plain text.
     *
     * The contract is *total*: a model failure is propagated as a thrown
     * exception, the same way ML Kit surfaces it.
     */
    suspend fun recognise(file: File): String
}

/**
 * Builds an [InputImage] from a capture file. Required as an indirection so
 * the VM does not depend on a [Context] (which is needed by
 * `InputImage.fromFilePath`) and can therefore be unit-tested on the JVM.
 */
fun interface CaptureImageLoader {
    fun load(file: File): InputImage
}

/**
 * Production wrapper around the bundled Latin-script ML Kit text recognizer.
 *
 * Centralising this here means the view model stays free of GMS types and
 * ML Kit's callback-flavoured Task API lives in exactly one place.
 */
@Singleton
class MlKitImageTextRecognizer @Inject constructor(
    private val recognizer: TextRecognizer,
    private val imageLoader: CaptureImageLoader,
) : ImageTextRecognizer {
    override suspend fun recognise(file: File): String =
        suspendCancellableCoroutine { continuation ->
            val image = imageLoader.load(file)
            recognizer.process(image)
                .addOnSuccessListener { result ->
                    if (continuation.isActive) continuation.resume(result.text)
                }
                .addOnFailureListener { throwable ->
                    if (continuation.isActive) continuation.resumeWithException(throwable)
                }
        }
}

/**
 * Production [CaptureImageLoader]: builds an ML Kit [InputImage] from a file
 * path via the application context. ML Kit exposes both
 * `fromFilePath(Context, Uri)` (preferred for FileProvider URIs) and
 * `fromFilePath(String)`; we use the latter to avoid round-tripping the
 * capture path through a URI twice.
 */
@Singleton
class ContextCaptureImageLoader @Inject constructor(
    @ApplicationContext private val context: Context,
) : CaptureImageLoader {
    override fun load(file: File): InputImage =
        InputImage.fromFilePath(context, android.net.Uri.fromFile(file))
}
