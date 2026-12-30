package com.muri.carlog.storage

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import com.muri.carlog.core.AppData
import com.muri.carlog.core.I18n
import com.muri.carlog.core.Attachment
import com.muri.carlog.core.AnthropicBackend
import com.muri.carlog.core.OpenAiBackend
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max
import com.muri.carlog.core.tr

/**
 * App-private storage: one JSON file with all vehicles and records, scanned pages as files,
 * and settings in SharedPreferences. Nothing is readable by other apps.
 */
class Store(private val context: Context) {
    private val prefs = context.getSharedPreferences("carlog", Context.MODE_PRIVATE)

    /** App language: "" follows the phone, otherwise sl, en, de or es. */
    var language: String
        get() = prefs.getString("language", "").orEmpty()
        set(value) {
            prefs.edit().putString("language", value).apply()
            I18n.lang = I18n.resolve(value)
        }

    init {
        I18n.lang = I18n.resolve(language)
    }

    private val dataFile = File(context.filesDir, "carlog.json")
    private val attachmentsDir = File(context.filesDir, "attachments").apply { mkdirs() }
    val scansDir = File(context.cacheDir, "scans").apply { mkdirs() }
    private val pageSeq = java.util.concurrent.atomic.AtomicInteger()
    val cameraDir = File(context.cacheDir, "camera").apply { mkdirs() }

    fun load(): AppData = runCatching { AppData.decode(dataFile.takeIf { it.exists() }?.readText().orEmpty()) }
        .getOrDefault(AppData())

    /** Writes to a temp file first, so a crash mid-write never leaves a half-written data file. */
    @Synchronized
    fun save(data: AppData) {
        val tmp = File(dataFile.parentFile, dataFile.name + ".tmp")
        tmp.writeText(data.encode())
        if (!tmp.renameTo(dataFile)) {
            dataFile.writeText(tmp.readText())
            tmp.delete()
        }
    }

    var apiKey: String
        get() = prefs.getString("anthropic_api_key", "").orEmpty()
        set(value) = prefs.edit().putString("anthropic_api_key", value.trim()).apply()

    var model: String
        get() = prefs.getString("claude_model", null)?.takeIf { it.isNotBlank() } ?: AnthropicBackend.DEFAULT_MODEL
        set(value) = prefs.edit().putString("claude_model", value.trim()).apply()

    /** "claude" or "openai". */
    var provider: String
        get() = prefs.getString("ai_provider", "claude") ?: "claude"
        set(value) = prefs.edit().putString("ai_provider", value).apply()

    var openAiKey: String
        get() = prefs.getString("openai_api_key", "").orEmpty()
        set(value) = prefs.edit().putString("openai_api_key", value.trim()).apply()

    var openAiModel: String
        get() = prefs.getString("openai_model", null)?.takeIf { it.isNotBlank() } ?: OpenAiBackend.DEFAULT_MODEL
        set(value) = prefs.edit().putString("openai_model", value.trim()).apply()

    /** Colour theme: "green" (default), "white" or "grey". */
    var colors: String
        get() = prefs.getString("colors", "green").orEmpty()
        set(value) = prefs.edit().putString("colors", value).apply()

    var soonDays: Int
        get() = prefs.getInt("soon_days", 30)
        set(value) = prefs.edit().putInt("soon_days", value).apply()

    var soonKm: Int
        get() = prefs.getInt("soon_km", 1500)
        set(value) = prefs.edit().putInt("soon_km", value).apply()

    // --- OBD adapter --------------------------------------------------------------------

    /** Id from ObdAdapters (e.g. "carly"); empty until the user picks one. */
    var obdAdapterId: String
        get() = prefs.getString("obd_adapter", "").orEmpty()
        set(value) = prefs.edit().putString("obd_adapter", value).apply()

    var obdDeviceAddress: String
        get() = prefs.getString("obd_device_address", "").orEmpty()
        set(value) = prefs.edit().putString("obd_device_address", value).apply()

    var obdDeviceName: String
        get() = prefs.getString("obd_device_name", "").orEmpty()
        set(value) = prefs.edit().putString("obd_device_name", value).apply()

