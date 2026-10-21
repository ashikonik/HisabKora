package com.hisabkora.app.presentation.ocr

import com.hisabkora.app.domain.ocr.Confidence
import com.hisabkora.app.domain.ocr.FieldConfidence
import com.hisabkora.app.domain.ocr.ParsedReceipt
import com.hisabkora.app.domain.ocr.ReceiptParser
import com.hisabkora.app.domain.model.TransactionKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

/**
 * The regression these tests exist for: the app crashed after a handful of
 * captures because every capture leaked its JPEG into `cacheDir/receipts/`
 * and nothing ever deleted them. A long retake loop exhausted the heap.
 */
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class OcrScanViewModelTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var recognizer: FakeImageTextRecognizer
    private lateinit var parser: FakeReceiptParser
    private lateinit var store: RecordingCaptureFileStore
    private lateinit var viewModel: OcrScanViewModel
    private val testDispatcher: TestDispatcher = StandardTestDispatcher()
    private val fixedInstant = Instant.parse("2026-10-21T12:00:00Z")
    private val fixedClock: Clock = Clock.fixed(fixedInstant, ZoneOffset.UTC)

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        recognizer = FakeImageTextRecognizer()
        parser = FakeReceiptParser()
        store = RecordingCaptureFileStore(tempFolder.newFolder("receipts"))
        viewModel = OcrScanViewModel(recognizer, parser, fixedClock, store)
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun captureFile(): File =
        File(tempFolder.newFolder(), "receipt-${System.nanoTime()}.jpg").apply { writeText("jpeg bytes") }

    // ------------------------------------------------------- file lifecycle

    @Test
    fun `the capture file is deleted after a successful recognition`() = runTest(testDispatcher) {
        val file = captureFile()

        viewModel.recognise(file)
        advanceUntilIdle()

        assertTrue("file must be released on success", store.released.contains(file))
    }

    @Test
    fun `the capture file is deleted after a failed recognition`() = runTest(testDispatcher) {
        val file = captureFile()
        recognizer.failure = IllegalStateException("model unavailable")

        viewModel.recognise(file)
        advanceUntilIdle()

        assertTrue(
            "file must be released on failure too — this is the path that leaked",
            store.released.contains(file),
        )
    }

    @Test
    fun `repeated captures do not accumulate files`() = runTest(testDispatcher) {
        // The crash scenario, exactly: capture, recognise, repeat.
        repeat(20) {
            val file = File(store.dir, "receipt-$it.jpg").apply { writeText("jpeg bytes") }
            viewModel.recognise(file)
            advanceUntilIdle()
        }

        val remaining = store.dir.listFiles()!!.size
        assertEquals("no capture may survive its recognition", 0, remaining)
    }

    // ------------------------------------------------------------- outcomes

    @Test
    fun `a successful recognition exposes the parsed receipt`() = runTest(testDispatcher) {
        parser.result = parsedReceipt()

        viewModel.recognise(captureFile())
        advanceUntilIdle()

        val state = viewModel.state.value
        assertFalse(state.recognising)
        assertNotNull(state.parsed)
        assertEquals("SHAWARMA HOUSE", state.parsed!!.merchant)
        assertNull(state.error)
    }

    @Test
    fun `a failed recognition surfaces RecognitionFailed and clears recognising`() = runTest(testDispatcher) {
        recognizer.failure = RuntimeException("boom")

        viewModel.recognise(captureFile())
        advanceUntilIdle()

        val state = viewModel.state.value
        assertFalse(state.recognising)
        assertNull(state.parsed)
        assertTrue(state.error is OcrScanError.RecognitionFailed)
    }

    @Test
    fun `a second capture while one is in flight is ignored`() = runTest(testDispatcher) {
        // The guard that stops a user spam-tapping the shutter from piling up
        // concurrent recognitions and camera buffers.
        val first = captureFile()
        val second = captureFile()

        viewModel.recognise(first)
        viewModel.recognise(second)
        advanceUntilIdle()

        assertEquals("only the first capture may be recognised", 1, parser.callCount)
        assertFalse(store.released.contains(second))
    }

    @Test
    fun `camera bind failure is reported distinctly from a recognition failure`() = runTest(testDispatcher) {
        viewModel.reportCameraBindFailure(IllegalStateException("camera in use"))

        assertTrue(viewModel.state.value.error is OcrScanError.CameraBindFailed)
    }

    @Test
    fun `clearError wipes the error state`() = runTest(testDispatcher) {
        viewModel.reportCameraBindFailure(IllegalStateException("camera in use"))
        viewModel.clearError()

        assertNull(viewModel.state.value.error)
    }

    @Test
    fun `consumeParsed clears the parsed receipt for navigation`() = runTest(testDispatcher) {
        parser.result = parsedReceipt()
        viewModel.recognise(captureFile())
        advanceUntilIdle()
        assertNotNull(viewModel.state.value.parsed)

        viewModel.consumeParsed()

        assertNull(viewModel.state.value.parsed)
    }

    private fun parsedReceipt() = ParsedReceipt(
        amountMinor = 39600L,
        currency = "BDT",
        merchant = "SHAWARMA HOUSE",
        occurredAt = Instant.parse("2026-07-12T00:00:00Z"),
        rawText = "SHAWARMA HOUSE\nGrand Total 396.00",
        kind = TransactionKind.EXPENSE,
        confidence = FieldConfidence(Confidence.HIGH, Confidence.HIGH, Confidence.HIGH),
    )
}

/** Returns canned text, or throws [failure] when set. */
private class FakeImageTextRecognizer : ImageTextRecognizer {
    var text: String = "SHAWARMA HOUSE\nGrand Total 396.00"
    var failure: Throwable? = null
    var lastFile: File? = null
        private set

    override suspend fun recognise(file: File): String {
        lastFile = file
        failure?.let { throw it }
        return text
    }
}

private class FakeReceiptParser : ReceiptParser {
    var result: ParsedReceipt = ParsedReceipt(
        amountMinor = 100,
        currency = "BDT",
        merchant = null,
        occurredAt = null,
        rawText = "",
        kind = TransactionKind.EXPENSE,
        confidence = FieldConfidence.NOTHING,
    )
    var callCount = 0
        private set

    override fun parse(rawText: String, occurredAtHint: Instant): ParsedReceipt {
        callCount++
        return result.copy(rawText = rawText)
    }
}

/**
 * Real delete semantics, plus a record of what was released so tests can
 * assert on the exact files the VM handed back.
 */
private class RecordingCaptureFileStore(val dir: File) : CaptureFileStoreBase(dir) {
    val released = mutableListOf<File>()

    override fun release(file: File) {
        released += file
        super.release(file)
    }
}