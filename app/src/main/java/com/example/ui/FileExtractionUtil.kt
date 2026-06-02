package com.example.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.util.Base64
import android.util.Log
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.util.regex.Pattern
import java.util.zip.ZipInputStream

object FileExtractionUtil {

    /**
     * Renders up to maxPages pages from a PDF file into white-background high-res JPEGs and base64 encodes them.
     */
    fun renderPdfPagesAsBase64Jpegs(context: Context, inputStream: InputStream, maxPages: Int = 8): List<String> {
        val base64List = mutableListOf<String>()
        var tempFile: File? = null
        try {
            tempFile = File.createTempFile("pdf_render_temp", ".pdf", context.cacheDir)
            FileOutputStream(tempFile).use { out ->
                inputStream.copyTo(out)
            }

            val pfd = ParcelFileDescriptor.open(tempFile, ParcelFileDescriptor.MODE_READ_ONLY)
            val renderer = PdfRenderer(pfd)
            val pageCount = renderer.pageCount
            val limit = minOf(pageCount, maxPages)

            for (i in 0 until limit) {
                val page = renderer.openPage(i)
                // A balanced 1200px width maintains legibility without inflating files too much
                val renderWidth = 1200
                val renderHeight = (renderWidth * page.height / page.width)
                
                val bitmap = Bitmap.createBitmap(renderWidth, renderHeight, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(bitmap)
                canvas.drawColor(Color.WHITE)
                
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                page.close()

                val outputStream = java.io.ByteArrayOutputStream()
                bitmap.compress(Bitmap.CompressFormat.JPEG, 75, outputStream)
                val bytes = outputStream.toByteArray()
                val base64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
                base64List.add(base64)
                bitmap.recycle()
            }
            renderer.close()
            pfd.close()
        } catch (e: Exception) {
            Log.e("FileExtractionUtil", "Error rendering PDF pages to images", e)
        } finally {
            tempFile?.delete()
        }
        return base64List
    }

    /**
     * Natively extracts textual data from a DOCX file by reading the XML word stream.
     */
    fun extractTextFromDocx(inputStream: InputStream): String {
        return try {
            val zipInputStream = ZipInputStream(inputStream)
            var entry = zipInputStream.nextEntry
            val textBuilder = StringBuilder()
            while (entry != null) {
                if (entry.name == "word/document.xml") {
                    val content = zipInputStream.bufferedReader(Charsets.UTF_8).readText()
                    val matcher = Pattern.compile("<w:t[^>]*>(.*?)</w:t>").matcher(content)
                    while (matcher.find()) {
                        textBuilder.append(matcher.group(1)).append(" ")
                    }
                    break
                }
                entry = zipInputStream.nextEntry
            }
            zipInputStream.close()
            textBuilder.toString()
                .replace("&amp;", "&")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&quot;", "\"")
                .replace("&apos;", "'")
                .trim()
        } catch (e: Exception) {
            "Error parsing DOCX file: ${e.localizedMessage}"
        }
    }

    /**
     * Extracts text from basic PDF streams natively without external dependencies.
     */
    fun extractTextFromPdf(inputStream: InputStream): String {
        return try {
            val bytes = inputStream.readBytes()
            val content = String(bytes, Charsets.ISO_8859_1)
            val textBuilder = StringBuilder()

            // Match PDF Text streams (between BT and ET)
            val btMatcher = Pattern.compile("BT\\s+(.*?)\\s+ET", Pattern.DOTALL).matcher(content)
            while (btMatcher.find()) {
                val streamSection = btMatcher.group(1)
                val tjMatcher = Pattern.compile("\\(([^)]*)\\)").matcher(streamSection)
                while (tjMatcher.find()) {
                    val text = tjMatcher.group(1)
                    if (!text.startsWith("/") && text.isNotBlank()) {
                        textBuilder.append(text).append(" ")
                    }
                }
            }

            if (textBuilder.isEmpty()) {
                val tjFallbackMatcher = Pattern.compile("\\(([^)]*)\\)\\s*(Tj|TJ)").matcher(content)
                while (tjFallbackMatcher.find()) {
                    textBuilder.append(tjFallbackMatcher.group(1)).append(" ")
                }
            }

            val decoded = textBuilder.toString()
                .replace("\\(", "(")
                .replace("\\)", ")")
                .replace("\\r", "\n")
                .replace("\\n", "\n")
                .replace(Regex("\\\\[0-7]{3}"), "") // Clean octal escapes
                .trim()

            if (decoded.isBlank()) "No readable text extracted. (Ensure PDF contains plain selectable text rather than images)." else decoded
        } catch (e: Exception) {
            "Error parsing PDF file: ${e.localizedMessage}"
        }
    }
}