    /** True when the picked device talks Bluetooth LE, false for Bluetooth Classic. */
    var obdDeviceBle: Boolean
        get() = prefs.getBoolean("obd_device_ble", false)
        set(value) = prefs.edit().putBoolean("obd_device_ble", value).apply()

    /** "192.168.0.10:35000" for Wi-Fi adapters. */
    var obdWifiAddress: String
        get() = prefs.getString("obd_wifi", "").orEmpty()
        set(value) = prefs.edit().putString("obd_wifi", value.trim()).apply()

    // --- Scanned pages ---------------------------------------------------------------

    /** A new empty file for the camera to write into. */
    fun newCameraFile(): File = File(cameraDir, "photo_${System.currentTimeMillis()}.jpg")

    /**
     * Copies a picked or photographed page into the scan folder: images are rotated upright and
     * scaled to at most [maxSide] px (enough for on-device OCR and the AI to read small print), PDFs are copied as is.
     */
    fun importPage(uri: Uri, maxSide: Int = 2600): File {
        val mime = context.contentResolver.getType(uri) ?: if (uri.toString().endsWith(".pdf", true)) "application/pdf" else "image/jpeg"
        return if (mime == "application/pdf") {
            val out = File(scansDir, "page_${System.currentTimeMillis()}_${pageSeq.incrementAndGet()}.pdf")
            context.contentResolver.openInputStream(uri).use { input ->
                requireNotNull(input) { tr("Datoteke ni mogoče odpreti.") }
                out.outputStream().use { input.copyTo(it) }
            }
            require(out.length() < MAX_PDF_BYTES) { out.delete(); tr("PDF je prevelik (največ 20 MB).") }
            out
        } else {
            val out = File(scansDir, "page_${System.currentTimeMillis()}_${pageSeq.incrementAndGet()}.jpg")
            writeScaledJpeg(uri, out, maxSide)
            out
        }
    }

    private fun writeScaledJpeg(uri: Uri, out: File, maxSide: Int) {
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri).use { BitmapFactory.decodeStream(it, null, bounds) }
        require(bounds.outWidth > 0 && bounds.outHeight > 0) { tr("Slike ni mogoče prebrati.") }
        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxSide) sample *= 2
        val decoded = resolver.openInputStream(uri).use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: error(tr("Slike ni mogoče prebrati."))

        val orientation = runCatching {
            resolver.openInputStream(uri).use { ExifInterface(it!!).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL) }
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
        }
        val longest = max(decoded.width, decoded.height)
        if (longest > maxSide) {
            val scale = maxSide.toFloat() / longest
            matrix.postScale(scale, scale)
        }
        val upright = if (matrix.isIdentity) decoded else
            Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
        FileOutputStream(out).use { upright.compress(Bitmap.CompressFormat.JPEG, 88, it) }
        if (upright !== decoded) upright.recycle()
        decoded.recycle()
    }

    fun toAttachment(file: File): Attachment =
        Attachment(file.readBytes(), if (file.extension.equals("pdf", true)) "application/pdf" else "image/jpeg")

    /** Moves scanned pages into the record's permanent folder and returns their stored names. */
    fun keepPages(recordId: String, pages: List<File>): List<String> {
        val dir = File(attachmentsDir, recordId).apply { mkdirs() }
        return pages.filter { it.exists() }.mapIndexed { i, page ->
            val target = File(dir, "${System.currentTimeMillis()}_${i + 1}.${page.extension}")
            if (!page.renameTo(target)) {
                page.copyTo(target, overwrite = true)
                page.delete()
            }
            "$recordId/${target.name}"
        }
    }

    fun attachmentFile(name: String): File = File(attachmentsDir, name)

    fun deleteAttachments(recordId: String) {
        File(attachmentsDir, recordId).deleteRecursively()
    }

    fun clearScans() {
        scansDir.listFiles()?.forEach { it.delete() }
        cameraDir.listFiles()?.forEach { it.delete() }
    }

    private companion object {
        const val MAX_PDF_BYTES = 20L * 1024 * 1024
    }
}
