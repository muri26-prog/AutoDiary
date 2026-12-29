package com.muri.carlog.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.muri.carlog.core.OcrParser
import com.muri.carlog.core.Category
import com.muri.carlog.core.ServiceItem
import com.muri.carlog.core.VinDecoder
import com.muri.carlog.core.tr

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecordEditScreen(vm: AppViewModel, draft: RecordDraft) {
    val r = draft.record
    val vehicle = vm.vehicle(r.vehicleId)
    val context = LocalContext.current
    var confirmDiscard by remember { mutableStateOf(false) }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (draft.scan != null) tr("Preveri prebrano") else if (draft.isNew) tr("Nov zapis") else tr("Uredi zapis")) },
                navigationIcon = {
                    IconButton(onClick = { if (draft.isNew) confirmDiscard = true else vm.discardRecordDraft() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, tr("Nazaj"))
                    }
                },
            )
        },
        bottomBar = { SaveBar(tr("Shrani v zgodovino"), { vm.saveRecord() }) },
    ) { padding ->
        AppDialogs(vm)
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            vehicle?.let { car ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    VehicleAvatar(car.profile?.imageUrl, 40.dp)
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(car.title, style = MaterialTheme.typography.titleMedium)
                        if (car.plate.isNotBlank()) Text(car.plate, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            draft.scan?.let { scan ->
                val warnings = buildList {
                    if (scan.documentType == "not_service") add(tr("{0} meni, da to ni servisni dokument.", vm.aiName))
                    if (scan.vin.isNotBlank() && vehicle != null && vehicle.vin.isNotBlank() &&
                        VinDecoder.normalize(vehicle.vin) != scan.vin
                    ) add(tr("VIN na dokumentu ({0}) se ne ujema z VIN vozila ({1}).", scan.vin, vehicle.vin))
                    if (scan.confidence == "low" && scan.readBy != OcrParser.PHONE) add(tr("Branje je negotovo: preverite vse podatke."))
                    addAll(scan.warnings)
                    scan.rawText?.let { add(tr("{0} ni vrnil strukturiranih podatkov:\n{1}", vm.aiName, it)) }
                }
                AppCard(color = if (warnings.isEmpty()) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.errorContainer) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(if (warnings.isEmpty()) Icons.Default.CheckCircle else Icons.Default.Warning, null, Modifier.size(20.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(tr("Dokument je prebran"), style = MaterialTheme.typography.titleSmall)
                        }
                        Text(
                            if (scan.readBy == OcrParser.PHONE) tr("Telefon je prebral besedilo brez AI. Preverite in popravite podatke, nato shranite.")
                            else tr("{0} je prebral dokument. Preverite in popravite podatke, nato shranite.", vm.aiName),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        warnings.forEach { w ->
                            Row(verticalAlignment = Alignment.Top) {
                                Icon(Icons.Default.Warning, null, modifier = Modifier.size(16.dp).padding(top = 2.dp))
                                Text(" $w", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
            if (draft.pages.isNotEmpty()) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(draft.pages, key = { it.absolutePath }) { page ->
                        PageThumb(page, Modifier.size(84.dp, 112.dp)) { openFile(context, page) }
                    }
                }
            }

            FormSection(tr("Dokument"), ReceiptIcon) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DateField(tr("Datum"), r.date, { d -> if (d != null) vm.updateRecordDraft { it.copy(date = d) } }, Modifier.weight(1f), clearable = false)
                    NumberField(tr("Kilometri"), r.km, { km -> vm.updateRecordDraft { it.copy(km = km) } }, Modifier.weight(1f), suffix = "km")
                }
                TextInput(tr("Servis / delavnica"), r.workshop, { s -> vm.updateRecordDraft { it.copy(workshop = s) } })
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextInput(tr("Št. dokumenta"), r.documentNumber, { s -> vm.updateRecordDraft { it.copy(documentNumber = s) } }, Modifier.weight(1f))
                    AmountField(tr("Skupaj"), r.totalCost, { c -> vm.updateRecordDraft { it.copy(totalCost = c) } }, Modifier.weight(1f))
                }
            }

            FormSection(tr("Opravljena dela"), Icons.Default.Build, hint = if (r.items.isEmpty()) tr("Dodajte vsaj eno delo, da se izračunajo naslednji roki.") else null) {
                r.items.forEachIndexed { index, item ->
                    ItemEditor(
                        item = item,
                        onChange = { changed -> vm.updateRecordDraft { rec -> rec.copy(items = rec.items.toMutableList().also { it[index] = changed }) } },
                        onDelete = { vm.updateRecordDraft { rec -> rec.copy(items = rec.items.filterIndexed { i, _ -> i != index }) } },
                    )
                }
                OutlinedButton(onClick = { vm.updateRecordDraft { it.copy(items = it.items + ServiceItem()) } }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.Add, null)
                    Text(tr(" Dodaj delo"))
                }
            }

            FormSection(
                tr("Priporočila servisa"), Icons.Default.Info,
                hint = tr("Kar je servis priporočil, a ni opravil. Ena vrstica = eno priporočilo; prikažejo se kot opomniki \"Preveri\"."),
            ) {
                TextInput(
                    tr("Priporočila"), r.recommendations.joinToString("\n"),
                    { s -> vm.updateRecordDraft { it.copy(recommendations = s.lines().map(String::trim).filter(String::isNotBlank)) } },
                    singleLine = false,
                )
            }

            FormSection(tr("Naslednji servis"), Icons.Default.DateRange, hint = tr("Če je na dokumentu naveden, ima prednost pred splošnim intervalom.")) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DateField(tr("Datum"), r.nextServiceDate, { d -> vm.updateRecordDraft { it.copy(nextServiceDate = d) } }, Modifier.weight(1f))
                    NumberField(tr("Pri km"), r.nextServiceKm, { km -> vm.updateRecordDraft { it.copy(nextServiceKm = km) } }, Modifier.weight(1f), suffix = "km")
                }
                TextInput(tr("Opombe"), r.notes, { s -> vm.updateRecordDraft { it.copy(notes = s) } }, singleLine = false)
            }
            Spacer(Modifier.size(8.dp))
        }
    }
    if (confirmDiscard) {
        AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            title = { Text(tr("Zavržem vnos?")) },
            text = { Text(tr("Podatki in skenirane strani tega vnosa ne bodo shranjeni.")) },
            confirmButton = { TextButton(onClick = { confirmDiscard = false; vm.discardRecordDraft() }) { Text(tr("Zavrzi")) } },
            dismissButton = { TextButton(onClick = { confirmDiscard = false }) { Text(tr("Nadaljuj urejanje")) } },
        )
    }
}

