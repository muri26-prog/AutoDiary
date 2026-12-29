package com.muri.carlog.ui

import android.bluetooth.BluetoothAdapter
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.muri.carlog.core.ObdAnalysis
import com.muri.carlog.core.ObdCode
import com.muri.carlog.core.ObdFinding
import com.muri.carlog.core.ObdPid
import com.muri.carlog.core.ObdPids
import com.muri.carlog.core.ObdReport
import com.muri.carlog.core.PidGroup
import com.muri.carlog.core.Status
import com.muri.carlog.core.Vehicle
import com.muri.carlog.core.fmtKm
import com.muri.carlog.obd.ObdBluetooth
import java.time.format.DateTimeFormatter
import java.util.Locale

private val DATE = DateTimeFormatter.ofPattern("d. M. yyyy")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ObdScreen(vm: AppViewModel, vehicle: Vehicle, initialTab: Int = 0) {
    val obd = vm.obd
    val st = obd.state
    var tab by rememberSaveable { mutableIntStateOf(initialTab) }
    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (obd.bluetooth.hasPermissions()) obd.connect(vehicle.id)
        else vm.error = "Brez dovoljenja za naprave v bližini (Bluetooth) se aplikacija ne more povezati z vmesnikom."
    }
    val enableBluetooth = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (obd.bluetooth.enabled) obd.connect(vehicle.id)
    }
    val connect: () -> Unit = {
        when {
            obd.adapter == null -> vm.open(Screen.Settings)
            obd.needsDevice && !obd.bluetooth.available -> vm.error = "Ta telefon nima Bluetootha."
            obd.needsDevice && !obd.bluetooth.hasPermissions() -> permissions.launch(ObdBluetooth.permissions())
            obd.needsDevice && !obd.bluetooth.enabled -> enableBluetooth.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
            else -> obd.connect(vehicle.id)
        }
    }
    // The dashboard asks the car only while its tab is open.
    LaunchedEffect(tab, st.connected) { obd.setLive(tab == 1 && st.connected) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Diagnostika OBD")
                        Text(vehicle.title, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                },
                navigationIcon = { IconButton(onClick = { vm.back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Nazaj") } },
                actions = { IconButton(onClick = { vm.open(Screen.Settings) }) { Icon(Icons.Default.Settings, "Nastavitve vmesnika") } },
            )
        },
    ) { padding ->
        AppDialogs(vm)
        Column(Modifier.fillMaxSize().padding(padding)) {
            ConnectionCard(obd, st, connect)
            TabRow(selectedTabIndex = tab, containerColor = MaterialTheme.colorScheme.surface) {
                Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("Pregled") })
                Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("V živo") })
                Tab(selected = tab == 2, onClick = { tab = 2 }, text = { Text("Zgodovina") })
            }
            when (tab) {
                0 -> OverviewTab(st, connect)
                1 -> LiveTab(st, connect)
                else -> ReadingsTab(vm, vehicle) { obd.show(it); tab = 0 }
            }
        }
    }

    st.error?.let { text ->
        AlertDialog(
            onDismissRequest = { obd.clearError() },
            title = { Text("Povezava z vmesnikom") },
            text = { Text(text) },
            confirmButton = { TextButton(onClick = { obd.clearError() }) { Text("V redu") } },
            dismissButton = {
                TextButton(onClick = { obd.clearError(); vm.open(Screen.Settings) }) { Text("Nastavitve vmesnika") }
            },
        )
    }
}

