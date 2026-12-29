package com.muri.carlog.ocr

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import com.google.mlkit.vision.common.InputImage
import com.muri.carlog.core.OcrLayout
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.min

/**
 * On-device text recognition (Google ML Kit, bundled Latin model): free, works offline, nothing
 * leaves the phone. Returns the text row by row as it appears on the page, so a label and its value
 * ("D.1  FORD", "Oljni filter ... 12,40") end up on one line for the rule-based parser.
 */
class OcrReader(private val context: Context) {
    private val recognizer by lazy { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }

    suspend fun read(files: List<File>): String = withContext(Dispatchers.Default) {
        files.flatMap { file ->
            if (file.extension.equals("pdf", true)) pdfPages(file).map { recognize(InputImage.fromBitmap(it, 0)).also { _ -> it.recycle() } }
            else listOf(recognize(InputImage.fromFilePath(context, Uri.fromFile(file))))
        }.joinToString("\n")
    }

    private suspend fun recognize(image: InputImage): String {
        val text: Text = suspendCancellableCoroutine { cont ->
            recognizer.process(image)
                .addOnSuccessListener { cont.resume(it) }
                .addOnFailureListener { cont.resumeWithException(it) }
        }
        return rows(text)
    }

    /** Recognised lines put back into the rows of the page (see [OcrLayout]). */
    private fun rows(text: Text): String {
        val lines = text.textBlocks.flatMap { it.lines }.mapNotNull { line ->
            val points = line.cornerPoints?.takeIf { it.size == 4 }?.map { it.x.toFloat() to it.y.toFloat() }
                ?: line.boundingBox?.let { b -> listOf(b.left.toFloat() to b.top.toFloat(), b.right.toFloat() to b.top.toFloat(), b.right.toFloat() to b.bottom.toFloat(), b.left.toFloat() to b.bottom.toFloat()) }
            points?.let { OcrLayout.Line(line.text, it) }
        }
        return if (lines.isEmpty()) text.text else OcrLayout.rows(lines)
    }

    /** Renders up to 10 PDF pages at about 2000 px width on white, which ML Kit reads well. */
    private fun pdfPages(file: File): List<Bitmap> {
        val out = mutableListOf<Bitmap>()
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
            PdfRenderer(fd).use { renderer ->
                for (i in 0 until min(renderer.pageCount, 10)) {
                    renderer.openPage(i).use { page ->
                        val scale = 2000f / page.width
                        val bitmap = Bitmap.createBitmap((page.width * scale).toInt(), (page.height * scale).toInt(), Bitmap.Config.ARGB_8888)
                        bitmap.eraseColor(Color.WHITE)
                        page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        out += bitmap
                    }
                }
            }
        }
        return out
    }
}