@Composable
private fun ItemEditor(item: ServiceItem, onChange: (ServiceItem) -> Unit, onDelete: () -> Unit) {
    Card(
        Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHighest),
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(item.category.icon(), null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                CategoryPicker(item.category, { onChange(item.copy(category = it)) }, Modifier.weight(1f))
                IconButton(onClick = onDelete) { Icon(Icons.Default.Delete, tr("Odstrani delo")) }
            }
            TextInput(tr("Opis"), item.description, { onChange(item.copy(description = it)) }, singleLine = false)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextInput(tr("Količina"), item.quantity, { onChange(item.copy(quantity = it)) }, Modifier.weight(1f))
                AmountField(tr("Cena"), item.cost, { onChange(item.copy(cost = it)) }, Modifier.weight(1f))
            }
            TextInput(tr("Št. dela"), item.partNumber, { onChange(item.copy(partNumber = it)) })
        }
    }
}

@Composable
fun CategoryPicker(value: Category, onChange: (Category) -> Unit, modifier: Modifier = Modifier) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.small) {
            Text(value.label, modifier = Modifier.weight(1f))
            Icon(Icons.Default.ArrowDropDown, null)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            Category.entries.forEach { c ->
                DropdownMenuItem(
                    text = { Text(c.label) }, onClick = { onChange(c); open = false },
                    leadingIcon = { Icon(c.icon(), null, Modifier.size(18.dp)) },
                )
            }
        }
    }
}
