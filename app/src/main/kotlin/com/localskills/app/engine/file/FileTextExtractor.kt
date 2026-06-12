package com.localskills.app.engine.file

/**
 * Normalizes supported file inputs into plain text for the runner.
 *
 * Implementations must stay offline. PDF support is intentionally modeled as
 * page-rendering plus OCR so the pipeline can use Android PdfRenderer and the
 * app's local OCR engine without cloud services.
 */
interface FileTextExtractor {
    suspend fun extract(input: FileTextInput): FileTextExtraction
}

data class FileTextInput(
    val artifactUri: String,
    val mimeType: String,
    val maxChars: Int,
    val maxOcrPages: Int,
)

data class FileTextExtraction(
    val text: String,
    val source: FileTextSource,
    val pagesProcessed: Int = 0,
)

enum class FileTextSource {
    PLAIN_TEXT,
    CSV,
    DOCX,
    PDF_RENDERED_OCR,
}

class FileTextExtractionException(message: String, cause: Throwable? = null) : Exception(message, cause)
