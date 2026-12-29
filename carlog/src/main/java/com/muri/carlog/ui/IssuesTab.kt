package com.muri.carlog.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import com.muri.carlog.core.KnownIssue
import com.muri.carlog.core.Recall
import com.muri.carlog.core.ReminderEngine
import com.muri.carlog.core.SafetyGate
import com.muri.carlog.core.Status
import com.muri.carlog.core.SafetyLinks
import com.muri.carlog.core.Vehicle
import com.muri.carlog.core.fmt
import com.muri.carlog.core.fmtKm
import java.time.LocalDate
import com.muri.carlog.core.tr

/** Recalls, known faults by mileage and links to forums for the vehicle. */
@Composable
fun IssuesTab(vm: AppViewModel, vehicle: Vehicle) {
    val insights = vehicle.insights
    val km = ReminderEngine.estimateKm(vehicle, vm.records(vehicle.id), LocalDate.now())?.km
    val uri = LocalUriHandler.current
    val open = { url: String -> runCatching { uri.openUri(url) }; Unit }
    // Faults the car is reaching now come first.
    val issues = insights?.issues.orEmpty().sortedWith(
        compareBy<KnownIssue> { if (km != null && isNear(it, km)) 0 else 1 }.thenByDescending { it.reports ?: 0 },
    )
    var showAllIssues by rememberSaveable { mutableStateOf(false) }

    LazyColumn(contentPadding = PaddingValues(16.dp, 12.dp, 16.dp, 96.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Card(
                Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconBubble(Icons.Default.Warning, Status.CHECK.color(), Status.CHECK.container(), 36.dp, 20.dp)
                        Spacer(Modifier.width(10.dp))
                        Text(tr("Odpoklici in znane težave"), style = MaterialTheme.typography.titleMedium)
                    }
                    Text(
                        insights?.let { tr("Zadnje preverjanje: {0}", fmt(it.updated)) }
                            ?: tr("Še ni preverjeno. Brezplačno preverjanje uporablja uradni bazi: EU Safety Gate (evropski odpoklici, Evropska komisija) in NHTSA (ameriški odpoklici in pritožbe lastnikov s kilometri)."),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    insights?.notes?.forEach { Text(tr(it), style = MaterialTheme.typography.bodySmall) }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { vm.checkSafety(vehicle.id) }) { Text(tr("Preveri brezplačno")) }
                        if (vm.hasAi) {
                            OutlinedButton(onClick = { vm.researchIssues(vehicle.id) }) { Text(tr("Forumi ({0})", vm.aiName)) }
                        }
                    }
                    if (!vm.hasAi) {
                        Text(
                            tr("Evropske forume, TÜV, ADAC in KBA odprete s povezavami spodaj. Samodejni povzetek forumov zahteva API ključ (Nastavitve)."),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
        }

        insights?.summary?.takeIf { it.isNotBlank() }?.let { summary ->
            item { Text(summary, style = MaterialTheme.typography.bodyMedium) }
        }

        if (insights != null) {
            item { SectionTitle(tr("Odpoklici in tovarniške akcije ({0})", insights.recalls.size)) }
            if (insights.recalls.isEmpty()) {
                item { Text(tr("Ni najdenih odpoklicev v preverjenih virih."), style = MaterialTheme.typography.bodyMedium) }
            }
            // European campaigns first: they are the ones that apply to cars sold here.
            val recalls = insights.recalls.sortedWith(
                compareBy<Recall> { if (it.source == SafetyGate.SOURCE) 0 else 1 }.thenByDescending { it.date ?: LocalDate.MIN },
            )
            items(recalls) { RecallCard(it, open) }

            item {
                SectionTitle(tr("Znane težave po kilometrih ({0})", issues.size))
                km?.let { Text(tr("Vaše vozilo: približno {0}. Težave pri tem km so označene.", fmtKm(it)), style = MaterialTheme.typography.bodySmall) }
            }
            if (issues.isEmpty()) {
                item { Text(tr("Ni dovolj prijav za ta model."), style = MaterialTheme.typography.bodyMedium) }
            }
            val shown = if (showAllIssues) issues else issues.take(12)
            items(shown) { IssueCard(it, km != null && isNear(it, km), open) }
            if (issues.size > shown.size || showAllIssues) {
                item {
                    TextButton(onClick = { showAllIssues = !showAllIssues }) {
                        Text(if (showAllIssues) tr("Prikaži manj") else tr("Prikaži vse ({0})", issues.size))
                    }
                }
            }
        }

        val links = SafetyLinks.forVehicle(vehicle)
        if (links.isNotEmpty()) {
            links.groupBy { it.group }.forEach { (group, list) ->
                item { SectionTitle(group) }
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        list.forEach { link ->
                            Text(
                                link.title, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.fillMaxWidth().clickable { open(link.url) }.padding(vertical = 8.dp),
                            )
                        }
                    }
                }
            }
        } else {
            item { Text(tr("Vnesite znamko in model vozila."), style = MaterialTheme.typography.bodyMedium) }
        }
        item {
            Text(
                tr("EU Safety Gate: odpoklici vozil v EU, ki so jih prijavili nacionalni organi. NHTSA velja za ameriški trg; pritožbe lastnikov niso potrjene okvare. Ali odpoklic velja za vaše vozilo, vedno potrdi pooblaščeni servis po VIN."),
                style = MaterialTheme.typography.labelSmall,
            )
        }
    }
}

