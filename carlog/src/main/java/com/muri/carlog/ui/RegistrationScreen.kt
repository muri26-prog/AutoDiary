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
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.muri.carlog.core.Vehicle
import com.muri.carlog.core.fmt
import com.muri.carlog.core.tr

/** Card in the Data tab: the stored registration certificate and the scan button. */
@Composable
fun RegistrationCard(vm: AppViewModel, vehicle: Vehicle) {
    val context = LocalContext.current
    TitledCard(tr("Prometno dovoljenje"), CameraIcon) {
        if (vehicle.registrationPages.isEmpty()) {
            Text(
                tr("Slikajte prometno dovoljenje (obe strani). Aplikacija prebere VIN, registrsko oznako, znamko, model, datume registracije, motor, moč, prostornino, gorivo, emisijski razred in mase ter z njimi dopolni podatke vozila. Pred shranjevanjem jih preverite."),
                style = MaterialTheme.typography.bodyMedium,
            )
        } else {
            vehicle.registrationScanned?.let {
                Text(tr("Skenirano {0}", fmt(it)), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(vehicle.registrationPages) { name ->
                    val file = vm.store.attachmentFile(name)
                    PageThumb(file, Modifier.size(96.dp, 128.dp)) { openFile(context, file) }
                }
            }
        }
        InfoRow(tr("Registrska oznaka"), vehicle.plate)
        InfoRow(tr("Prva registracija"), vehicle.firstRegistration?.let(::fmt))
        InfoRow(tr("Registracija do"), vehicle.registrationExpiry?.let(::fmt))
        Button(onClick = { vm.startRegistrationScan(vehicle.id) }, modifier = Modifier.fillMaxWidth()) {
            Text(if (vehicle.registrationPages.isEmpty()) tr("Skeniraj prometno dovoljenje") else tr("Skeniraj znova"))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RegistrationScanScreen(vm: AppViewModel, vehicle: Vehicle) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(tr("Prometno dovoljenje")) },
                navigationIcon = { IconButton(onClick = { vm.back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, tr("Nazaj")) } },
            )
        },
    ) { padding ->
        AppDialogs(vm)
        Column(
            Modifier.fillMaxSize().padding(padding).padding(16.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(vehicle.title + vehicle.plate.takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty(), style = MaterialTheme.typography.titleMedium)
            Text(
                tr("Slikajte obe strani prometnega dovoljenja ali izberite sliko ali PDF. Prebrani podatki se odprejo v urejanju vozila, kjer jih preverite in shranite; prazna polja se dopolnijo, prebrane vrednosti nadomestijo stare."),
                style = MaterialTheme.typography.bodyMedium,
            )
            PageCollector(vm, cameraLabel = if (vm.pages.isEmpty()) tr("Slikaj") else tr("Slikaj naslednjo stran"))
            Button(
                onClick = { vm.readRegistration(vehicle.id) },
                enabled = vm.pages.isNotEmpty(),
                modifier = Modifier.fillMaxWidth(),
            ) { Text(if (vm.hasAi) tr("Preberi s {0}", vm.aiName) else tr("Preberi na telefonu (brezplačno)")) }
            if (vm.hasAi) {
                OutlinedButton(
                    onClick = { vm.readRegistration(vehicle.id, useAi = false) },
                    enabled = vm.pages.isNotEmpty(),
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(tr("Preberi na telefonu (brezplačno, brez AI)")) }
            }
            OutlinedButton(
                onClick = { vm.keepRegistrationPages(vehicle.id) },
                enabled = vm.pages.isNotEmpty(),
                modifier = Modifier.fillMaxWidth(),
            ) { Text(tr("Shrani slike in vpiši ročno")) }
            Text(
                tr("Prometno dovoljenje vsebuje osebne podatke lastnika. Slike ostanejo le na tem telefonu; pri branju z AI se pošljejo izbranemu ponudniku samo za branje."),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
