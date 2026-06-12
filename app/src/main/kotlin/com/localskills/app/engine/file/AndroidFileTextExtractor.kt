package com.localskills.app.engine.file

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Rect
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import com.localskills.app.engine.ocr.OcrEngine
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.File
import java.io.IOException
import java.io.InputStreamReader
import java.nio.charset.StandardCharsets
import java.util.zip.ZipInputStream
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.sqrt
import org.xmlpull.v1.XmlPullParser

@Singleton
class AndroidFileTextExtractor @Inject constructor(
    @ApplicationContext private val context: Context,
    private val ocrEngine: OcrEngine,
) : FileTextExtractor {

    override suspend fun extract(input: FileTextInput): FileTextExtraction = withContext(Dispatchers.IO) {
        when (input.mimeType.substringBefore(';').trim().lowercase()) {
            MIME_TEXT -> extractPlainText(input)
            MIME_CSV, MIME_LEGACY_CSV -> extractCsv(input)
            MIME_DOCX -> extractDocx(input)
            MIME_PDF -> extractPdf(input)
            else -> when (input.artifactUri.substringBefore('?').substringAfterLast('.').lowercase()) {
                "txt" -> extractPlainText(input)
                "csv" -> extractCsv(input)
                "docx" -> extractDocx(input)
                "pdf" -> extractPdf(input)
                else -> throw FileTextExtractionException("Unsupported file MIME type: ${input.mimeType}")
            }
        }
    }

    private fun extractPlainText(input: FileTextInput): FileTextExtraction {
        val stream = context.contentResolver.openInputStream(Uri.parse(input.artifactUri))
            ?: throw FileTextExtractionException("Unable to open text file")

        val text = stream.use { raw ->
            BufferedReader(InputStreamReader(raw, StandardCharsets.UTF_8)).use { reader ->
                readBounded(reader, input.maxChars)
            }
        }

        return FileTextExtraction(
            text = text,
            source = FileTextSource.PLAIN_TEXT,
        )
    }

    private fun extractCsv(input: FileTextInput): FileTextExtraction {
        val stream = context.contentResolver.openInputStream(Uri.parse(input.artifactUri))
            ?: throw FileTextExtractionException("Unable to open CSV file")

        val text = stream.use { raw ->
            BufferedReader(InputStreamReader(raw, StandardCharsets.UTF_8)).use { reader ->
                readCsv(reader, input.maxChars)
            }
        }

        return FileTextExtraction(
            text = text,
            source = FileTextSource.CSV,
        )
    }

    private fun extractDocx(input: FileTextInput): FileTextExtraction {
        val stream = context.contentResolver.openInputStream(Uri.parse(input.artifactUri))
            ?: throw FileTextExtractionException("Unable to open DOCX file")

        val text = stream.use { raw ->
            ZipInputStream(raw).use { zip ->
                var entry = zip.nextEntry
                while (entry != null) {
                    if (!entry.isDirectory && entry.name == DOCX_DOCUMENT_XML) {
                        return@use parseDocxDocument(zip, input.maxChars)
                    }
                    zip.closeEntry()
                    entry = zip.nextEntry
                }
                throw FileTextExtractionException("DOCX document.xml not found")
            }
        }

        return FileTextExtraction(
            text = text,
            source = FileTextSource.DOCX,
        )
    }

    private suspend fun extractPdf(input: FileTextInput): FileTextExtraction {
        if (input.maxOcrPages <= 0) {
            throw FileTextExtractionException("PDF OCR is disabled for this skill")
        }

        val renderedFiles = mutableListOf<File>()
        try {
            val descriptor = context.contentResolver.openFileDescriptor(Uri.parse(input.artifactUri), "r")
                ?: throw FileTextExtractionException("Unable to open PDF file")
            return descriptor.use { ownedDescriptor ->
                PdfRenderer(ownedDescriptor).use { renderer ->
                    val pagesToProcess = minOf(renderer.pageCount, input.maxOcrPages)
                    if (pagesToProcess == 0) {
                        return@use FileTextExtraction("", FileTextSource.PDF_RENDERED_OCR, pagesProcessed = 0)
                    }

                    val pieces = buildList {
                        repeat(pagesToProcess) { index ->
                            val imageFile = renderPage(renderer, index)
                            renderedFiles += imageFile
                            add(ocrEngine.recognize(Uri.fromFile(imageFile)).fullText.trim())
                        }
                    }
                    val text = pieces.filter { it.isNotBlank() }.joinToString(separator = "\n\n")
                    ensureWithinLimit(text, input.maxChars)
                    FileTextExtraction(
                        text = text,
                        source = FileTextSource.PDF_RENDERED_OCR,
                        pagesProcessed = pagesToProcess,
                    )
                }
            }
        } catch (e: FileTextExtractionException) {
            throw e
        } catch (e: IOException) {
            throw FileTextExtractionException("PDF extraction failed: ${e.message}", e)
        } catch (e: RuntimeException) {
            throw FileTextExtractionException("PDF extraction failed: ${e.message}", e)
        } finally {
            renderedFiles.forEach { it.delete() }
        }
    }

    private fun renderPage(renderer: PdfRenderer, pageIndex: Int): File {
        renderer.openPage(pageIndex).use { page ->
            val scale = renderScaleFor(page.width, page.height)
            val width = (page.width * scale).toInt().coerceAtLeast(1)
            val height = (page.height * scale).toInt().coerceAtLeast(1)
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            Canvas(bitmap).drawColor(Color.WHITE)
            val destination = Rect(0, 0, bitmap.width, bitmap.height)
            page.render(bitmap, destination, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)

            val file = File.createTempFile("pdf-page-$pageIndex-", ".png", context.cacheDir)
            try {
                file.outputStream().use { out ->
                    if (!bitmap.compress(Bitmap.CompressFormat.PNG, PNG_QUALITY, out)) {
                        throw FileTextExtractionException("Unable to render PDF page ${pageIndex + 1}")
                    }
                }
            } finally {
                bitmap.recycle()
            }
            return file
        }
    }

    private fun renderScaleFor(width: Int, height: Int): Double {
        val basePixels = width.toLong() * height.toLong()
        if (basePixels <= 0) {
            throw FileTextExtractionException("Invalid PDF page dimensions")
        }
        val maxScaleByPixels = sqrt(MAX_RENDER_PIXELS.toDouble() / basePixels.toDouble())
        return minOf(PDF_RENDER_SCALE.toDouble(), maxScaleByPixels)
            .coerceAtLeast(MIN_PDF_RENDER_SCALE)
    }

    private fun readBounded(reader: BufferedReader, maxChars: Int): String {
        val buffer = CharArray(CHAR_BUFFER_SIZE)
        val out = StringBuilder()
        while (true) {
            val read = reader.read(buffer)
            if (read == -1) break
            out.append(buffer, 0, read)
            ensureWithinLimit(out, maxChars)
        }
        return out.toString()
    }

    private fun readCsv(reader: BufferedReader, maxChars: Int): String {
        val rows = mutableListOf<List<String>>()
        val currentField = StringBuilder()
        val currentRow = mutableListOf<String>()
        var quoted = false

        while (true) {
            val code = reader.read()
            if (code == -1) break
            val ch = code.toChar()
            when {
                quoted && ch == '"' -> {
                    reader.mark(1)
                    val next = reader.read()
                    if (next == '"'.code) {
                        currentField.append('"')
                    } else {
                        quoted = false
                        if (next != -1) reader.reset()
                    }
                }
                ch == '"' -> quoted = true
                !quoted && ch == ',' -> {
                    currentRow += currentField.toString()
                    currentField.clear()
                }
                !quoted && (ch == '\n' || ch == '\r') -> {
                    if (ch == '\r') {
                        reader.mark(1)
                        val next = reader.read()
                        if (next != '\n'.code && next != -1) reader.reset()
                    }
                    currentRow += currentField.toString()
                    currentField.clear()
                    rows += currentRow.toList()
                    currentRow.clear()
                }
                else -> currentField.append(ch)
            }
        }
        if (currentField.isNotEmpty() || currentRow.isNotEmpty()) {
            currentRow += currentField.toString()
            rows += currentRow.toList()
        }

        val out = StringBuilder()
        rows.forEachIndexed { index, row ->
            if (index > 0) out.append('\n')
            out.append(row.joinToString(separator = "\t") { it.trim() })
            ensureWithinLimit(out, maxChars)
        }
        return out.toString()
    }

    private fun parseDocxDocument(zip: ZipInputStream, maxChars: Int): String {
        val parser = android.util.Xml.newPullParser()
        parser.setInput(zip, StandardCharsets.UTF_8.name())
        val out = StringBuilder()
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG) {
                when (parser.name) {
                    "t" -> out.append(parser.nextText())
                    "tab" -> out.append('\t')
                    "br", "cr" -> out.append('\n')
                    "p" -> if (out.isNotEmpty() && out.last() != '\n') out.append('\n')
                }
                ensureWithinLimit(out, maxChars)
            }
            event = parser.next()
        }
        return out.toString().trim()
    }

    private fun ensureWithinLimit(text: CharSequence, maxChars: Int) {
        if (text.length > maxChars) {
            throw FileTextExtractionException("File text exceeds max_input_chars ($maxChars)")
        }
    }

    private companion object {
        const val MIME_TEXT = "text/plain"
        const val MIME_CSV = "text/csv"
        const val MIME_LEGACY_CSV = "application/csv"
        const val MIME_DOCX = "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
        const val MIME_PDF = "application/pdf"
        const val DOCX_DOCUMENT_XML = "word/document.xml"
        const val CHAR_BUFFER_SIZE = 8 * 1024
        const val PDF_RENDER_SCALE = 2
        const val MIN_PDF_RENDER_SCALE = 0.5
        const val MAX_RENDER_PIXELS = 4_000_000
        const val PNG_QUALITY = 100
    }
}