private fun isNear(issue: KnownIssue, km: Int): Boolean {
    val from = issue.kmFrom ?: return false
    return km in (from - 10_000)..(issue.kmTo ?: (from + 40_000))
}

@Composable
private fun RecallCard(r: Recall, open: (String) -> Unit) {
    var expanded by rememberSaveable(r.id, r.source) { mutableStateOf(false) }
    val lines = if (expanded) Int.MAX_VALUE else 4
    Card(
        Modifier.fillMaxWidth().clickable { expanded = !expanded }, shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(r.component.ifBlank { r.id }.let { tr(it) }, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                r.date?.let { Text(fmt(it), style = MaterialTheme.typography.labelSmall) }
            }
            Text(
                if (r.source == SafetyGate.SOURCE) tr("EU odpoklic") else tr(r.source),
                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary,
            )
            if (r.summary.isNotBlank()) Text(r.summary, style = MaterialTheme.typography.bodyMedium, maxLines = lines)
            if (r.consequence.isNotBlank()) Text(tr("Posledica: {0}", r.consequence), style = MaterialTheme.typography.bodySmall, maxLines = lines)
            if (r.remedy.isNotBlank()) Text(tr("Ukrep: {0}", r.remedy), style = MaterialTheme.typography.bodySmall, maxLines = lines)
            if (expanded) {
                if (r.affected.isNotBlank()) Text(tr("Zajeta vozila: {0}", r.affected), style = MaterialTheme.typography.bodySmall)
                if (r.match.isNotBlank()) Text(r.match, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.tertiary)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "${r.id} · ${if (expanded) tr("tapnite za manj") else tr("tapnite za podrobnosti")}",
                    style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1f),
                )
                if (r.manufacturerUrl.isNotBlank()) TextButton(onClick = { open(r.manufacturerUrl) }) { Text(tr("Proizvajalec")) }
                if (r.url.isNotBlank()) TextButton(onClick = { open(r.url) }) { Text(tr("Vir")) }
            }
        }
    }
}

@Composable
private fun IssueCard(i: KnownIssue, near: Boolean, open: (String) -> Unit) {
    var expanded by rememberSaveable(i.key) { mutableStateOf(false) }
    val colors = CardDefaults.cardColors(
        containerColor = if (near) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
    )
    Card(Modifier.fillMaxWidth().clickable { expanded = !expanded }, shape = MaterialTheme.shapes.large, colors = colors) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(tr(i.title), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                if (i.severity.isNotBlank()) {
                    Spacer(Modifier.width(6.dp))
                    StatusPill(
                        when (i.severity) { "visoka" -> Status.OVERDUE; "srednja" -> Status.DUE_SOON; else -> Status.UNKNOWN },
                        tr(i.severity),
                    )
                }
            }
            val range = when {
                i.kmFrom != null && i.kmTo != null && i.kmTo != i.kmFrom -> tr("Običajno pri {0} do {1}", fmtKm(i.kmFrom), fmtKm(i.kmTo))
                i.kmFrom != null -> tr("Običajno okoli {0}", fmtKm(i.kmFrom))
                else -> tr("Kilometri niso navedeni")
            }
            Text(range + if (near) tr(" · vaše vozilo je v tem območju") else "", style = MaterialTheme.typography.labelMedium)
            if (i.description.isNotBlank()) {
                // The examples below replace the single quote in the description.
                val text = if (expanded && i.examples.isNotEmpty()) i.description.substringBefore(tr(" Primer:")) else i.description
                Text(text, style = MaterialTheme.typography.bodyMedium, maxLines = if (expanded) Int.MAX_VALUE else 5)
            }
            if (expanded && i.examples.isNotEmpty()) {
                Text(tr("Prijave lastnikov (izvirnik v angleščini):"), style = MaterialTheme.typography.labelMedium)
                i.examples.forEach { e ->
                    val head = listOfNotNull(
                        e.km?.let { fmtKm(it) }, e.date?.let { fmt(it) },
                        tr("trk").takeIf { e.crash }, tr("požar").takeIf { e.fire },
                    ).joinToString(" · ").ifBlank { tr("km ni naveden") }
                    Column(Modifier.padding(start = 8.dp, top = 2.dp)) {
                        Text(head, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                        Text(e.text, style = MaterialTheme.typography.bodySmall)
                    }
                }
            } else if (i.examples.isNotEmpty()) {
                Text(tr("Tapnite za {0} prijave lastnikov", i.examples.size), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
            }
            if (i.fix.isNotBlank()) Text(tr("Popravilo: {0}", i.fix), style = MaterialTheme.typography.bodySmall)
            Text(listOfNotNull(i.component.ifBlank { null }, i.source).joinToString(" · ") { tr(it) }, style = MaterialTheme.typography.labelSmall)
            i.links.take(3).forEach { s ->
                Text(
                    s.title, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.clickable { open(s.url) }.padding(vertical = 3.dp),
                )
            }
        }
    }
}
