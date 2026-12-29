package com.muri.carlog.ui

import android.bluetooth.BluetoothAdapter
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.muri.carlog.core.ObdAdapter
import com.muri.carlog.core.ObdAdapters
import com.muri.carlog.core.ObdConnection
import com.muri.carlog.core.Status
import com.muri.carlog.core.WifiObd
import com.muri.carlog.obd.ObdBluetooth
import com.muri.carlog.obd.ObdDevice
import kotlinx.coroutines.launch
import com.muri.carlog.core.tr

/** Settings: which OBD adapter model, and which Bluetooth device or Wi-Fi address it is. */
@Composable
fun ObdSettingsSection(vm: AppViewModel) {
    val obd = vm.obd
    val adapter = obd.adapter
    var pickAdapter by remember { mutableStateOf(false) }
    var pickDevice by remember { mutableStateOf(false) }
    FormSection(
        tr("Vmesnik OBD"), ChipIcon,
        hint = tr("Vmesnik v vtičnici OBD (pod volanom) sporoča kode napak, pripravljenost za tehnični pregled in podatke motorja v živo. Podprti so vmesniki ELM327 prek Bluetootha, Bluetootha LE in Wi-Fi: Carly, Vgate, vLinker, OBDLink, Veepeak, Konnwei in splošni."),
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerHighest, shape = MaterialTheme.shapes.small,
            modifier = Modifier.fillMaxWidth().clickable { pickAdapter = true },
        ) {
            Row(Modifier.padding(14.dp, 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(tr("Model vmesnika"), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(adapter?.name ?: tr("Ni izbran"), style = MaterialTheme.typography.bodyLarge)
                }
                Icon(Icons.Default.ArrowDropDown, tr("Izberi model"))
            }
        }
        if (adapter != null) {
            if (adapter.note.isNotBlank()) SmallHint(adapter.note)
            val bluetooth = adapter.connections.any { it == ObdConnection.BLE || it == ObdConnection.CLASSIC }
            if (bluetooth) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconBubble(BluetoothIcon, MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.primaryContainer, 32.dp, 18.dp)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(obd.deviceName.ifBlank { tr("Naprava ni izbrana") }, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (obd.deviceAddress.isNotBlank()) {
                            Text(
                                "${obd.deviceAddress} · ${if (obd.deviceBle) "Bluetooth LE" else "Bluetooth"}",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    FilledTonalButton(onClick = { pickDevice = true }) { Text(if (obd.deviceAddress.isBlank()) tr("Izberi") else tr("Zamenjaj")) }
                }
            }
            if (ObdConnection.WIFI in adapter.connections) {
                TextInput(tr("Naslov vmesnika (Wi-Fi)"), obd.wifiAddress, { obd.setWifi(it) })
                SmallHint(tr("Pustite prazno za {0}:{1}. Telefon se mora prej povezati v Wi-Fi omrežje vmesnika.", WifiObd.DEFAULT_HOST, WifiObd.DEFAULT_PORT))
            }
        }
    }
    if (pickAdapter) {
        AdapterDialog(adapter?.id, onPick = { obd.chooseAdapter(it.id); pickAdapter = false }, onDismiss = { pickAdapter = false })
    }
    if (pickDevice && adapter != null) {
        DeviceDialog(obd, adapter, onPick = { obd.chooseDevice(it); pickDevice = false }, onDismiss = { pickDevice = false })
    }
}

@Composable
private fun SmallHint(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun AdapterDialog(selected: String?, onPick: (ObdAdapter) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("Model vmesnika")) },
        text = {
            Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState())) {
                ObdAdapters.all.forEach { a ->
                    Row(
                        Modifier.fillMaxWidth().clickable { onPick(a) }.padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = a.id == selected, onClick = { onPick(a) })
                        Spacer(Modifier.width(6.dp))
                        Column(Modifier.weight(1f)) {
                            Text(a.name, style = MaterialTheme.typography.bodyLarge)
                            Text(a.connections.joinToString(", ") { it.label }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                SmallHint(tr("Ni vašega modela? Skoraj vsi poceni vmesniki so ELM327: izberite splošnega z enako vrsto povezave."))
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(tr("Zapri")) } },
    )
}

