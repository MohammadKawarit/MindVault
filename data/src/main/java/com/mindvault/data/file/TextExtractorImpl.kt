package com.mindvault.data.file

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import com.mindvault.domain.service.text.TextExtractor
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import org.apache.poi.xwpf.extractor.XWPFWordExtractor
import org.apache.poi.xwpf.usermodel.XWPFDocument
import java.io.InputStream

class TextExtractorImpl(private val context: Context) : TextExtractor {
    override suspend fun extractText(uri: Uri, mimeType: String): String {
        return when (mimeType) {
            "application/pdf" -> {
                context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                    extractTextFromPdf(pfd)
                } ?: ""
            }
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document" -> { // .docx
                context.contentResolver.openInputStream(uri)?.use { inputStream ->
                    extractTextFromDocx(inputStream)
                } ?: ""
            }
            "text/plain" -> {
                context.contentResolver.openInputStream(uri)?.use { inputStream ->
                    extractTextFromStream(inputStream)
                } ?: ""
            }
            else -> "" // Return empty for unsupported types for now
        }
    }

    private fun extractTextFromPdf(pfd: ParcelFileDescriptor): String {
        var pdfDocument: PDDocument? = null
        return try {
            pdfDocument = java.io.FileInputStream(pfd.fileDescriptor).use { PDDocument.load(it) }
            val pdfStripper = PDFTextStripper()
            pdfStripper.getText(pdfDocument)
        } catch (e: Exception) {
            e.printStackTrace()
            ""
        } finally {
            try {
                pdfDocument?.close()
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    private fun extractTextFromDocx(inputStream: InputStream): String {
        return try {
            val document = XWPFDocument(inputStream)
            val extractor = XWPFWordExtractor(document)
            extractor.text
        } catch (e: Exception) {
            e.printStackTrace()
            ""
        }
    }

    private fun extractTextFromStream(inputStream: InputStream): String {
        return inputStream.bufferedReader().use { it.readText() }
    }
}
