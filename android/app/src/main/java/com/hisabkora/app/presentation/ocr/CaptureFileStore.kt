package com.hisabkora.app.presentation.ocr

import android.content.Context
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
open class CaptureFileStore @Inject constructor(
    @ApplicationContext private val context: Context,
) : CaptureFileStoreBase(
    root = File(context.cacheDir, "receipts").apply { mkdirs() },
    savedDir = File(context.filesDir, "saved_receipts").apply { mkdirs() },
) {
    override fun copyUriToTemp(uri: Uri): File? = runCatching {
        val target = create()
        context.contentResolver.openInputStream(uri)?.use { input ->
            target.outputStream().use { output -> input.copyTo(output) }
        } ?: return null
        target
    }.getOrNull()

    override fun stageForReview(captureFile: File): String? = runCatching {
        if (!captureFile.exists()) return null
        val stagedDir = File(context.cacheDir, "receipt_staged").apply { mkdirs() }
        // Keep at most one active staged image so retakes never accumulate.
        stagedDir.listFiles()?.forEach { it.delete() }
        val staged = File(stagedDir, "staged-${UUID.randomUUID()}.jpg")
        captureFile.copyTo(staged, overwrite = true)
        staged.absolutePath
    }.getOrNull()
}

open class CaptureFileStoreBase(
    protected val root: File,
    private val savedDir: File? = null,
) {
    init {
        root.mkdirs()
        savedDir?.mkdirs()
    }

    open fun create(): File =
        File(root, "receipt-${UUID.randomUUID()}.jpg")

    open fun release(file: File) {
        runCatching { if (file.exists()) file.delete() }
    }

    open fun copyUriToTemp(uri: Uri): File? = null

    open fun stageForReview(captureFile: File): String? = null

    open fun commitStaged(stagedPath: String?, transactionId: String): String? {
        val dir = savedDir ?: return null
        val source = stagedPath?.let(::File)?.takeIf { it.exists() } ?: return null
        return runCatching {
            val dest = File(dir, "$transactionId.jpg")
            source.copyTo(dest, overwrite = true)
            source.delete()
            dest.absolutePath
        }.getOrNull()
    }

    open fun discardStaged(stagedPath: String?) {
        if (stagedPath.isNullOrBlank()) return
        runCatching { File(stagedPath).delete() }
    }
}
