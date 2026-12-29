package com.muri.carlog.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.muri.carlog.core.SafetyRating
import com.muri.carlog.core.Vehicle
import com.muri.carlog.core.fmt
import java.net.URLEncoder
import com.muri.carlog.core.tr

/** Picture, model description, crash-test stars and every collected spec, grouped by source. */
@Composable
fun ProfileSection(vm: AppViewModel, vehicle: Vehicle) {
    val uri = LocalUriHandler.current
    val open = { url: String -> runCatching { uri.openUri(url) }; Unit }
    val profile = vehicle.profile
    var showAll by rememberSaveable { mutableStateOf(false) }

    TitledCard(tr("Podatki o vozilu"), Icons.Default.Info) {
        if (profile == null) {
            Text(
                tr("Iz VIN-a in brezplačnih baz (NHTSA, Wikipedia) lahko zberem več podatkov o vozilu."),
                style = MaterialTheme.typography.bodyMedium,
            )
        } else {
            if (profile.imageUrl.isNotBlank()) {
                AsyncImage(
                    model = profile.imageUrl, contentDescription = vehicle.title, contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxWidth().height(190.dp).clip(MaterialTheme.shapes.medium)
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                )
            }
            if (profile.about.isNotBlank()) {
                Text(profile.aboutTitle, style = MaterialTheme.typography.titleSmall)
                Text(profile.about, style = MaterialTheme.typography.bodyMedium, maxLines = if (showAll) Int.MAX_VALUE else 6)
                if (profile.aboutUrl.isNotBlank()) {
                    Text(
                        tr("Wikipedia (angleško)"), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.clickable { open(profile.aboutUrl) }.padding(vertical = 4.dp),
                    )
                }
            }
            profile.safety?.let { SafetyCard(it) }

            val groups = profile.specs.groupBy { it.source }
            groups.forEach { (source, specs) ->
                Text(source.ifBlank { "Drugo" }.let { tr(it) }, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 10.dp))
                val shown = if (showAll) specs else specs.take(8)
                shown.forEach { InfoRow(tr(it.label), tr(it.value)) }
                if (specs.size > shown.size) Text(tr("… še {0}", specs.size - shown.size), style = MaterialTheme.typography.bodySmall)
            }
            if (profile.specs.size > 8 || profile.about.isNotBlank()) {
                TextButton(onClick = { showAll = !showAll }) { Text(if (showAll) tr("Prikaži manj") else tr("Prikaži vse podatke")) }
            }
            Text(tr("Posodobljeno {0}", fmt(profile.updated)), style = MaterialTheme.typography.labelSmall)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
            OutlinedButton(onClick = { vm.refreshVehicleData(vehicle.id) }) { Text(if (profile == null) tr("Zberi podatke") else tr("Osveži podatke")) }
            val q = URLEncoder.encode("Euro NCAP ${vehicle.make} ${vehicle.model} ${vehicle.year ?: ""}".trim(), "UTF-8")
            TextButton(onClick = { open("https://www.google.com/search?q=$q") }) { Text("Euro NCAP") }
        }
    }
}

@Composable
private fun SafetyCard(r: SafetyRating) {
    Card(
        Modifier.fillMaxWidth().padding(vertical = 6.dp), shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(tr("Ocene varnosti NHTSA (ZDA)"), style = MaterialTheme.typography.titleSmall)
            if (r.description.isNotBlank()) Text(r.description, style = MaterialTheme.typography.bodySmall)
            StarRow(tr("Skupaj"), r.overall)
            StarRow(tr("Čelni trk"), r.front)
            StarRow(tr("Bočni trk"), r.side)
            StarRow(tr("Prevrnitev"), r.rollover)
            Text(tr("Test ameriške različice; evropska ocena je Euro NCAP."), style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
private fun StarRow(label: String, stars: Int?) {
    if (stars == null) return
    Row {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Text("★".repeat(stars) + "☆".repeat(5 - stars), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
    }
}