@Composable
private fun ConnectionCard(obd: ObdController, st: ObdState, connect: () -> Unit) {
    Column(Modifier.padding(16.dp, 8.dp, 16.dp, 10.dp)) {
        AppCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val tint = if (st.connected) Status.OK.color() else MaterialTheme.colorScheme.primary
                val bg = if (st.connected) Status.OK.container() else MaterialTheme.colorScheme.primaryContainer
                IconBubble(ChipIcon, tint, bg)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(obd.label ?: "Vmesnik ni izbran", style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val sub = when {
                        st.busy != null -> st.busy
                        st.connected -> listOfNotNull("Povezano", st.report?.adapter?.ifBlank { null }, st.report?.protocol?.ifBlank { null }).joinToString(" · ")
                        obd.adapter == null -> "Izberite ga v nastavitvah."
                        else -> "Ni povezave. Vmesnik v vtičnico OBD, vklopite kontakt."
                    }
                    Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                Spacer(Modifier.width(8.dp))
                when {
                    st.busy != null -> {
                        CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.5.dp)
                        TextButton(onClick = { obd.disconnect() }) { Text("Prekini") }
                    }
                    st.connected -> OutlinedButton(onClick = { obd.disconnect() }) { Text("Prekini") }
                    obd.adapter == null -> Button(onClick = connect) { Text("Izberi") }
                    else -> Button(onClick = connect) { Text(if (st.report == null) "Poveži" else "Preberi") }
                }
            }
            if (st.demo) InfoPill("Preizkus brez vmesnika: izmišljeni podatki, ne shranijo se", color = Status.CHECK.container())
        }
    }
}

/** Card on the vehicle's reminders: the last OBD reading, or an invitation to make one. */
@Composable
fun ObdEntryCard(last: ObdReport?, onClick: () -> Unit) {
    val status = when {
        last == null -> null
        last.milOn == true -> Status.OVERDUE
        last.stored.isNotEmpty() -> Status.CHECK
        last.pending.isNotEmpty() -> Status.DUE_SOON
        else -> Status.OK
    }
    AppCard(onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBubble(ChipIcon, MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.primaryContainer)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("Diagnostika OBD", style = MaterialTheme.typography.titleMedium)
                Text(
                    if (last == null) "Kode napak, pripravljenost za tehnični pregled in podatki v živo prek vmesnika (Carly, ELM327 …)"
                    else "${last.date.format(DATE)}: ${ObdAnalysis.summary(last)}",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (status != null) {
                Spacer(Modifier.width(8.dp))
                StatusPill(status, if (status == Status.OK) "brez napak" else codesWord(last!!.codeCount))
            }
        }
    }
}

