package com.muri.carlog.ui

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ContextWrapper
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions
import com.google.mlkit.vision.documentscanner.GmsDocumentScanning
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import coil3.compose.AsyncImage
import com.muri.carlog.core.Status
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import com.muri.carlog.core.tr
import com.muri.carlog.core.trn
import com.muri.carlog.core.I18n

fun LocalDate.toUtcMillis(): Long = atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
fun Long.toLocalDate(): LocalDate = Instant.ofEpochMilli(this).atZone(ZoneOffset.UTC).toLocalDate()

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface,
        modifier = modifier.padding(top = 16.dp, bottom = 4.dp),
    )
}

@Composable
fun StatusBadge(status: Status) = StatusPill(status)

/** Shows Claude's progress, errors and short messages from the ViewModel on any screen. */
@Composable
fun AppDialogs(vm: AppViewModel) {
    val busy = vm.busy
    if (busy != null) {
        AlertDialog(
            onDismissRequest = {},
            title = { Text(tr("Delam …")) },
            text = {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    CircularProgressIndicator(modifier = Modifier.size(32.dp))
                    Text(busy)
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { vm.cancelWork() }) { Text(tr("Prekliči")) } },
        )
    }
    vm.error?.let { text ->
        AlertDialog(
            onDismissRequest = { vm.error = null },
            title = { Text(tr("Opozorilo")) },
            text = { Text(text) },
            confirmButton = { TextButton(onClick = { vm.error = null }) { Text(tr("V redu")) } },
        )
    }
    val context = LocalContext.current
    LaunchedEffect(vm.message) {
        vm.message?.let {
            Toast.makeText(context, it, Toast.LENGTH_SHORT).show()
            vm.message = null
        }
    }
}

/**
 * Read-only date field: a tap opens the calendar. With a date set, the only icon is the clear
 * button, so the whole date still fits when two fields share a row.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DateField(label: String, value: LocalDate?, onChange: (LocalDate?) -> Unit, modifier: Modifier = Modifier, clearable: Boolean = true) {
    var picking by remember { mutableStateOf(false) }
    val taps = remember { MutableInteractionSource() }
    LaunchedEffect(taps) {
        taps.interactions.collect { if (it is PressInteraction.Release) picking = true }
    }
    OutlinedTextField(
        value = value?.let { com.muri.carlog.core.fmt(it) }.orEmpty(),
        onValueChange = {},
        readOnly = true,
        label = { Text(label) },
        singleLine = true,
        trailingIcon = {
            if (clearable && value != null) {
                IconButton(onClick = { onChange(null) }) { Icon(Icons.Default.Clear, tr("Počisti")) }
            } else {
                IconButton(onClick = { picking = true }) { Icon(Icons.Default.DateRange, tr("Izberi datum")) }
            }
        },
        interactionSource = taps,
        shape = MaterialTheme.shapes.small,
        modifier = modifier.fillMaxWidth(),
    )
    if (picking) {
        val state = rememberDatePickerState(initialSelectedDateMillis = (value ?: LocalDate.now()).toUtcMillis())
        DatePickerDialog(
            onDismissRequest = { picking = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { onChange(it.toLocalDate()) }
                    picking = false
                }) { Text(tr("V redu")) }
            },
            dismissButton = { TextButton(onClick = { picking = false }) { Text(tr("Prekliči")) } },
        ) {
            DatePicker(state = state)
        }
    }
}

/** Whole-number field (km, kW, year). Empty means unknown. */
@Composable
fun NumberField(label: String, value: Int?, onChange: (Int?) -> Unit, modifier: Modifier = Modifier, suffix: String? = null) {
    var text by remember(value) { mutableStateOf(value?.toString().orEmpty()) }
    OutlinedTextField(
        value = text,
        onValueChange = { input ->
            val digits = input.filter { it.isDigit() }.take(9)
            text = digits
            onChange(digits.toIntOrNull())
        },
        label = { Text(label) },
        singleLine = true,
        suffix = if (suffix != null) { { Text(suffix) } } else null,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        shape = MaterialTheme.shapes.small,
        modifier = modifier.fillMaxWidth(),
    )
}

/** Decimal amount field (costs). Accepts both comma and dot. */
@Composable
fun AmountField(label: String, value: Double?, onChange: (Double?) -> Unit, modifier: Modifier = Modifier) {
    fun format(v: Double?) = v?.let { "%.2f".format(java.util.Locale.ROOT, it).replace('.', ',') }.orEmpty()
    fun parse(t: String) = t.replace(',', '.').toDoubleOrNull()
    var text by remember { mutableStateOf(format(value)) }
    // Follow changes from outside (e.g. a row above was deleted) without fighting the user's typing.
    LaunchedEffect(value) { if (parse(text) != value) text = format(value) }
    OutlinedTextField(
        value = text,
        onValueChange = { input ->
            text = input.filter { it.isDigit() || it == ',' || it == '.' }.take(12)
            onChange(parse(text))
        },
        label = { Text(label) },
        singleLine = true,
        suffix = { Text("€") },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        shape = MaterialTheme.shapes.small,
        modifier = modifier.fillMaxWidth(),
    )
}

