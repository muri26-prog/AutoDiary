package com.muri.carlog.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import com.muri.carlog.core.ServiceItem
import android.provider.CalendarContract
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.CardDefaults
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.muri.carlog.core.Category
import com.muri.carlog.core.Reminder
import com.muri.carlog.core.ReminderEngine
import com.muri.carlog.core.ServiceRecord
import com.muri.carlog.core.Status
import com.muri.carlog.core.Vehicle
import com.muri.carlog.core.fmt
import com.muri.carlog.core.fmtKm
import com.muri.carlog.core.ObdAnalysis
import com.muri.carlog.core.ReminderGroup
import java.time.LocalDate
import java.time.ZoneId
import com.muri.carlog.core.tr
import com.muri.carlog.core.trn

@OptIn(ExperimentalMaterial3Api::class)
@Composable
/** [openGroups]: sections of the Status tab open at first, by name (comma separated). */
fun VehicleDetailScreen(vm: AppViewModel, vehicle: Vehicle, initialTab: Int = 0, openGroups: String = "") {
    var tab by rememberSaveable { mutableIntStateOf(initialTab) }
    var menu by remember { mutableStateOf(false) }
    Scaffold(
        topBar = {
            TopAppBar(
                title = {},
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                navigationIcon = { IconButton(onClick = { vm.back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, tr("Nazaj")) } },
                actions = {
                    IconButton(onClick = { vm.openObd(vehicle.id) }) { Icon(ChipIcon, tr("Diagnostika OBD")) }
                    IconButton(onClick = { vm.startVehicleEdit(vehicle.id) }) { Icon(Icons.Default.Edit, tr("Uredi vozilo")) }
                },
            )
        },
        floatingActionButton = {
            Column(horizontalAlignment = Alignment.End) {
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text(tr("Skeniraj servisni nalog / račun")) }, onClick = { menu = false; vm.startScan(vehicle.id) })
                    DropdownMenuItem(text = { Text(tr("Ročni vnos")) }, onClick = { menu = false; vm.startRecordEdit(vehicle.id, null) })
                }
                ExtendedFloatingActionButton(
                    onClick = { menu = true },
                    icon = { Icon(Icons.Default.Add, null) },
                    text = { Text(tr("Nov vnos")) },
                )
            }
        },
    ) { padding ->
        AppDialogs(vm)
        Column(Modifier.fillMaxSize().padding(padding)) {
            VehicleHeader(vm, vehicle)
            ScrollableTabRow(selectedTabIndex = tab, containerColor = MaterialTheme.colorScheme.surface, edgePadding = 8.dp) {
                Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text(tr("Stanje")) })
                Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text(tr("Servisi")) })
                Tab(selected = tab == 2, onClick = { tab = 2 }, text = { Text(tr("Težave")) })
                Tab(selected = tab == 3, onClick = { tab = 3 }, text = { Text(tr("Diagnostika")) })
                Tab(selected = tab == 4, onClick = { tab = 4 }, text = { Text(tr("Podatki")) })
            }
            when (tab) {
                0 -> RemindersTab(vm, vehicle, openGroups)
                1 -> HistoryTab(vm, vehicle)
                2 -> IssuesTab(vm, vehicle)
                3 -> DiagnosticsTab(vm, vehicle)
                else -> DataTab(vm, vehicle)
            }
        }
    }
}

