package com.hisabkora.app.ocr

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.hisabkora.app.domain.model.TransactionKind
import com.hisabkora.app.domain.ocr.DefaultReceiptParser
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.Instant
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Tier 2 of the OCR verification: the **real** ML Kit recogniser reading a
 * **real** image file, end to end — only the camera capture step is skipped.
 *
 * The emulator's virtual camera renders a synthetic 3D scene, not a receipt,
 * so ML Kit would find no text there. Feeding the recogniser a file skips
 * exactly one thing (the capture) and exercises everything else: the
 * bundled Latin model, the `InputImage` construction, the `Task` bridge,
 * and the parser's handling of real recognised text.
 *
 * The live camera path is Tier 3 and lives in
 * `docs/real-device-testing.md` — it cannot be automated.
 *
 * The expected values are pinned, not discovered. The fixture is generated
 * by `scripts/make-sample-receipt.py` and is built so that:
 *
 *   - "SHAWARMA HOUSE" is the only plausible header line,
 *   - "2026-07-12" is the only date, in the one format the parser reads
 *     without guessing (ISO),
 *   - "Grand Total 396.00" carries the parser's highest-weighted keyword,
 *     so it beats "Subtotal" and bare numbers.
 *
 * If ML Kit's output drifts, this test fails loudly — which is the point.
 * A test that asserted "some number was found" would prove nothing.
 */
@RunWith(AndroidJUnit4::class)
class OcrRecognitionTest {

    private val parser = DefaultReceiptParser()

    @Test
    fun mlKitReadsTheSampleReceiptAndTheParserExtractsThePinnedFields() {
        val file = copyFixtureToCache()
        val rawText = recognise(file)

        // A recogniser that returns nothing has failed, and the parse
        // assertions below would pass vacuously — so check the text
        // itself first.
        assertTrue(
            "ML Kit found no text in the fixture; recognition is broken, " +
                "so the parse assertions below would be meaningless",
            rawText.isNotBlank(),
        )

        val parsed = parser.parse(rawText, Instant.parse("2026-11-14T12:00:00Z"))

        assertEquals(
            "merchant was '${parsed.merchant}' from raw text:\n$rawText",
            "SHAWARMA HOUSE",
            parsed.merchant,
        )
        assertEquals(
            "amount was ${parsed.amountMinor} from raw text:\n$rawText",
            39_600L,
            parsed.amountMinor,
        )
        assertEquals(
            "date was ${parsed.occurredAt} from raw text:\n$rawText",
            Instant.parse("2026-07-12T00:00:00Z"),
            parsed.occurredAt,
        )
        assertEquals(TransactionKind.EXPENSE, parsed.kind)
    }

    @Test
    fun theFixtureIsPackagedAndReadable() {
        // A missing fixture would make the test above fail for the wrong
        // reason (a FileNotFoundException, not a recognition failure).
        val file = copyFixtureToCache()
        assertTrue("the fixture was not copied", file.exists())
        assertTrue("the fixture is empty", file.length() > 0)
    }

    /**
     * Copies the packaged fixture out of the test APK and into the app's
     * own cache dir.
     *
     * The fixture is shipped in `androidTest/assets` so the test APK
     * carries it — the test must not depend on the repository being
     * reachable from the device. `docs/sample-receipt.png` is the same
     * file, kept there because the documentation references it; the two
     * are kept in step by `scripts/make-sample-receipt.py`.
     *
     * The copy lands in the cache dir because that is the only path the
     * production code has a `FileProvider` for — the test exercises the
     * same file-based path the camera path uses.
     */
    private fun copyFixtureToCache(): File {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val asset = context.assets.open(FIXTURE_ASSET)
        val target = File(context.cacheDir, FIXTURE_ASSET)
        target.outputStream().use { out -> asset.copyTo(out) }
        return target
    }

    /** Runs the bundled ML Kit recogniser over [file], exactly as production does. */
    private fun recognise(file: File): String = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        try {
            val image = InputImage.fromFilePath(context, android.net.Uri.fromFile(file))
            recognizer.process(image).await().text
        } finally {
            recognizer.close()
        }
    }

    private companion object {
        const val FIXTURE_ASSET = "sample-receipt.png"
    }
}

/** Suspends on a GMS `Task`, mirroring how the production code bridges it. */
private suspend fun <T> com.google.android.gms.tasks.Task<T>.await(): T =
    kotlinx.coroutines.suspendCancellableCoroutine { continuation ->
        addOnSuccessListener { if (continuation.isActive) continuation.resume(it) }
        addOnFailureListener {
            if (continuation.isActive) continuation.resumeWithException(it)
        }
        addOnCanceledListener {
            if (continuation.isActive) continuation.cancel(null)
        }
    }