@Composable
fun TextInput(label: String, value: String, onChange: (String) -> Unit, modifier: Modifier = Modifier, singleLine: Boolean = true) {
    OutlinedTextField(
        value = value, onValueChange = onChange, label = { Text(label) }, singleLine = singleLine,
        shape = MaterialTheme.shapes.small,
        modifier = modifier.fillMaxWidth(),
    )
}

/**
 * Camera and file buttons plus thumbnails of collected pages. "Slikaj" opens Google's document
 * scanner (finds the page edges, straightens the page and removes shadows, which OCR reads much
 * better); without Google Play services it falls back to the system camera app. Neither needs the
 * camera permission. Files can be images or PDFs.
 */
@Composable
fun PageCollector(vm: AppViewModel, cameraLabel: String = tr("Slikaj")) {
    val context = LocalContext.current
    var pendingPhoto by rememberSaveable { mutableStateOf<String?>(null) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val path = pendingPhoto
        if (ok && path != null) vm.addPages(listOf(Uri.fromFile(File(path))))
        pendingPhoto = null
    }
    val scanner = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            GmsDocumentScanningResult.fromActivityResultIntent(result.data)?.pages?.map { it.imageUri }?.let(vm::addPages)
        }
    }
    val files = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        vm.addPages(uris)
    }
    fun takePhoto() {
        val file = vm.store.newCameraFile()
        pendingPhoto = file.absolutePath
        try {
            camera.launch(fileUri(context, file))
        } catch (e: ActivityNotFoundException) {
            vm.error = tr("Na telefonu ni aplikacije za fotoaparat.")
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            Button(
                onClick = {
                    val activity = context.findActivity()
                    if (activity == null) takePhoto()
                    else GmsDocumentScanning.getClient(DOCUMENT_SCANNER).getStartScanIntent(activity)
                        .addOnSuccessListener { sender ->
                            try {
                                scanner.launch(IntentSenderRequest.Builder(sender).build())
                            } catch (e: Exception) {
                                takePhoto()
                            }
                        }
                        .addOnFailureListener { takePhoto() }
                },
                modifier = Modifier.weight(1f),
            ) { Text(cameraLabel) }
            OutlinedButton(
                onClick = { files.launch(arrayOf("image/*", "application/pdf")) },
                modifier = Modifier.weight(1f),
            ) { Text(tr("Iz galerije / PDF")) }
        }
        if (vm.pages.isNotEmpty()) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(vm.pages, key = { it.absolutePath }) { page ->
                    Box {
                        PageThumb(page, Modifier.size(96.dp, 128.dp)) { openFile(context, page) }
                        IconButton(
                            onClick = { vm.removePage(page) },
                            modifier = Modifier.align(Alignment.TopEnd).size(28.dp)
                                .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.8f), RoundedCornerShape(50)),
                        ) { Icon(Icons.Default.Close, tr("Odstrani"), modifier = Modifier.size(18.dp)) }
                    }
                }
            }
            Text(trn(vm.pages.size, "{0} stran|{0} strani|{0} strani|{0} strani"), style = MaterialTheme.typography.bodySmall)
        }
    }
}

private val DOCUMENT_SCANNER: GmsDocumentScannerOptions by lazy {
    GmsDocumentScannerOptions.Builder()
        .setGalleryImportAllowed(false)
        .setPageLimit(10)
        .setResultFormats(GmsDocumentScannerOptions.RESULT_FORMAT_JPEG)
        .setScannerMode(GmsDocumentScannerOptions.SCANNER_MODE_FULL)
        .build()
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@Composable
fun PageThumb(file: File, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(8.dp)
    if (file.extension.equals("pdf", true)) {
        Box(
            modifier.clip(shape).background(MaterialTheme.colorScheme.secondaryContainer).clickable(onClick = onClick),
            contentAlignment = Alignment.Center,
        ) { Text("PDF", style = MaterialTheme.typography.titleMedium) }
    } else {
        AsyncImage(
            model = file,
            contentDescription = tr("Skenirana stran"),
            contentScale = ContentScale.Crop,
            modifier = modifier.clip(shape).background(MaterialTheme.colorScheme.surfaceVariant).clickable(onClick = onClick),
        )
    }
}

fun fileUri(context: Context, file: File): Uri =
    FileProvider.getUriForFile(context, "${context.packageName}.files", file)

/** Opens a scanned page in the phone's image or PDF viewer. */
fun openFile(context: Context, file: File) {
    val type = if (file.extension.equals("pdf", true)) "application/pdf" else "image/jpeg"
    val intent = Intent(Intent.ACTION_VIEW)
        .setDataAndType(fileUri(context, file), type)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    try {
        context.startActivity(intent)
    } catch (e: ActivityNotFoundException) {
        Toast.makeText(context, tr("Ni aplikacije za odpiranje te datoteke."), Toast.LENGTH_SHORT).show()
    }
}

/** Small "label: value" line for detail screens; hidden when the value is empty. */
@Composable
fun InfoRow(label: String, value: String?) {
    if (value.isNullOrBlank()) return
    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(0.42f))
        Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = androidx.compose.ui.text.font.FontWeight.Medium, modifier = Modifier.weight(0.58f))
    }
}

fun formatMoney(value: Double?, currency: String = "EUR"): String? =
    value?.let { "%,.2f".format(I18n.locale, it) + if (currency == "EUR") " €" else " $currency" }
