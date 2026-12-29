package com.muri.carlog.ui

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import com.muri.carlog.core.VinDecoder
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Create
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Surface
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
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VehicleEditScreen(vm: AppViewModel, draft: VehicleDraft) {
    val v = draft.vehicle
    val context = LocalContext.current
    var confirmDelete by remember { mutableStateOf(false) }
    // Pages collected here are only for reading vehicle data; drop leftovers when leaving.
    DisposableEffect(Unit) { onDispose { vm.clearPages() } }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (draft.isNew) "Novo vozilo" else "Uredi vozilo") },
                navigationIcon = { IconButton(onClick = { vm.back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Nazaj") } },
                actions = {
                    if (!draft.isNew) IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Default.Delete, "Izbriši") }
                },
            )
        },
        bottomBar = {
            SaveBar("Shrani vozilo", { vm.saveVehicle() }, enabled = v.make.isNotBlank() || v.model.isNotBlank() || v.vin.isNotBlank())
        },
    ) { padding ->
        AppDialogs(vm)
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Live preview of what is being entered.
            AppCard(color = MaterialTheme.colorScheme.primaryContainer) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    VehicleAvatar(v.profile?.imageUrl, 60.dp)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            v.title.ifBlank { if (draft.isNew) "Novo vozilo" else "Vozilo" },
                            style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                        Text(
                            v.subtitle.ifBlank { "Slikajte dokument ali vpišite VIN, ostalo izpolnim sam." },
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    }
                }
            }

            FormSection(
                "Hitri vnos", CameraIcon,
                hint = "Slikajte prometno dovoljenje, tablico z VIN (pod vetrobranskim steklom, na stebričku vrat) " +
                    "ali števec kilometrov. Aplikacija prebere podatke in izpolni polja spodaj, ki jih nato preverite.",
            ) {
                PageCollector(vm, cameraLabel = "Slikaj dokument")
                if (vm.pages.isNotEmpty()) {
                    Button(onClick = { vm.readVehicleFromPages() }, modifier = Modifier.fillMaxWidth()) {
                        Text(if (vm.hasAi) "Preberi podatke s ${vm.aiName}" else "Preberi podatke na telefonu (brezplačno)")
                    }
                    if (vm.hasAi) {
                        OutlinedButton(onClick = { vm.readVehicleFromPages(useAi = false) }, modifier = Modifier.fillMaxWidth()) {
                            Text("Preberi na telefonu (brezplačno, brez AI)")
                        }
                    }
                }
            }

            FormSection("VIN (številka šasije)", Icons.Default.Search, hint = "Iz VIN-a brezplačno pridobim znamko, model, letnik, motor in še več.") {
                TextInput("VIN (17 znakov)", v.vin, { value -> vm.updateVehicleDraft { it.copy(vin = value.uppercase()) } })
                FilledTonalButton(onClick = { vm.decodeVin() }, modifier = Modifier.fillMaxWidth(), enabled = v.vin.isNotBlank()) {
                    Icon(Icons.Default.Search, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Pridobi podatke iz VIN")
                }
                draft.aiNote?.takeIf { it.isNotBlank() }?.let { note ->
                    Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = MaterialTheme.shapes.small) {
                        Text(note, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(12.dp))
                    }
                }
                v.profile?.takeIf { it.specs.isNotEmpty() }?.let { p ->
                    Text(
                        "Zbranih ${p.specs.size} podatkov" + (if (p.safety != null) ", ocene varnosti" else "") +
                            (if (p.about.isNotBlank()) ", opis modela" else "") + ". Po shranjevanju so v zavihku Podatki.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary,
                    )
                }
                if (v.vin.length >= 11) {
                    var decoders by remember { mutableStateOf(false) }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column {
                            TextButton(onClick = { decoders = true }) { Text("Spletni dekoderji") }
                            DropdownMenu(expanded = decoders, onDismissRequest = { decoders = false }) {
                                WEB_DECODERS.forEach { (name, url) ->
                                    DropdownMenuItem(text = { Text(name) }, onClick = {
                                        decoders = false
                                        if (url.isBlank()) {
                                            openDecoder(context, v.vin, url)
                                        } else {
                                            // In-app browser: types the VIN and reads the result by itself.
                                            copyVin(context, v.vin)
                                            vm.open(Screen.WebDecoder(name, url))
                                        }
                                    })
                                }
                            }
                        }
                        TextButton(onClick = {
                            val clip = context.getSystemService(ClipboardManager::class.java)?.primaryClip
                            vm.applyDecoderText(clip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString())
                        }) { Text("Prilepi rezultat") }
                    }
                    Text(
                        "Dekoder se odpre v aplikaciji, sam vpiše VIN in prevzame rezultat. Če stran tega ne dovoli, " +
                            "rezultat kopirajte in tapnite \"Prilepi rezultat\".",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            FormSection("Vozilo", CarIcon) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextInput("Znamka", v.make, { value -> vm.updateVehicleDraft { it.copy(make = value) } }, Modifier.weight(1f))
                    TextInput("Model", v.model, { value -> vm.updateVehicleDraft { it.copy(model = value) } }, Modifier.weight(1f))
                }
                TextInput("Različica / generacija", v.variant, { value -> vm.updateVehicleDraft { it.copy(variant = value) } })
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NumberField("Letnik", v.year, { value -> vm.updateVehicleDraft { it.copy(year = value) } }, Modifier.weight(1f))
                    TextInput("Registrska oznaka", v.plate, { value -> vm.updateVehicleDraft { it.copy(plate = value.uppercase()) } }, Modifier.weight(1f))
                }
                TextInput("Motor (npr. 2.0 TDI)", v.engine, { value -> vm.updateVehicleDraft { it.copy(engine = value) } })
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextInput("Oznaka motorja", v.engineCode, { value -> vm.updateVehicleDraft { it.copy(engineCode = value.uppercase()) } }, Modifier.weight(1f))
                    TextInput("Gorivo", v.fuel, { value -> vm.updateVehicleDraft { it.copy(fuel = value) } }, Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NumberField("Moč", v.powerKw, { value -> vm.updateVehicleDraft { it.copy(powerKw = value) } }, Modifier.weight(1f), suffix = "kW")
                    NumberField("Prostornina", v.displacementCcm, { value -> vm.updateVehicleDraft { it.copy(displacementCcm = value) } }, Modifier.weight(1f), suffix = "ccm")
                }
                TextInput("Menjalnik", v.transmission, { value -> vm.updateVehicleDraft { it.copy(transmission = value) } })
                DateField("Prva registracija", v.firstRegistration, { value -> vm.updateVehicleDraft { it.copy(firstRegistration = value) } })
            }

            FormSection("Stanje in roki", SpeedIcon, hint = "Iz teh podatkov nastanejo opomniki za registracijo, zavarovanje in pnevmatike.") {
                NumberField("Trenutni kilometri", v.currentKm, { value ->
                    vm.updateVehicleDraft { it.copy(currentKm = value, currentKmDate = java.time.LocalDate.now()) }
                }, suffix = "km")
                DateField("Registracija / tehnični pregled velja do", v.registrationExpiry, { value -> vm.updateVehicleDraft { it.copy(registrationExpiry = value) } })
                DateField("Zavarovanje velja do", v.insuranceExpiry, { value -> vm.updateVehicleDraft { it.copy(insuranceExpiry = value) } })
                SwitchRow(
                    "Sezonska menjava pnevmatik", "Izklopite za celoletne pnevmatike.", v.seasonalTyres,
                ) { value -> vm.updateVehicleDraft { it.copy(seasonalTyres = value) } }
            }

            FormSection("Opombe", Icons.Default.Create) {
                TextInput("Opombe", v.notes, { value -> vm.updateVehicleDraft { it.copy(notes = value) } }, singleLine = false)
            }
            Spacer(Modifier.size(8.dp))
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Izbrišem vozilo?") },
            text = { Text("Vozilo ${v.title} in vsa njegova zgodovina (tudi skenirani dokumenti) bodo izbrisani s telefona. Tega ni mogoče razveljaviti.") },
            confirmButton = { TextButton(onClick = { vm.deleteVehicle(v.id) }) { Text("Izbriši") } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Prekliči") } },
        )
    }
}

/** Copies the VIN and opens a web search for it, where free VIN decoder sites show up. */
/** Free web VIN decoders. They have no free API: the user pastes the VIN there and copies the result back. */
private val WEB_DECODERS = listOf(
    "vindecoder.pl" to "https://vindecoder.pl/en",
    "VINDecoderz" to "https://www.vindecoderz.com/",
    "carVertical (osnovni podatki)" to "https://www.carvertical.com/vin-decoder",
    "Vincario (vindecoder.eu)" to "https://vincario.com/vin-decoder/",
    "Iskanje Google" to "",
)

private fun copyVin(context: Context, vin: String): String {
    val clean = VinDecoder.normalize(vin)
    context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("VIN", clean))
    return clean
}

private fun openDecoder(context: Context, vin: String, url: String) {
    val clean = copyVin(context, vin)
    Toast.makeText(context, "VIN kopiran: prilepite ga na strani", Toast.LENGTH_SHORT).show()
    val uri = Uri.parse(url.ifBlank { "https://www.google.com/search?q=" + Uri.encode("VIN decoder $clean") })
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, uri))
    } catch (e: ActivityNotFoundException) {
        Toast.makeText(context, "Ni brskalnika.", Toast.LENGTH_SHORT).show()
    }
}