/** Picture, name, plate and the three numbers that matter: km, overdue work, recalls. */
@Composable
private fun VehicleHeader(vm: AppViewModel, vehicle: Vehicle) {
    val reminders = vm.reminders(vehicle)
    val km = ReminderEngine.estimateKm(vehicle, vm.records(vehicle.id), LocalDate.now())?.km
    val overdue = reminders.count { it.status == Status.OVERDUE }
    val soon = reminders.count { it.status == Status.DUE_SOON }
    val recalls = vehicle.insights?.recalls?.size
    Column(
        Modifier.fillMaxWidth().background(headerBrush()).padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            VehicleAvatar(vehicle.profile?.imageUrl, 72.dp) { vm.refreshPicture(vehicle.id) }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(vehicle.title.ifBlank { tr("Vozilo") }, style = MaterialTheme.typography.headlineSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                val sub = listOfNotNull(vehicle.year?.toString(), vehicle.variant.ifBlank { null }, vehicle.engine.ifBlank { null }).joinToString(" · ")
                if (sub.isNotBlank()) Text(sub, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (vehicle.plate.isNotBlank()) {
                    Spacer(Modifier.size(6.dp))
                    InfoPill(vehicle.plate, color = MaterialTheme.colorScheme.surfaceContainerLowest)
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatTile(km?.let { fmtKm(it) } ?: "?", tr("ocena km"), Modifier.weight(1.3f))
            if (overdue == 0 && soon > 0) {
                StatTile("$soon", tr("kmalu na vrsti"), Modifier.weight(1f), accent = Status.DUE_SOON.color())
            } else {
                StatTile(
                    "$overdue", tr("zapadlo"), Modifier.weight(1f),
                    accent = if (overdue > 0) Status.OVERDUE.color() else MaterialTheme.colorScheme.onSurface,
                )
            }
            StatTile(
                recalls?.toString() ?: "–", tr("odpoklici"), Modifier.weight(1f),
                accent = if ((recalls ?: 0) > 0) Status.CHECK.color() else MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

@Composable
private fun RemindersTab(vm: AppViewModel, vehicle: Vehicle, openGroups: String = "") {
    val all = vm.allReminders(vehicle)
    val records = vm.records(vehicle.id)
    val km = ReminderEngine.estimateKm(vehicle, records, LocalDate.now())
    val visible = ReminderEngine.visible(vehicle, all)
    val hidden = all - visible.toSet()
    var showHidden by rememberSaveable { mutableStateOf(false) }
    // Sections open now, by name; all closed at first so the tab is a short overview.
    var open by rememberSaveable { mutableStateOf(openGroups) }
    val byGroup = visible.groupBy { ReminderEngine.groupOf(it) }
    LazyColumn(contentPadding = PaddingValues(16.dp, 10.dp, 16.dp, 96.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (records.isEmpty()) {
            item {
                AppCard(color = MaterialTheme.colorScheme.tertiaryContainer) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Info, null, tint = MaterialTheme.colorScheme.onTertiaryContainer)
                        Spacer(Modifier.width(12.dp))
                        Text(
                            tr("Še ni servisnih zapisov. Tapnite \"Nov vnos\" in slikajte zadnji servisni nalog ali račun, da se izračunajo naslednji roki."),
                            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onTertiaryContainer,
                        )
                    }
                }
            }
        }
        for (group in ReminderGroup.entries) {
            // The insurance card already shows how long the policy is valid: no second insurance card.
            val list = byGroup[group].orEmpty().filter { it.key != "insurance" }
            if (list.isEmpty() && group != ReminderGroup.KM && group != ReminderGroup.PAPERS) continue
            val expanded = group.name in open.split(',')
            item(key = "head-${group.name}") {
                GroupHeader(
                    group, expanded,
                    summary = when (group) {
                        ReminderGroup.KM -> km?.km?.let { tr("Ocena danes: {0}", fmtKm(it)) } ?: tr("Ni podatka o kilometrih.")
                        ReminderGroup.PAPERS -> listOfNotNull(
                            (vehicle.insurance?.validTo ?: vehicle.insuranceExpiry)?.let { tr("zavarovanje do {0}", fmt(it)) },
                            vehicle.registrationExpiry?.let { tr("registracija do {0}", fmt(it)) },
                        ).joinToString(" · ").ifBlank { tr("Dodajte polico in datum registracije") }
                        else -> trn(list.size, "{0} opravilo|{0} opravili|{0} opravila|{0} opravil")
                    },
                    attention = byGroup[group].orEmpty().count { it.status == Status.OVERDUE || it.status == Status.DUE_SOON },
                ) {
                    val names = open.split(',').filter { it.isNotBlank() }.toMutableSet()
                    if (!names.add(group.name)) names.remove(group.name)
                    open = names.joinToString(",")
                }
            }
            if (!expanded) continue
            when (group) {
                ReminderGroup.KM -> item(key = "km-card") { Child { KmCard(vm, vehicle, km?.km, km?.kmPerDay) } }
                ReminderGroup.PAPERS -> item(key = "insurance-card") { Child { InsuranceEntryCard(vehicle, ChildColor()) { vm.openInsurance(vehicle.id) } } }
                else -> Unit
            }
            items(list, key = { it.key }) { r -> Child {
                val insight = r.key.startsWith("issue-") || r.key.startsWith("recalls-")
                val category = r.category.takeUnless { insight }
                ReminderCard(
                    r, vehicle,
                    onChecked = if (insight) { { vm.dismissInsight(vehicle.id, r.key) } } else null,
                    onHide = if (insight) null else { { vm.setReminderHidden(vehicle.id, ReminderEngine.hideKey(r), true) } },
                    history = category?.let { c -> records.flatMap { rec -> rec.items.filter { it.category == c }.map { rec to it } } }.orEmpty(),
                    onOpenRecord = { vm.open(Screen.RecordDetail(it)) },
                    onAdd = category?.let { c -> { vm.startRecordEdit(vehicle.id, null, c) } },
                )
            } }
        }
        if (hidden.isNotEmpty()) {
            item(key = "hidden-toggle") {
                TextButton(onClick = { showHidden = !showHidden }) {
                    Text(if (showHidden) tr("Skrij seznam skritih opravil") else tr("Skrita opravila ({0})", hidden.size))
                }
            }
            if (showHidden) {
                items(hidden, key = { "hidden-" + it.key }) { r ->
                    AppCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(r.category.icon(), null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(r.title, style = MaterialTheme.typography.titleSmall)
                                Text(ReminderEngine.groupOf(r).label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            TextButton(onClick = { vm.setReminderHidden(vehicle.id, ReminderEngine.hideKey(r), false) }) { Text(tr("Pokaži znova")) }
                        }
                    }
                }
            }
        }
    }
}

/** The cards inside an open section: set in a little and in another tone than the section. */
@Composable
private fun Child(content: @Composable () -> Unit) {
    Box(Modifier.padding(start = 12.dp)) { content() }
}

@Composable
@androidx.compose.runtime.ReadOnlyComposable
private fun ChildColor() = MaterialTheme.colorScheme.surfaceContainerHigh

/** A section of the Status tab: tap to open or close it. Compact: one line of title, one of summary. */
@Composable
private fun GroupHeader(group: ReminderGroup, expanded: Boolean, summary: String, attention: Int, onToggle: () -> Unit) {
    val color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f * CARD_ALPHA)
    Card(onClick = onToggle, modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, colors = CardDefaults.cardColors(containerColor = color)) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            IconBubble(
                when (group) {
                    ReminderGroup.KM -> SpeedIcon
                    ReminderGroup.SERVICE -> Icons.Default.Build
                    ReminderGroup.PAPERS -> ShieldIcon
                    ReminderGroup.ISSUES -> Icons.Default.Warning
                },
                MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.primaryContainer, 34.dp, 19.dp,
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(group.label, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val warn = Status.DUE_SOON.color()
                Text(
                    buildAnnotatedString {
                        append(summary)
                        if (attention > 0) {
                            append(" · ")
                            withStyle(SpanStyle(color = warn, fontWeight = FontWeight.SemiBold)) { append(tr("{0} za pozornost", attention)) }
                        }
                    },
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(
                if (expanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                if (expanded) tr("Zapri") else tr("Odpri"),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** A section heading of the Status tab, with how many of its items need attention. */
@Composable
private fun SectionTitle(text: String, attention: Int) {
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f))
        if (attention > 0) InfoPill(tr("{0} za pozornost", attention))
    }
}

/** The Diagnostics tab: the last OBD reading and the way into the full OBD screen. */
@Composable
private fun DiagnosticsTab(vm: AppViewModel, vehicle: Vehicle) {
    val reports = vm.obdReports(vehicle.id)
    LazyColumn(contentPadding = PaddingValues(16.dp, 12.dp, 16.dp, 96.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { ObdEntryCard(reports.firstOrNull()) { vm.openObd(vehicle.id) } }
        item {
            Button(onClick = { vm.openObd(vehicle.id) }, modifier = Modifier.fillMaxWidth()) {
                Text(if (reports.isEmpty()) tr("Poveži vmesnik OBD") else tr("Odpri diagnostiko"))
            }
        }
        if (reports.size > 1) {
            item { SectionTitle(tr("Prejšnja branja"), 0) }
            items(reports.drop(1).take(20), key = { it.id }) { r ->
                AppCard(onClick = { vm.openObd(vehicle.id) }) {
                    Column {
                        Text(fmt(r.date) + (r.odometerKm?.let { " · " + fmtKm(it) } ?: ""), style = MaterialTheme.typography.titleSmall)
                        Text(ObdAnalysis.summary(r), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun KmCard(vm: AppViewModel, vehicle: Vehicle, estimate: Int?, perDay: Double?) {
    var input by remember(vehicle.currentKm) { mutableStateOf<Int?>(null) }
    var adding by rememberSaveable { mutableStateOf(false) }
    TitledCard(tr("Kilometri"), SpeedIcon, color = ChildColor()) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                buildString {
                    append(estimate?.let { tr("Ocena danes: {0}", fmtKm(it)) } ?: tr("Ni podatka o kilometrih."))
                    perDay?.let { append(tr(" · približno {0} na leto", fmtKm((it * 365).toInt()))) }
                },
                style = MaterialTheme.typography.bodyMedium,
            )
            vehicle.currentKmDate?.let { Text(tr("Zadnji ročni vpis: {0} ({1})", fmtKm(vehicle.currentKm), fmt(it)), style = MaterialTheme.typography.bodySmall) }
            if (!adding) {
                TextButton(onClick = { adding = true }, contentPadding = PaddingValues(horizontal = 0.dp)) {
                    Icon(Icons.Default.Add, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(tr("Dodaj vnos"))
                }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NumberField(tr("Novo stanje"), input, { input = it }, Modifier.weight(1f), suffix = "km")
                    Button(enabled = input != null, onClick = {
                        input?.let { vm.updateKm(vehicle.id, it) }
                        input = null
                        adding = false
                    }) { Text(tr("Shrani")) }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReminderCard(
    r: Reminder,
    vehicle: Vehicle,
    onChecked: (() -> Unit)? = null,
    /** Hides this reminder; it is then listed under "Skrita opravila". */
    onHide: (() -> Unit)? = null,
    /** Earlier entries of this work, newest first: the record and the item for this category. */
    history: List<Pair<ServiceRecord, ServiceItem>> = emptyList(),
    onOpenRecord: (String) -> Unit = {},
    /** A new manual entry with this work filled in. */
    onAdd: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    var showHistory by rememberSaveable(r.key) { mutableStateOf(false) }
    var full by rememberSaveable(r.key + "-full") { mutableStateOf(false) }
    Card(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, colors = CardDefaults.cardColors(containerColor = ChildColor().copy(alpha = CARD_ALPHA))) {
        Row(Modifier.padding(start = 12.dp, top = 10.dp, end = 12.dp, bottom = 2.dp), verticalAlignment = Alignment.Top) {
            IconBubble(r.category.icon(), r.status.color(), r.status.container(), 32.dp, 17.dp)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(r.title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                    // Only what needs doing gets a label; "ok" and "check" are told by the icon colour.
                    if (r.status == Status.OVERDUE || r.status == Status.DUE_SOON) {
                        Spacer(Modifier.width(8.dp))
                        StatusPill(r.status)
                    }
                }
                // Short: the first line of the detail; tap for all of it.
                val short = r.detail.lineSequence().firstOrNull().orEmpty()
                Text(
                    if (full) r.detail else short,
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = if (full) Int.MAX_VALUE else 2, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.clickable { full = !full },
                )
                val due = r.dueDate
                val showCalendar = due != null && r.status != Status.UNKNOWN
                if (showCalendar || onAdd != null) {
                    // One line: history, add entry, and the calendar as an icon at the end.
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        if (onAdd != null) {
                            ActionButton(Icons.AutoMirrored.Filled.List, tr("Zgodovina ({0})", history.size)) { showHistory = !showHistory }
                            ActionButton(Icons.Default.Add, tr("Dodaj vnos"), onAdd)
                        }
                        if (showCalendar && due != null) {
                            ActionButton(Icons.Default.DateRange, if (onAdd == null) tr("V koledar") else null) {
                                addToCalendar(context, "${vehicle.title}: ${r.title}", r.detail, due)
                            }
                        }
                    }
                }
                if (showHistory) {
                    if (history.isEmpty()) {
                        Text(tr("Ni vnosov za to delo. Dodajte zadnjo menjavo z \"Dodaj vnos\"."), style = MaterialTheme.typography.bodySmall)
                    }
                    history.forEach { (rec, item) ->
                        Surface(
                            onClick = { onOpenRecord(rec.id) },
                            shape = MaterialTheme.shapes.small,
                            color = MaterialTheme.colorScheme.surfaceContainerHighest,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(Modifier.padding(10.dp)) {
                                Text(
                                    listOfNotNull(fmt(rec.date), rec.km?.let(::fmtKm), rec.workshop.ifBlank { null }).joinToString(" · "),
                                    style = MaterialTheme.typography.labelLarge,
                                )
                                Text(
                                    listOfNotNull(
                                        item.description.ifBlank { item.category.label },
                                        item.quantity.ifBlank { null },
                                        item.cost?.let { formatMoney(it, rec.currency) },
                                    ).joinToString(" · ") + if (rec.scanned) " · " + tr("skenirano") else "",
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        }
        // Hiding is set apart on a quiet strip along the bottom edge, in a slightly different tone.
        val hide = onHide ?: onChecked
        if (hide != null) {
            // A plain clickable strip: Surface(onClick) would stretch it to 48 dp.
            Box(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainer.copy(alpha = CARD_ALPHA)).clickable(onClick = hide)) {
                Row(Modifier.padding(horizontal = 12.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(if (onHide != null) Icons.Default.Close else Icons.Default.Check, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.width(6.dp))
                    Text(
                        if (onHide != null) tr("Skrij") else tr("Preverjeno, skrij"),
                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/** A small text action of a card: icon and label, no padding of its own. */
@Composable
private fun ActionButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String?, onClick: () -> Unit) {
    Row(
        Modifier.clip(MaterialTheme.shapes.small).clickable(onClick = onClick).padding(vertical = 5.dp, horizontal = if (label == null) 4.dp else 0.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, if (label == null) tr("V koledar") else null, Modifier.size(if (label == null) 18.dp else 15.dp), tint = MaterialTheme.colorScheme.primary)
        if (label != null) {
            Spacer(Modifier.width(5.dp))
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, maxLines = 1)
        }
    }
}

private fun addToCalendar(context: Context, title: String, description: String, date: LocalDate) {
    val start = date.atTime(8, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    val intent = Intent(Intent.ACTION_INSERT)
        .setData(CalendarContract.Events.CONTENT_URI)
        .putExtra(CalendarContract.Events.TITLE, title)
        .putExtra(CalendarContract.Events.DESCRIPTION, description)
        .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, start)
        .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, start + 60 * 60 * 1000)
    try {
        context.startActivity(intent)
    } catch (e: ActivityNotFoundException) {
        Toast.makeText(context, tr("Ni aplikacije za koledar."), Toast.LENGTH_SHORT).show()
    }
}

@Composable
private fun HistoryTab(vm: AppViewModel, vehicle: Vehicle) {
    val records = vm.records(vehicle.id)
    var filter by rememberSaveable { mutableStateOf<Category?>(null) }
    val present = records.flatMap { it.categories }.toSet().sortedBy { it.ordinal }
    val shown = filter?.let { f -> records.filter { f in it.categories } } ?: records
    LazyColumn(contentPadding = PaddingValues(16.dp, 12.dp, 16.dp, 96.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (present.isNotEmpty()) {
            item {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(selected = filter == null, onClick = { filter = null }, label = { Text(tr("Vse")) })
                    present.forEach { c ->
                        FilterChip(selected = filter == c, onClick = { filter = if (filter == c) null else c }, label = { Text(c.label) })
                    }
                }
            }
        }
        val total = shown.mapNotNull { it.totalCost }.sum()
        if (shown.isNotEmpty()) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatTile("${shown.size}", tr("zapisov"), Modifier.weight(1f))
                    StatTile(if (total > 0) formatMoney(total) ?: "–" else "–", tr("stroški skupaj"), Modifier.weight(1.6f))
                }
            }
        } else {
            item {
                EmptyState(
                    Icons.Default.Build, tr("Še ni zapisov"),
                    tr("Tapnite \"Nov vnos\" in slikajte servisni nalog, račun vulkanizerja ali zapisnik tehničnega pregleda."),
                )
            }
        }
        items(shown, key = { it.id }) { RecordCard(it, filter) { vm.open(Screen.RecordDetail(it.id)) } }
    }
}

@Composable
private fun RecordCard(r: ServiceRecord, highlight: Category?, onClick: () -> Unit) {
    AppCard(onClick = onClick) {
        Row(verticalAlignment = Alignment.Top) {
            DateBlock(r.date)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        r.workshop.ifBlank { r.categories.firstOrNull()?.label ?: tr("Servis") },
                        style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    formatMoney(r.totalCost, r.currency)?.let { Text(it, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary) }
                }
                r.km?.let { Text(fmtKm(it), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                val items = if (highlight != null) r.items.filter { it.category == highlight } else r.items
                items.take(5).forEach { item ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(item.category.icon(), null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            item.category.label + item.description.takeIf { it.isNotBlank() && it != item.category.label }?.let { ": $it" }.orEmpty(),
                            style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                val extra = listOfNotNull(
                    (items.size - 5).takeIf { it > 0 }?.let { tr("še {0} del", it) },
                    r.attachments.size.takeIf { it > 0 }?.let { trn(it, "{0} stran dokumenta|{0} strani dokumenta|{0} strani dokumenta|{0} strani dokumenta") },
                )
                if (extra.isNotEmpty()) Text(extra.joinToString(" · "), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** Day and month on a tinted square, the year below. */
@Composable
private fun DateBlock(date: LocalDate) {
    val months = listOf(tr("jan"), tr("feb"), tr("mar"), tr("apr"), tr("maj"), tr("jun"), tr("jul"), tr("avg"), tr("sep"), tr("okt"), tr("nov"), tr("dec"))
    Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = MaterialTheme.shapes.medium) {
        Column(Modifier.width(54.dp).padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("${date.dayOfMonth}", style = StatNumber, color = MaterialTheme.colorScheme.onPrimaryContainer)
            Text(months[date.monthValue - 1], style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
            Text("${date.year}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onPrimaryContainer)
        }
    }
}

@Composable
private fun DataTab(vm: AppViewModel, vehicle: Vehicle) {
    val uriHandler = LocalUriHandler.current
    val records = vm.records(vehicle.id)
    Column(
        Modifier.fillMaxSize().padding(16.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        TitledCard(tr("Vozilo"), CarIcon) {
            InfoRow(tr("Znamka in model"), vehicle.title)
            InfoRow(tr("Različica"), vehicle.variant)
            InfoRow(tr("Letnik"), vehicle.year?.toString())
            InfoRow("VIN", vehicle.vin)
            InfoRow(tr("Registrska oznaka"), vehicle.plate)
            InfoRow(tr("Motor"), listOf(vehicle.engine, vehicle.engineCode).filter { it.isNotBlank() }.joinToString(" · "))
            InfoRow(tr("Gorivo"), tr(vehicle.fuel))
            InfoRow(tr("Moč"), vehicle.powerKw?.let { tr("{0} kW ({1} KM)", it, (it * 1.36).toInt()) })
            InfoRow(tr("Prostornina"), vehicle.displacementCcm?.let { tr("{0} ccm", it) })
            InfoRow(tr("Menjalnik"), vehicle.transmission)
            InfoRow(tr("Prva registracija"), vehicle.firstRegistration?.let(::fmt))
            InfoRow(tr("Registracija do"), vehicle.registrationExpiry?.let(::fmt))
            InfoRow(tr("Zavarovanje do"), vehicle.insuranceExpiry?.let(::fmt))
            InfoRow(tr("Pnevmatike"), if (vehicle.seasonalTyres) tr("letne in zimske") else tr("celoletne"))
            InfoRow(tr("Opombe"), vehicle.notes)
        }

        RegistrationCard(vm, vehicle)

        ProfileSection(vm, vehicle)

        TitledCard(tr("Zadnje menjave"), Icons.Default.Build) {
            val last = Category.entries.mapNotNull { c -> records.firstOrNull { c in it.categories }?.let { c to it } }
            if (last.isEmpty()) Text(tr("Ni zapisov."), style = MaterialTheme.typography.bodyMedium)
            last.forEach { (c, r) -> InfoRow(c.label, fmt(r.date) + (r.km?.let { ", ${fmtKm(it)}" } ?: "")) }
            val total = records.mapNotNull { it.totalCost }.sum()
            if (total > 0) InfoRow(tr("Stroški skupaj"), formatMoney(total))
        }

        TitledCard(tr("Servisni intervali"), Icons.Default.DateRange) {
            val research = vehicle.scheduleResearch
            if (research != null) {
                Text(tr("Raziskano {0}", fmt(research.researchedOn)), style = MaterialTheme.typography.labelSmall)
                Text(research.summary, style = MaterialTheme.typography.bodyMedium)
                research.sources.take(6).forEach { s ->
                    Text(
                        s.title, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.clickable { runCatching { uriHandler.openUri(s.url) } }.padding(vertical = 3.dp),
                    )
                }
            } else {
                Text(
                    tr("Uporabljajo se splošni intervali. {0} lahko poišče intervale proizvajalca za točno ta model in motor.", vm.aiName),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                OutlinedButton(onClick = { vm.open(Screen.Intervals(vehicle.id)) }) { Text(tr("Uredi intervale")) }
                Button(onClick = { vm.researchSchedule(vehicle.id) }) { Text(if (research == null) tr("Raziskaj s {0}", vm.aiName) else tr("Raziskaj znova")) }
            }
        }
        Spacer(Modifier.size(96.dp))
    }
}
