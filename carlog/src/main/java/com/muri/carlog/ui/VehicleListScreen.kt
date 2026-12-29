package com.muri.carlog.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.muri.carlog.core.ReminderEngine
import com.muri.carlog.core.Status
import com.muri.carlog.core.Vehicle
import com.muri.carlog.core.fmtKm
import java.time.LocalDate
import com.muri.carlog.core.tr

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VehicleListScreen(vm: AppViewModel) {
    // Reminders arrive as notifications, which need permission on Android 13+.
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33) permission.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val vehicles = vm.data.vehicles.sortedBy { it.title }
    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        topBar = {
            LargeTopAppBar(
                title = { Text(if (vehicles.isEmpty()) tr("Avto Dnevnik") else tr("Moja vozila")) },
                actions = { IconButton(onClick = { vm.open(Screen.Settings) }) { Icon(Icons.Default.Settings, tr("Nastavitve")) } },
                scrollBehavior = scroll,
            )
        },
        floatingActionButton = {
            if (vehicles.isNotEmpty()) {
                ExtendedFloatingActionButton(
                    onClick = { vm.startVehicleEdit(null) },
                    icon = { Icon(Icons.Default.Add, null) },
                    text = { Text(tr("Dodaj vozilo")) },
                )
            }
        },
    ) { padding ->
        AppDialogs(vm)
        if (vehicles.isEmpty()) {
            Column(
                Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.Center,
            ) {
                EmptyState(
                    icon = CarIcon,
                    title = tr("Dodajte svoje prvo vozilo"),
                    text = tr("Vpišite VIN ali slikajte prometno dovoljenje. Nato slikajte servisne naloge, aplikacija pa sestavi zgodovino in vas opomni na servis, pnevmatike in registracijo."),
                ) {
                    Button(onClick = { vm.startVehicleEdit(null) }, contentPadding = PaddingValues(horizontal = 28.dp, vertical = 14.dp)) {
                        Icon(Icons.Default.Add, null)
                        Spacer(Modifier.width(8.dp))
                        Text(tr("Dodaj vozilo"))
                    }
                    Spacer(Modifier.size(28.dp))
                    FeatureRow(tr("VIN in prometno dovoljenje"), tr("Podatki o vozilu brez tipkanja, brezplačno"))
                    FeatureRow(tr("Servisna zgodovina"), tr("Slikajte nalog ali račun, besedilo prebere telefon"))
                    FeatureRow(tr("Opomniki in odpoklici"), tr("Servis, pnevmatike, registracija, evropski odpoklici"))
                }
            }
        } else {
            LazyColumn(
                Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 104.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(vehicles, key = { it.id }) { vehicle -> VehicleCard(vm, vehicle) }
            }
        }
    }
}

@Composable
private fun FeatureRow(title: String, text: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        IconBubble(Status.OK.icon(), MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.primaryContainer, 32.dp, 18.dp)
        Spacer(Modifier.width(12.dp))
        Column {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun VehicleCard(vm: AppViewModel, vehicle: Vehicle) {
    val reminders = vm.reminders(vehicle)
    val overdue = reminders.count { it.status == Status.OVERDUE }
    val soon = reminders.count { it.status == Status.DUE_SOON }
    val recalls = vehicle.insights?.recalls?.size ?: 0
    val km = ReminderEngine.estimateKm(vehicle, vm.records(vehicle.id), LocalDate.now())?.km
    val next = reminders.filter { it.status == Status.OVERDUE || it.status == Status.DUE_SOON }.sortedBy { it.status.rank }.take(2)

    AppCard(onClick = { vm.open(Screen.VehicleDetail(vehicle.id)) }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            VehicleAvatar(vehicle.profile?.imageUrl, 64.dp)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(vehicle.title.ifBlank { tr("Vozilo") }, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val sub = listOfNotNull(vehicle.year?.toString(), vehicle.engine.ifBlank { null }, km?.let { fmtKm(it) }).joinToString(" · ")
                if (sub.isNotBlank()) {
                    Text(sub, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 4.dp)) {
            if (vehicle.plate.isNotBlank()) InfoPill(vehicle.plate, color = MaterialTheme.colorScheme.secondaryContainer)
            when {
                overdue > 0 -> StatusPill(Status.OVERDUE, tr("Zapadlo: {0}", overdue))
                soon > 0 -> StatusPill(Status.DUE_SOON, tr("Kmalu: {0}", soon))
                else -> StatusPill(Status.OK, tr("Vse v redu"))
            }
            if (overdue > 0 && soon > 0) StatusPill(Status.DUE_SOON, tr("Kmalu: {0}", soon))
            if (recalls > 0) StatusPill(Status.CHECK, tr("Odpoklici: {0}", recalls))
        }
        if (next.isNotEmpty()) {
            HorizontalDivider(Modifier.padding(vertical = 6.dp), color = MaterialTheme.colorScheme.outlineVariant)
            next.forEach { r ->
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 2.dp)) {
                    Icon(r.category.icon(), null, tint = r.status.color(), modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(10.dp))
                    Text(r.title, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(r.status.label, style = MaterialTheme.typography.labelMedium, color = r.status.color())
                }
            }
        }
    }
}