// --- Overview -----------------------------------------------------------------------

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OverviewTab(st: ObdState, connect: () -> Unit) {
    val report = st.report
    if (report == null) {
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                EmptyState(
                    ChipIcon, "Še ni meritev",
                    "Aplikacija prek vmesnika OBD prebere kode napak, pripravljenost za tehnični pregled, stanje akumulatorja in podatke motorja v živo.",
                )
            }
            item { HowToCard(connect) }
        }
        return
    }
    val codeTitles = report.allCodes.map { it.code + ":" }
    val general = st.findings.filter { f -> codeTitles.none { f.title.startsWith(it) } }
    LazyColumn(contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 32.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { VerdictCard(report, st.findings) }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val codes = report.codeCount
                StatTile("$codes", "kode napak", Modifier.weight(1f), accent = if (codes > 0) Status.OVERDUE.color() else Status.OK.color())
                val volts = st.live[0x42] ?: report.batteryVolts
                StatTile(volts?.let { "%.1f V".format(Locale.GERMANY, it) } ?: "–", "akumulator", Modifier.weight(1f))
                StatTile(report.distanceSinceClearedKm?.let { fmtKm(it) } ?: "–", "od brisanja", Modifier.weight(1.2f))
            }
        }
        if (general.isNotEmpty()) item { FindingsCard(general) }
        if (report.allCodes.isNotEmpty()) item { CodesCard(report) }
        if (report.freezeFrame.isNotEmpty()) {
            item {
                TitledCard("Stanje ob napaki ${report.freezeCode}", Icons.Default.Settings) {
                    Text(
                        "Te vrednosti je krmilna enota shranila v trenutku, ko je zaznala napako.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    report.freezeFrame.forEach { InfoRow(it.label, it.value) }
                }
            }
        }
        if (report.monitors.isNotEmpty()) item { MonitorsCard(report) }
        if (report.live.isNotEmpty()) {
            item {
                TitledCard("Vrednosti ob branju", SpeedIcon) {
                    report.live.forEach { InfoRow(it.label, it.value) }
                }
            }
        }
        item {
            TitledCard("Vozilo in krmilna enota", CarIcon) {
                InfoRow("VIN", report.vin.ifBlank { null })
                InfoRow("Standard", report.obdStandard)
                InfoRow("Gorivo", report.fuelType)
                InfoRow("Protokol", report.protocol)
                InfoRow("Vmesnik", report.adapter)
                InfoRow("Števec km", report.odometerKm?.let { fmtKm(it) })
                InfoRow("Prevoženo od brisanja napak", report.distanceSinceClearedKm?.let { fmtKm(it) })
                InfoRow("Čas od brisanja napak", report.minutesSinceCleared?.let { duration(it) })
                InfoRow("Ogrevanj od brisanja", report.warmupsSinceCleared?.toString())
                InfoRow("Prevoženo z lučko motorja", report.distanceWithMilKm?.let { fmtKm(it) })
                InfoRow("Programska oprema (CAL ID)", report.calibrationIds.joinToString(", "))
                InfoRow("Kontrolna vsota (CVN)", report.calibrationNumbers.joinToString(", "))
                InfoRow("Krmilne enote", report.ecuNames.joinToString(", "))
                InfoRow("Podprtih vrednosti", report.supportedPids.takeIf { it > 0 }?.toString())
                InfoRow("Datum branja", report.date.format(DATE))
            }
        }
        if (report.notes.isNotEmpty()) {
            item {
                AppCard(color = MaterialTheme.colorScheme.surfaceContainerHighest) {
                    report.notes.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall) }
                }
            }
        }
        item {
            Text(
                "Aplikacija samo bere podatke in v avtu ničesar ne spreminja; kod napak ne briše, ker se z njimi izbriše tudi " +
                    "podatek za servis. Opisi kod so iz odprte zbirke OBDex (CC0), v angleščini. Kode proizvajalca (npr. P1xxx) " +
                    "in sistemi, kot so ABS, zračne blazine ali servisni interval, niso del standardnega OBD in jih splošni vmesniki ne preberejo.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun HowToCard(connect: () -> Unit) {
    TitledCard("Kako začeti", BluetoothIcon) {
        listOf(
            "V nastavitvah izberite model vmesnika (Carly, Vgate, OBDLink, Veepeak, splošni ELM327 …) in napravo Bluetooth.",
            "Vmesnik vtaknite v vtičnico OBD, običajno pod volanom levo.",
            "Vklopite kontakt ali zaženite motor. Za podatke v živo naj motor teče.",
            "Pritisnite Poveži. Branje traja 10 do 30 sekund in se shrani v zgodovino.",
        ).forEachIndexed { i, text ->
            Row(verticalAlignment = Alignment.Top) {
                Text("${i + 1}.", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, modifier = Modifier.width(22.dp))
                Text(text, style = MaterialTheme.typography.bodyMedium)
            }
        }
        Text(
            "Carly uradno podpira samo svojo aplikacijo. Če se vmesnik ne odzove kot ELM327, se ga drugje ne da uporabiti; " +
                "preizkus to pokaže v nekaj sekundah. Vmesnika ne more hkrati uporabljati druga aplikacija.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Button(onClick = connect, modifier = Modifier.fillMaxWidth()) { Text("Poveži") }
    }
}

@Composable
private fun VerdictCard(report: ObdReport, findings: List<ObdFinding>) {
    val worst = findings.minByOrNull { it.status.rank }?.status ?: Status.UNKNOWN
    val title = when {
        report.milOn == true -> "Lučka motorja sveti"
        report.stored.isNotEmpty() -> "Najdene napake"
        report.pending.isNotEmpty() -> "Čakajoče napake"
        worst.rank <= Status.CHECK.rank -> "Priporočen pregled"
        else -> "Avto je brez napak"
    }
    AppCard(color = worst.container()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ReadinessRing(report, worst)
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleLarge, color = worst.color())
                Text(ObdAnalysis.summary(report), style = MaterialTheme.typography.bodyMedium)
                Text(
                    "Prebrano ${report.date.format(DATE)}", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Text(report.inspectionVerdict, style = MaterialTheme.typography.bodyMedium)
    }
}

/** Ring with the share of finished self-tests, the number of the roadworthiness check. */
@Composable
private fun ReadinessRing(report: ObdReport, status: Status) {
    val total = report.monitors.size
    val ready = report.monitorsReady
    val color = status.color()
    val track = MaterialTheme.colorScheme.surfaceContainerLowest
    Box(Modifier.size(76.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = 8.dp.toPx()
            val box = Size(size.width - stroke, size.height - stroke)
            val origin = Offset(stroke / 2, stroke / 2)
            drawArc(track, -90f, 360f, false, origin, box, style = Stroke(stroke))
            if (total > 0) drawArc(color, -90f, 360f * ready / total, false, origin, box, style = Stroke(stroke, cap = StrokeCap.Round))
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(if (total > 0) "$ready/$total" else "–", style = StatNumber.copy(fontSize = 18.sp))
            Text("pripravljeno", style = MaterialTheme.typography.labelSmall, fontSize = 9.sp)
        }
    }
}

@Composable
private fun FindingsCard(findings: List<ObdFinding>) {
    TitledCard("Ugotovitve", Icons.Default.Settings) {
        findings.forEach { f ->
            Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.Top) {
                IconBubble(f.status.icon(), f.status.color(), f.status.container(), 30.dp, 17.dp)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(f.title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                    if (f.detail.isNotBlank()) {
                        Text(f.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun CodesCard(report: ObdReport) {
    TitledCard("Kode napak", ChipIcon) {
        report.stored.forEach { CodeRow(it, "shranjena", if (report.milOn == true && it.mil) Status.OVERDUE else Status.CHECK) }
        report.pending.filter { p -> report.stored.none { it.code == p.code } }.forEach { CodeRow(it, "čakajoča", Status.DUE_SOON) }
        report.permanent.filter { p -> report.stored.none { it.code == p.code } }.forEach { CodeRow(it, "trajna", Status.CHECK) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CodeRow(c: ObdCode, kind: String, status: Status) {
    var open by remember { mutableStateOf(false) }
    Column(
        Modifier.fillMaxWidth().clickable { open = !open }.padding(vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(c.code, style = MaterialTheme.typography.titleMedium, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, color = status.color())
            StatusPill(status, kind)
            if (c.system.isNotBlank()) InfoPill(c.system)
        }
        Text(c.title, style = MaterialTheme.typography.bodyLarge)
        if (open) {
            if (c.description.isNotBlank()) Text(c.description, style = MaterialTheme.typography.bodyMedium)
            if (c.causes.isNotEmpty()) {
                Text("Pogosti vzroki", style = MaterialTheme.typography.labelLarge)
                c.causes.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall) }
            }
            if (c.costFrom != null && c.costTo != null) {
                Text("Okvirna cena popravila: ${c.costFrom} do ${c.costTo} €", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
            }
            val flags = listOfNotNull("prižge lučko motorja".takeIf { c.mil }, "vpliva na emisije in tehnični pregled".takeIf { c.emissions })
            if (flags.isNotEmpty()) Text(flags.joinToString(", ").replaceFirstChar { it.uppercase() } + ".", style = MaterialTheme.typography.bodySmall)
        } else if (c.description.isNotBlank()) {
            Text("Tapnite za opis in pogoste vzroke", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
private fun MonitorsCard(report: ObdReport) {
    TitledCard("Pripravljenost za tehnični pregled", Icons.Default.Settings) {
        Text(
            "Samodiagnostični testi, ki jih avto opravi med vožnjo. Na tehničnem pregledu morajo biti zaključeni.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        report.monitors.forEach { m ->
            val s = if (m.ready) Status.OK else Status.DUE_SOON
            Row(Modifier.padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(s.icon(), null, tint = s.color(), modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
                Text(m.name, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                Text(if (m.ready) "zaključen" else "ni zaključen", style = MaterialTheme.typography.labelMedium, color = s.color())
            }
        }
    }
}

// --- Live dashboard --------------------------------------------------------------------

@Composable
private fun LiveTab(st: ObdState, connect: () -> Unit) {
    if (!st.connected) {
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                EmptyState(
                    SpeedIcon, "Nadzorna plošča v živo",
                    "Vrtljaji, hitrost, temperature, poraba, tlak turbine, akumulator, korekcije goriva, lambda sonde, katalizator in " +
                        "filter trdnih delcev, kolikor jih vaš avto sporoča. Najprej se povežite z vmesnikom.",
                )
            }
            item { Button(onClick = connect, modifier = Modifier.fillMaxWidth(), enabled = st.busy == null) { Text("Poveži") } }
        }
        return
    }
    val headline = ObdPids.headline.mapNotNull { id -> st.available.firstOrNull { it.pid == id } }
    val rest = st.available.filter { it !in headline }
    LazyColumn(contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 32.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Text(
                if (st.liveOn || st.rate > 0) "Osveževanje %.1f-krat na sekundo · %d vrednosti".format(Locale.GERMANY, st.rate, st.available.size)
                else "Branje je ustavljeno",
                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        items(headline.chunked(2)) { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                pair.forEach { p -> Gauge(p, st.live[p.pid], st.min[p.pid], st.max[p.pid], Modifier.weight(1f)) }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
        val alerts = st.findings.filter { it.status.rank <= Status.DUE_SOON.rank && it.title.firstOrNull()?.isLetter() == true && !it.title.matches(Regex("^[PBCU][0-9A-F]{4}.*")) }
        if (alerts.isNotEmpty()) item { FindingsCard(alerts) }
        for (group in PidGroup.entries) {
            val pids = rest.filter { it.group == group }
            if (pids.isEmpty()) continue
            item(key = group.name) {
                TitledCard(group.label, if (group == PidGroup.ELECTRIC) ChipIcon else SpeedIcon) {
                    pids.forEach { ValueRow(it, st.live[it.pid], st.min[it.pid], st.max[it.pid]) }
                }
            }
        }
        item {
            Text(
                "Med vožnjo telefona ne upravljajte; pritrdite ga v držalo. Vrednosti so standardni podatki OBD-II (SAE J1979). " +
                    "Poraba je ocena iz pretoka zraka ali goriva, kolikor ju avto sporoča.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun Gauge(p: ObdPid, value: Double?, min: Double?, max: Double?, modifier: Modifier = Modifier) {
    val level = value?.let(p::level) ?: Status.UNKNOWN
    val color = when {
        value == null -> MaterialTheme.colorScheme.outline
        level == Status.OK -> MaterialTheme.colorScheme.primary
        else -> level.color()
    }
    val track = MaterialTheme.colorScheme.surfaceContainerHighest
    val fraction by animateFloatAsState(value?.let(p::fraction) ?: 0f, label = "gauge")
    AppCard(modifier) {
        Box(Modifier.fillMaxWidth().aspectRatio(1.35f), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val stroke = 9.dp.toPx()
                val side = minOf(size.width, size.height * 1.18f) - stroke
                val origin = Offset((size.width - side) / 2, stroke / 2)
                val box = Size(side, side)
                drawArc(track, 135f, 270f, false, origin, box, style = Stroke(stroke, cap = StrokeCap.Round))
                if (value != null) drawArc(color, 135f, 270f * fraction, false, origin, box, style = Stroke(stroke, cap = StrokeCap.Round))
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(value?.let(p::format) ?: "–", style = StatNumber.copy(fontSize = 26.sp), color = if (level == Status.OK || value == null) MaterialTheme.colorScheme.onSurface else color)
                Text(p.unit, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Text(p.short, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth(), maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (min != null && max != null && max > min) {
            Text(
                "${p.format(min)} – ${p.format(max)}", style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun ValueRow(p: ObdPid, value: Double?, min: Double?, max: Double?) {
    val level = value?.let(p::level) ?: Status.UNKNOWN
    Column(Modifier.padding(vertical = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(p.name, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            Text(
                value?.let(p::text) ?: "…", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold,
                color = if (level == Status.OK || value == null) MaterialTheme.colorScheme.onSurface else level.color(),
            )
        }
        if (p.group != PidGroup.COUNTERS && value != null) {
            Spacer(Modifier.height(3.dp))
            LinearProgressIndicator(
                progress = { p.fraction(value) }, modifier = Modifier.fillMaxWidth().height(4.dp),
                color = if (level == Status.OK) MaterialTheme.colorScheme.primary else level.color(),
                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest, drawStopIndicator = {},
            )
            if (min != null && max != null && max > min) {
                Text("min ${p.format(min)} · maks ${p.format(max)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

// --- History ------------------------------------------------------------------------

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReadingsTab(vm: AppViewModel, vehicle: Vehicle, onOpen: (ObdReport) -> Unit) {
    val reports = vm.obdReports(vehicle.id)
    var deleting by remember { mutableStateOf<ObdReport?>(null) }
    if (reports.isEmpty()) {
        Box(Modifier.padding(16.dp)) {
            EmptyState(ChipIcon, "Zgodovina je prazna", "Vsako branje kod napak se shrani sem, da vidite, katere napake se ponavljajo.")
        }
        return
    }
    // Codes seen in more than one reading point to a fault that keeps coming back.
    val repeated = reports.flatMap { r -> r.allCodes.map { it.code } }.groupingBy { it }.eachCount().filterValues { it >= 2 }
    LazyColumn(contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 32.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (repeated.isNotEmpty()) {
            item {
                TitledCard("Ponavljajoče se napake", Icons.Default.Settings) {
                    repeated.entries.sortedByDescending { it.value }.forEach { (code, n) ->
                        val title = reports.firstNotNullOfOrNull { r -> r.allCodes.firstOrNull { it.code == code }?.title }.orEmpty()
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(code, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, color = Status.OVERDUE.color())
                            Spacer(Modifier.width(10.dp))
                            Text(title, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text("${n}×", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                    Text(
                        "Napaka, ki se po popravilu ali brisanju vrne, kaže na vzrok, ki ni bil odpravljen.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        items(reports, key = { it.id }) { r ->
            val status = when {
                r.milOn == true -> Status.OVERDUE
                r.stored.isNotEmpty() -> Status.CHECK
                r.pending.isNotEmpty() -> Status.DUE_SOON
                else -> Status.OK
            }
            AppCard(onClick = { onOpen(r) }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconBubble(status.icon(), status.color(), status.container(), 36.dp, 20.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(r.date.format(DATE), style = MaterialTheme.typography.titleSmall)
                        Text(ObdAnalysis.summary(r), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    IconButton(onClick = { deleting = r }) { Icon(Icons.Default.Delete, "Izbriši meritev", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
                if (r.allCodes.isNotEmpty() || r.batteryVolts != null || r.odometerKm != null) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        r.allCodes.forEach { InfoPill(it.code) }
                        r.batteryVolts?.let { InfoPill("%.1f V".format(Locale.GERMANY, it)) }
                        r.odometerKm?.let { InfoPill(fmtKm(it)) }
                    }
                }
            }
        }
    }
    deleting?.let { r ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Izbrišem meritev?") },
            text = { Text("Meritev z dne ${r.date.format(DATE)} bo izbrisana iz zgodovine.") },
            confirmButton = { TextButton(onClick = { vm.deleteObdReport(r.id); deleting = null }) { Text("Izbriši") } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Prekliči") } },
        )
    }
}

private fun codesWord(n: Int): String = when (n % 100) {
    1 -> "$n koda"
    2 -> "$n kodi"
    3, 4 -> "$n kode"
    else -> "$n kod"
}

private fun duration(minutes: Int): String = when {
    minutes < 60 -> "$minutes min"
    minutes < 48 * 60 -> "${minutes / 60} h ${minutes % 60} min"
    else -> "${minutes / 60 / 24} dni"
}