@Composable
private fun DeviceDialog(obd: ObdController, adapter: ObdAdapter, onPick: (ObdDevice) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val bt = obd.bluetooth
    var granted by remember { mutableStateOf(bt.hasPermissions()) }
    var enabled by remember { mutableStateOf(bt.enabled) }
    var refresh by remember { mutableStateOf(0) }
    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted = bt.hasPermissions() }
    val enable = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { enabled = bt.enabled }
    LaunchedEffect(Unit) { if (!granted) permissions.launch(ObdBluetooth.permissions()) }
    val bonded = remember(granted, enabled, refresh) { if (granted && enabled) bt.bonded() else emptyList() }
    val found = remember { mutableStateListOf<ObdDevice>() }
    var scanning by remember { mutableStateOf(false) }
    var scanError by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val ble = ObdConnection.BLE in adapter.connections

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("Naprava Bluetooth")) },
        text = {
            Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                when {
                    !bt.available -> SmallHint(tr("Ta telefon nima Bluetootha."))
                    !granted -> {
                        SmallHint(tr("Za iskanje vmesnika aplikacija potrebuje dovoljenje za naprave v bližini."))
                        Button(onClick = { permissions.launch(ObdBluetooth.permissions()) }) { Text(tr("Dovoli")) }
                    }
                    !enabled -> {
                        SmallHint(tr("Bluetooth je izklopljen."))
                        Button(onClick = { enable.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE)) }) { Text(tr("Vklopi Bluetooth")) }
                    }
                    else -> {
                        Text(tr("Seznanjene naprave"), style = MaterialTheme.typography.labelLarge)
                        if (bonded.isEmpty()) {
                            SmallHint(tr("Ni seznanjenih naprav. Klasične vmesnike seznanite v nastavitvah telefona (PIN je običajno 1234 ali 0000)."))
                        }
                        bonded.forEach { DeviceRow(it, adapter, onPick) }
                        Row {
                            TextButton(onClick = { runCatching { context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) } }) { Text(tr("Nastavitve Bluetooth")) }
                            TextButton(onClick = { refresh++ }) { Text(tr("Osveži")) }
                        }
                        if (ble) {
                            HorizontalDivider()
                            Text(tr("Naprave Bluetooth LE v bližini"), style = MaterialTheme.typography.labelLarge)
                            SmallHint(tr("Vmesniki Bluetooth LE (npr. Carly, iCar Pro BLE, OBDLink CX) se ne seznanijo v nastavitvah telefona: poiščite jih tukaj, ko so v vtičnici."))
                            found.sortedByDescending { ObdAdapters.looksLikeObd(it.name) }.forEach { DeviceRow(it, adapter, onPick) }
                            scanError?.let { SmallHint(it) }
                            OutlinedButton(
                                enabled = !scanning,
                                onClick = {
                                    scope.launch {
                                        scanning = true
                                        scanError = null
                                        try {
                                            bt.scanBle(10_000) { d -> if (found.none { it.address == d.address }) found.add(d) }
                                            if (found.isEmpty()) scanError = tr("Ni najdenih naprav. Je vmesnik v vtičnici in kontakt vklopljen?")
                                        } catch (e: Exception) {
                                            scanError = e.message
                                        } finally {
                                            scanning = false
                                        }
                                    }
                                },
                            ) {
                                if (scanning) {
                                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                                    Spacer(Modifier.width(8.dp))
                                    Text(tr("Iščem …"))
                                } else {
                                    Text(tr("Išči naprave"))
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(tr("Zapri")) } },
    )
}

@Composable
private fun DeviceRow(d: ObdDevice, adapter: ObdAdapter, onPick: (ObdDevice) -> Unit) {
    val likely = ObdAdapters.matches(adapter, d.name)
    val obdLike = likely || ObdAdapters.looksLikeObd(d.name)
    Row(
        Modifier.fillMaxWidth().clickable { onPick(d) }.padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(d.name, style = MaterialTheme.typography.bodyLarge, fontWeight = if (obdLike) FontWeight.Medium else FontWeight.Normal)
            Text("${d.address} · ${if (d.ble) "Bluetooth LE" else "Bluetooth"}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (likely) StatusPill(Status.OK, tr("ta model")) else if (obdLike) InfoPill("OBD")
    }
}
