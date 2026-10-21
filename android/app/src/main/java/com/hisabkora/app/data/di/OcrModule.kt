package com.hisabkora.app.data.di

import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.hisabkora.app.domain.ocr.DefaultReceiptParser
import com.hisabkora.app.domain.ocr.ReceiptParser
import com.hisabkora.app.presentation.ocr.CaptureFileStore
import com.hisabkora.app.presentation.ocr.CaptureFileStoreBase
import com.hisabkora.app.presentation.ocr.CaptureImageLoader
import com.hisabkora.app.presentation.ocr.ContextCaptureImageLoader
import com.hisabkora.app.presentation.ocr.ImageTextRecognizer
import com.hisabkora.app.presentation.ocr.MlKitImageTextRecognizer
import dagger.Module
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/**
 * Wiring for the Slice 2 OCR pipeline.
 *
 * [TextRecognizer] is a process-wide singleton because the bundled model is
 * expensive to load — creating one per capture would re-load the model on
 * every scan. ML Kit requires callers to close it when finished; it is
 * intentionally left open for the process lifetime here, which is the
 * documented pattern for a single long-lived recogniser.
 */
@Module
@InstallIn(SingletonComponent::class)
object OcrModule {

    /**
     * The bundled Latin-script recogniser.
     *
     * [TextRecognizerOptions] with the default builder config gives Latin OCR.
     * Bangla and Devanagari would need additional scripts and model variants;
     * out of scope for Slice 2 per docs/PLAN.md §Out of Scope. A Bangla receipt
     * yields no text, which the parser reports as "nothing found" rather than
     * guessing — the user is offered manual entry instead.
     */
    @Provides
    @Singleton
    fun provideTextRecognizer(): TextRecognizer =
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)

    @Provides
    @Singleton
    fun provideCaptureImageLoader(
        @ApplicationContext context: android.content.Context,
    ): CaptureImageLoader = ContextCaptureImageLoader(context)

    /**
     * The VM depends on the open base type [CaptureFileStoreBase] so unit
     * tests can substitute an in-memory store. This provider returns the
     * production singleton, satisfying that contract.
     */
    @Provides
    @Singleton
    fun provideCaptureFileStoreBase(
        @ApplicationContext context: android.content.Context,
    ): CaptureFileStoreBase = CaptureFileStore(context)

    /**
     * Adapts the long-lived [TextRecognizer] to the suspendable interface the
     * ViewModel depends on, so no ViewModel ever touches ML Kit's Task API.
     */
    @Provides
    @Singleton
    fun provideImageTextRecognizer(
        recognizer: TextRecognizer,
        imageLoader: CaptureImageLoader,
    ): ImageTextRecognizer =
        MlKitImageTextRecognizer(recognizer, imageLoader)

    /**
     * The parser is stateless, so a single instance is shared. It takes only
     * raw text, which keeps it unit-testable on the JVM with no Android or
     * ML Kit types involved.
     */
    @Provides
    @Singleton
    fun provideReceiptParser(): ReceiptParser = DefaultReceiptParser()
}