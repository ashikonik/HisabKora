package com.hisabkora.app.presentation.ocr

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Owns the on-disk JPEGs produced by CameraX during a single scan session.
 *
 * Each capture gets a unique filename (UUID) so two takes within the same
 * millisecond never collide on `createCaptureFile`. Every file handed out
 * must eventually be released via [release]; otherwise captured JPEGs pile
 * up in cache, the file count in `cacheDir/receipts/` grows without bound,
 * and a long retake loop eventually exhausts the heap.
 *
 * The store is deliberately the only writer of that cache directory so we
 * can list and clean it without scanning other parts of the app's cache.
 */
@Singleton
open class CaptureFileStore @Inject constructor(
    @ApplicationContext context: Context,
) : CaptureFileStoreBase(File(context.cacheDir, "receipts").apply { mkdirs() })

/**
 * File-system primitive shared by the production [CaptureFileStore] and
 * tests. Holds just enough behaviour to be testable on the JVM with no
 * Android Context.
 */
open class CaptureFileStoreBase(protected val root: File) {

    init {
        root.mkdirs()
    }

    /**
     * Creates a fresh, unused file for a capture to write into.
     *
     * The UUID in the name makes collisions impossible even when the user
     * spam-taps the shutter.
     */
    open fun create(): File =
        File(root, "receipt-${UUID.randomUUID()}.jpg")

    /**
     * Deletes a capture file if it exists. Failures are swallowed — the
     * file lives in cache and the OS will reclaim it eventually anyway.
     *
     * Called after OCR completes (success or failure) so the cache stays
     * bounded across repeated retake loops.
     */
    open fun release(file: File) {
        runCatching { if (file.exists()) file.delete() }
    }
}
