package com.muri.carlog.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.muri.carlog.core.ServiceRecord
import com.muri.carlog.core.fmt
import com.muri.carlog.core.fmtKm
import com.muri.carlog.core.tr

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecordDetailScreen(vm: AppViewModel, record: ServiceRecord) {
    val context = LocalContext.current
    var confirmDelete by remember { mutableStateOf(false) }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(fmt(record.date)) },
                navigationIcon = { IconButton(onClick = { vm.back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, tr("Nazaj")) } },
                actions = {
                    IconButton(onClick = { vm.startRecordEdit(record.vehicleId, record.id) }) { Icon(Icons.Default.Edit, tr("Uredi")) }
                    IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Default.Delete, tr("Izbriši")) }
                },
            )
        },
    ) { padding ->
        AppDialogs(vm)
        Column(
            Modifier.fillMaxSize().padding(padding).padding(16.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            InfoRow(tr("Vozilo"), vm.vehicle(record.vehicleId)?.title)
            InfoRow(tr("Datum"), fmt(record.date))
            InfoRow(tr("Kilometri"), record.km?.let(::fmtKm))
            InfoRow(tr("Servis"), record.workshop)
            InfoRow(tr("Dokument"), record.documentNumber)
            InfoRow(tr("Skupaj"), formatMoney(record.totalCost, record.currency))
            InfoRow(tr("Vir"), if (record.scanned) tr("skenirano") else tr("ročni vnos"))

            if (record.attachments.isNotEmpty()) {
                SectionTitle(tr("Skenirane strani"))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(record.attachments) { name ->
                        val file = vm.store.attachmentFile(name)
                        PageThumb(file, Modifier.size(96.dp, 128.dp)) { openFile(context, file) }
                    }
                }
            }

            SectionTitle(tr("Opravljena dela"))
            if (record.items.isEmpty()) Text(tr("Ni vpisanih del."), style = MaterialTheme.typography.bodyMedium)
            record.items.forEach { item ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp)) {
                        Text(item.category.label, style = MaterialTheme.typography.titleSmall)
                        if (item.description.isNotBlank()) Text(item.description, style = MaterialTheme.typography.bodyMedium)
                        val meta = listOfNotNull(
                            item.position.ifBlank { null },
                            item.quantity.ifBlank { null },
                            item.partNumber.ifBlank { null }?.let { tr("št. dela {0}", it) },
                            formatMoney(item.cost, record.currency),
                            // Price per piece when more than one: "2 kom" for 403,16 is 201,58 each.
                            Regex("^(\\d+(?:[.,]\\d+)?)").find(item.quantity.trim())?.groupValues?.get(1)?.replace(',', '.')?.toDoubleOrNull()
                                ?.takeIf { it > 1 && item.cost != null }?.let { n -> tr("{0} na enoto", formatMoney(item.cost!! / n, record.currency)) },
                        ).joinToString(" · ")
                        if (meta.isNotBlank()) Text(meta, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            if (record.recommendations.isNotEmpty()) {
                SectionTitle(tr("Priporočila servisa"))
                record.recommendations.forEach { Text("• $it", style = MaterialTheme.typography.bodyMedium) }
            }
            if (record.nextServiceDate != null || record.nextServiceKm != null) {
                SectionTitle(tr("Naslednji servis"))
                Text(
                    listOfNotNull(record.nextServiceDate?.let(::fmt), record.nextServiceKm?.let(::fmtKm)).joinToString(tr(" ali ")),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            if (record.notes.isNotBlank()) {
                SectionTitle(tr("Opombe"))
                Text(record.notes, style = MaterialTheme.typography.bodyMedium)
            }
            if (record.scanText.isNotBlank()) {
                var showText by remember { mutableStateOf(false) }
                TextButton(onClick = { showText = !showText }, contentPadding = PaddingValues(horizontal = 0.dp)) {
                    Text(if (showText) tr("Skrij prebrano besedilo") else tr("Pokaži prebrano besedilo dokumenta"))
                }
                if (showText) {
                    Card(Modifier.fillMaxWidth()) {
                        SelectionContainer {
                            Text(record.scanText, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace, modifier = Modifier.padding(12.dp))
                        }
                    }
                }
            }
        }
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(tr("Izbrišem zapis?")) },
            text = { Text(tr("Zapis z dne {0} in njegove skenirane strani bodo izbrisani. Tega ni mogoče razveljaviti.", fmt(record.date))) },
            confirmButton = { TextButton(onClick = { confirmDelete = false; vm.deleteRecord(record.id) }) { Text(tr("Izbriši")) } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(tr("Prekliči")) } },
        )
    }
}
