package com.muri.carlog.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import com.muri.carlog.core.CoveragePrompt
import androidx.compose.material3.OutlinedTextField
import androidx.compose.foundation.layout.heightIn
import android.content.Context
import android.content.ClipboardManager
import android.content.ClipData
import android.net.Uri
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.muri.carlog.core.Cover
import com.muri.carlog.core.CoverageAnswer
import com.muri.carlog.core.Damage
import com.muri.carlog.core.InsuranceCheck
import com.muri.carlog.core.InsurancePolicy
import com.muri.carlog.core.PolicyCover
import com.muri.carlog.core.Snippet
import com.muri.carlog.core.Status
import com.muri.carlog.core.Vehicle
import com.muri.carlog.core.Verdict
import com.muri.carlog.core.fmt
import com.muri.carlog.core.tr
import com.muri.carlog.core.trn
import java.time.LocalDate
import java.time.temporal.ChronoUnit

// --- Entry card on the vehicle screen --------------------------------------------------

@Composable
fun InsuranceEntryCard(vehicle: Vehicle, color: Color = MaterialTheme.colorScheme.surfaceContainerLow, onClick: () -> Unit) {
    val policy = vehicle.insurance
    val today = LocalDate.now()
    AppCard(onClick = onClick, color = color) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBubble(ShieldIcon, MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.primaryContainer)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(tr("Zavarovanje"), style = MaterialTheme.typography.titleMedium)
                Text(
                    if (policy == null) tr("Skenirajte polico: ob nesreči ali škodi preverite, ali vas krije, in pokličite asistenco.")
                    else listOf(policy.insurer, policy.coverSummary).filter { it.isNotBlank() }.joinToString(" · ").ifBlank { tr("Polica brez podatkov") },
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            policyStatus(policy?.validTo ?: vehicle.insuranceExpiry, today)?.let { (status, text) ->
                Spacer(Modifier.width(8.dp))
                StatusPill(status, text)
            }
        }
    }
}

/** Valid / expires in N days / expired, for a pill. */
private fun policyStatus(validTo: LocalDate?, today: LocalDate): Pair<Status, String>? {
    validTo ?: return null
    val days = ChronoUnit.DAYS.between(today, validTo)
    return when {
        days < 0 -> Status.OVERDUE to tr("poteklo")
        days <= 30 -> Status.DUE_SOON to trn(days.toInt(), "še {0} dan|še {0} dni|še {0} dni|še {0} dni")
        else -> Status.OK to tr("velja do {0}", fmt(validTo))
    }
}

// --- Policy screen -------------------------------------------------------------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InsuranceScreen(vm: AppViewModel, vehicle: Vehicle, initialDamage: Damage? = null) {
    val policy = vehicle.insurance
    var confirmDelete by remember { mutableStateOf(false) }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(tr("Zavarovanje")) },
                navigationIcon = { IconButton(onClick = { vm.back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, tr("Nazaj")) } },
                actions = {
                    if (policy != null) {
                        IconButton(onClick = { vm.editInsurance(vehicle.id) }) { Icon(Icons.Default.Edit, tr("Uredi")) }
                        IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Default.Delete, tr("Izbriši")) }
                    }
                },
            )
        },
    ) { padding ->
        AppDialogs(vm)
        if (confirmDelete) {
            AlertDialog(
                onDismissRequest = { confirmDelete = false },
                title = { Text(tr("Izbrišem polico?")) },
                text = { Text(tr("Izbrisani bodo podatki police in skenirane strani. Datum poteka zavarovanja ostane.")) },
                confirmButton = { TextButton(onClick = { confirmDelete = false; vm.deleteInsurance(vehicle.id) }) { Text(tr("Izbriši")) } },
                dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(tr("Prekliči")) } },
            )
        }
        if (policy == null) {
            Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp)) {
                EmptyState(
                    ShieldIcon, tr("Ni shranjene police"),
                    tr("Slikajte zavarovalno polico in pogoje. Aplikacija prebere zavarovalnico, trajanje, kritja, franšize in telefonske številke, ob nesreči pa pove, ali vas polica krije."),
                ) {
                    Button(onClick = { vm.startInsuranceScan(vehicle.id) }, modifier = Modifier.fillMaxWidth()) { Text(tr("Skeniraj polico")) }
                    Spacer(Modifier.size(8.dp))
                    OutlinedButton(onClick = { vm.editInsurance(vehicle.id) }, modifier = Modifier.fillMaxWidth()) { Text(tr("Vpiši ročno")) }
                }
                AccidentCard(null)
            }
            return@Scaffold
        }
        // Screenshots open the list at the coverage check.
        val listState = rememberLazyListState(initialFirstVisibleItemIndex = if (initialDamage != null) 2 else 0)
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            state = listState,
            contentPadding = PaddingValues(16.dp, 12.dp, 16.dp, 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { PolicyCard(vm, vehicle, policy) }
            item { CallCard(policy) }
            item { CoverageCard(vm, vehicle, policy, initialDamage) }
            if (policy.text.isNotBlank()) item { SearchCard(policy) }
            item { CoversCard(policy) }
            if (policy.exclusions.isNotEmpty()) item {
                TitledCard(tr("Izključitve in obveznosti"), Icons.Default.Warning) {
                    policy.exclusions.forEach { Text("• $it", style = MaterialTheme.typography.bodyMedium) }
                }
            }
            item { AccidentCard(policy) }
            item {
                OutlinedButton(onClick = { vm.startInsuranceScan(vehicle.id) }, modifier = Modifier.fillMaxWidth()) { Text(tr("Skeniraj novo polico")) }
            }
            item {
                Text(
                    tr("Preverjanje je informativno. O kritju odloči zavarovalnica po pogojih vaše police."),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun PolicyCard(vm: AppViewModel, vehicle: Vehicle, policy: InsurancePolicy) {
    val context = LocalContext.current
    TitledCard(policy.insurer.ifBlank { tr("Zavarovalna polica") }, ShieldIcon, trailing = {
        policyStatus(policy.validTo, LocalDate.now())?.let { (status, text) -> StatusPill(status, text) }
    }) {
        InfoRow(tr("Produkt"), policy.product)
        InfoRow(tr("Številka police"), policy.policyNumber)
        InfoRow(tr("Velja"), listOfNotNull(policy.validFrom?.let(::fmt), policy.validTo?.let(::fmt)).joinToString(" – "))
        InfoRow(tr("Premija"), formatMoney(policy.premium, policy.currency))
        InfoRow(tr("Bonus / malus"), policy.bonus)
        InfoRow(tr("Registrska številka"), policy.plate)
        InfoRow(tr("VIN"), policy.vin)
        InfoRow(tr("Opombe"), policy.notes)
        InfoRow(tr("Prebral"), policy.readBy.takeIf { it.isNotBlank() }?.let { tr(it) })
        if (policy.attachments.isNotEmpty()) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(policy.attachments) { name ->
                    val file = vm.store.attachmentFile(name)
                    PageThumb(file, Modifier.size(72.dp, 96.dp)) { openFile(context, file) }
                }
            }
        }
        if (policy.vin.isNotBlank() && vehicle.vin.isNotBlank() && !policy.vin.equals(vehicle.vin, true)) {
            Text(tr("VIN na polici se ne ujema z VIN vozila."), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun CallCard(policy: InsurancePolicy) {
    val context = LocalContext.current
    fun dial(number: String) {
        val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + number.filter { it.isDigit() || it == '+' }))
        try {
            context.startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            vmlessToast(context, tr("Na telefonu ni aplikacije za klice."))
        }
    }
    if (policy.claimsPhone.isBlank() && policy.assistancePhone.isBlank()) return
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        if (policy.assistancePhone.isNotBlank()) Button(onClick = { dial(policy.assistancePhone) }, modifier = Modifier.weight(1f)) {
            Icon(Icons.Default.Phone, null, Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Column {
                Text(tr("Asistenca"))
                Text(policy.assistancePhone, style = MaterialTheme.typography.labelSmall)
            }
        }
        if (policy.claimsPhone.isNotBlank()) OutlinedButton(onClick = { dial(policy.claimsPhone) }, modifier = Modifier.weight(1f)) {
            Icon(Icons.Default.Phone, null, Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Column {
                Text(tr("Prijava škode"))
                Text(policy.claimsPhone, style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

private fun vmlessToast(context: android.content.Context, text: String) =
    android.widget.Toast.makeText(context, text, android.widget.Toast.LENGTH_SHORT).show()

private fun Verdict.status(): Status = when (this) {
    Verdict.COVERED -> Status.OK
    Verdict.PARTLY -> Status.DUE_SOON
    Verdict.NOT_COVERED, Verdict.NO_POLICY -> Status.OVERDUE
    Verdict.OTHER_PARTY -> Status.CHECK
    Verdict.UNCLEAR -> Status.UNKNOWN
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun CoverageCard(vm: AppViewModel, vehicle: Vehicle, policy: InsurancePolicy, initialDamage: Damage?) {
    var selected by rememberSaveable { mutableStateOf(initialDamage?.name) }
    var question by rememberSaveable { mutableStateOf("") }
    TitledCard(tr("Ali me polica krije?"), Icons.Default.Search) {
        val damage = Damage.entries.firstOrNull { it.name == selected }
        // The answer comes first, so it is in view right after a tap; the choices follow.
        if (damage != null) {
            val check = InsuranceCheck.check(policy, damage, LocalDate.now())
            Row(verticalAlignment = Alignment.CenterVertically) {
                StatusPill(check.verdict.status(), check.verdict.label)
                Spacer(Modifier.width(8.dp))
                Text(damage.label, style = MaterialTheme.typography.titleSmall)
            }
            check.covers.forEach { c -> CoverLine(c) }
            check.notes.forEach { Text(it, style = MaterialTheme.typography.bodyMedium) }
            if (check.snippets.isNotEmpty()) {
                Text(tr("V polici in pogojih:"), style = MaterialTheme.typography.labelLarge)
                check.snippets.forEach { SnippetText(it) }
            }
            HorizontalDivider(Modifier.padding(vertical = 4.dp))
        }
        Text(tr("Izberite, kaj se je zgodilo:"), style = MaterialTheme.typography.bodyMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(0.dp)) {
            Damage.entries.forEach { d ->
                FilterChip(
                    selected = selected == d.name,
                    onClick = { selected = if (selected == d.name) null else d.name },
                    label = { Text(d.label) },
                )
            }
        }
        HorizontalDivider(Modifier.padding(vertical = 4.dp))
        TextInput(tr("Kaj se je zgodilo?"), question, { question = it }, singleLine = false)
        var prompt by remember { mutableStateOf<String?>(null) }
        OutlinedButton(
            onClick = { prompt = CoveragePrompt.build(policy, vehicle, damage, question, LocalDate.now()) },
            enabled = damage != null || question.isNotBlank(),
            modifier = Modifier.fillMaxWidth(),
        ) { Text(tr("Vprašaj AI v brskalniku (brez ključa)")) }
        prompt?.let { text -> BrowserPromptDialog(text, onDismiss = { prompt = null }) }
        if (vm.hasAi) {
            Text(
                tr("Ali opišite škodo s svojimi besedami, {0} pa jo preveri po vaši polici in pogojih:", vm.aiName),
                style = MaterialTheme.typography.bodyMedium,
            )
            Button(
                onClick = { vm.askCoverage(vehicle.id, question) },
                enabled = question.isNotBlank(),
                modifier = Modifier.fillMaxWidth(),
            ) { Text(tr("Vprašaj {0}", vm.aiName)) }
            if (policy.attachments.isNotEmpty()) Text(
                tr("Strani police se pošljejo ponudniku {0} samo za ta odgovor.", if (vm.usesOpenAi) "OpenAI (ChatGPT)" else "Anthropic (Claude)"),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            vm.coverageAnswer?.let { AnswerBlock(it) }
        } else {
            Text(
                tr("Izberite škodo ali jo opišite, nato tapnite gumb: aplikacija sestavi vprašanje s podatki police (brez osebnih podatkov) in ga odpre v ChatGPT ali Claude v brskalniku. Z API ključem v Nastavitvah odgovori AI kar tukaj."),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * The question for a chat AI in the browser: shown first so it can be checked and edited, then
 * copied to the clipboard and opened in ChatGPT or Claude, or shared to another app.
 */
@Composable
private fun BrowserPromptDialog(initial: String, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var text by remember(initial) { mutableStateOf(initial) }
    fun copy() {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText(tr("Vprašanje za AI"), text))
    }
    fun open(base: String) {
        copy()
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(CoveragePrompt.chatUrl(base, text)))) }
        onDismiss()
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("Vprašanje za AI")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    tr("Preverite besedilo. Ob odprtju se kopira v odložišče: če se v klepetu ne prikaže, ga prilepite. ChatGPT ga lahko pošlje takoj. Pošlje se ponudniku, ki ga izberete."),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = text, onValueChange = { text = it },
                    textStyle = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp),
                )
                Button(onClick = { open(CoveragePrompt.CHATGPT) }, modifier = Modifier.fillMaxWidth()) { Text(tr("Odpri v ChatGPT")) }
                Button(onClick = { open(CoveragePrompt.CLAUDE) }, modifier = Modifier.fillMaxWidth()) { Text(tr("Odpri v Claude")) }
                OutlinedButton(onClick = {
                    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
                    runCatching { context.startActivity(Intent.createChooser(send, tr("Deli z aplikacijo"))) }
                    onDismiss()
                }, modifier = Modifier.fillMaxWidth()) { Text(tr("Deli z drugo aplikacijo (Gemini, Copilot …)")) }
            }
        },
        confirmButton = { TextButton(onClick = { copy(); onDismiss() }) { Text(tr("Kopiraj")) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Zapri")) } },
    )
}

@Composable
private fun AnswerBlock(answer: CoverageAnswer) {
    AppCard(color = answer.verdict.status().container()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            StatusPill(answer.verdict.status(), answer.verdict.label)
            if (answer.cover.isNotBlank()) {
                Spacer(Modifier.width(8.dp))
                Text(answer.cover, style = MaterialTheme.typography.titleSmall)
            }
        }
        Text("„${answer.question}“", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (answer.deductible.isNotBlank()) Text(tr("Franšiza: {0}", answer.deductible), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
        if (answer.explanation.isNotBlank()) Text(answer.explanation, style = MaterialTheme.typography.bodyMedium)
        answer.quotes.forEach { Text("“$it”", style = MaterialTheme.typography.bodySmall) }
        if (answer.steps.isNotEmpty()) {
            Text(tr("Kaj storiti zdaj"), style = MaterialTheme.typography.labelLarge)
            answer.steps.forEachIndexed { i, step -> Text("${i + 1}. $step", style = MaterialTheme.typography.bodyMedium) }
        }
        answer.rawText?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
    }
}

@Composable
private fun CoverLine(c: PolicyCover) {
    Column(Modifier.padding(vertical = 2.dp)) {
        Text(c.cover.label + if (c.name.isNotBlank() && !c.name.equals(c.cover.label, true)) " · ${c.name}" else "", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
        val facts = listOfNotNull(
            c.sumInsured.takeIf { it.isNotBlank() }?.let { tr("vsota {0}", it) },
            c.deductible.takeIf { it.isNotBlank() }?.let { tr("franšiza {0}", it) },
            c.notes.takeIf { it.isNotBlank() },
        )
        if (facts.isNotEmpty()) Text(facts.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun CoversCard(policy: InsurancePolicy) {
    TitledCard(tr("Kritja na polici"), ShieldIcon) {
        if (policy.covers.isEmpty()) Text(tr("Ni prepoznanih kritij. Dodajte jih z Uredi."), style = MaterialTheme.typography.bodyMedium)
        policy.covers.forEach { CoverLine(it) }
        val missing = listOf(Cover.FULL_CASCO, Cover.ASSISTANCE, Cover.GLASS).filterNot(policy::has)
        if (policy.covers.isNotEmpty() && missing.isNotEmpty()) {
            Text(tr("Na polici ni: {0}", missing.joinToString(", ") { it.label }), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun SearchCard(policy: InsurancePolicy) {
    var query by rememberSaveable { mutableStateOf("") }
    TitledCard(tr("Išči po polici in pogojih"), Icons.Default.Search) {
        TextInput(tr("npr. toča, steklo, alkohol, kuna"), query, { query = it })
        if (query.trim().length >= 3) {
            val hits = remember(query, policy.text) { InsuranceCheck.search(policy.text, query) }
            Text(trn(hits.size, "{0} zadetek|{0} zadetka|{0} zadetki|{0} zadetkov"), style = MaterialTheme.typography.labelLarge)
            hits.forEach { SnippetText(it) }
        }
    }
}

@Composable
private fun SnippetText(snippet: Snippet) {
    val highlight = SpanStyle(fontWeight = FontWeight.Bold, background = MaterialTheme.colorScheme.tertiaryContainer)
    val text: AnnotatedString = buildAnnotatedString {
        append(snippet.text)
        snippet.hits.forEach { r -> if (r.last < snippet.text.length) addStyle(highlight, r.first, r.last + 1) }
    }
    Text(text, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 2.dp))
}

/** What to do right after an accident, with the policy's phone numbers when known. */
@Composable
private fun AccidentCard(policy: InsurancePolicy?) {
    TitledCard(tr("Ob prometni nesreči"), Icons.Default.Warning) {
        val steps = listOf(
            tr("Ustavite, prižgite varnostne utripalke, oblecite odsevni jopič in zavarujte mesto nesreče z varnostnim trikotnikom."),
            tr("Ob poškodovanih pokličite 112. Policijo (113) pokličite, ko je kdo poškodovan, ko se udeleženci ne strinjajo, ko povzročitelj pobegne ali ko je vpleteno tuje vozilo brez podatkov."),
            tr("Izpolnite in podpišite Evropsko poročilo o prometni nesreči skupaj z drugim voznikom. Zapišite registrske številke, zavarovalnice in številke polic."),
            tr("Fotografirajte vozila, položaj na cesti, poškodbe in prometne znake. Zapišite priče."),
            tr("Pred naročilom vleke pokličite asistenco svoje zavarovalnice{0}.", policy?.assistancePhone?.takeIf { it.isNotBlank() }?.let { " ($it)" }.orEmpty()),
            tr("Škodo čim prej prijavite zavarovalnici{0}; rok je v pogojih police.", policy?.claimsPhone?.takeIf { it.isNotBlank() }?.let { " ($it)" }.orEmpty()),
        )
        steps.forEachIndexed { i, s -> Text("${i + 1}. $s", style = MaterialTheme.typography.bodyMedium) }
    }
}

// --- Scan --------------------------------------------------------------------------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InsuranceScanScreen(vm: AppViewModel, vehicle: Vehicle) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(tr("Skeniraj polico")) },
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
                tr("Slikajte polico (stran s kritji in zneski) in, če jih imate, še pogoje zavarovanja. Lahko izberete tudi PDF police, ki ste ga dobili po e-pošti."),
                style = MaterialTheme.typography.bodyMedium,
            )
            PageCollector(vm, cameraLabel = if (vm.pages.isEmpty()) tr("Slikaj") else tr("Slikaj naslednjo stran"))
            Button(
                onClick = { vm.readInsurance(vehicle.id) },
                enabled = vm.pages.isNotEmpty(),
                modifier = Modifier.fillMaxWidth(),
            ) { Text(if (vm.hasAi) tr("Preberi s {0}", vm.aiName) else tr("Preberi na telefonu (brezplačno)")) }
            if (vm.hasAi) {
                OutlinedButton(
                    onClick = { vm.readInsurance(vehicle.id, useAi = false) },
                    enabled = vm.pages.isNotEmpty(),
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(tr("Preberi na telefonu (brezplačno, brez AI)")) }
            }
            OutlinedButton(
                onClick = { vm.manualInsuranceFromPages(vehicle.id) },
                enabled = vm.pages.isNotEmpty(),
                modifier = Modifier.fillMaxWidth(),
            ) { Text(tr("Shrani slike in vpiši ročno")) }
            Text(
                if (vm.hasAi) tr("{0} prebere tudi izključitve in pogoje, ki odločajo ob škodi. Branje na telefonu najde zavarovalnico, datume, številke in običajna kritja; celotno besedilo ostane za iskanje.", vm.aiName)
                else tr("Branje na telefonu najde zavarovalnico, datume, številke in običajna kritja; celotno besedilo ostane za iskanje. Z API ključem v Nastavitvah AI prebere še izključitve in franšize."),
                style = MaterialTheme.typography.bodySmall,
            )
            Text(
                tr("Polica vsebuje osebne podatke. Shranjena ostane le na tem telefonu; pri branju z AI se strani pošljejo izbranemu ponudniku samo za branje."),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

// --- Review and edit ---------------------------------------------------------------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InsuranceEditScreen(vm: AppViewModel, vehicleId: String, draft: InsuranceDraft) {
    val context = LocalContext.current
    val p = draft.policy
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (draft.warnings.isNotEmpty() || draft.pages.isNotEmpty()) tr("Preveri prebrano") else tr("Polica")) },
                navigationIcon = { IconButton(onClick = { vm.back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, tr("Nazaj")) } },
            )
        },
        bottomBar = { SaveBar(tr("Shrani polico"), { vm.saveInsurance(vehicleId) }) },
    ) { padding ->
        AppDialogs(vm)
        Column(
            Modifier.fillMaxSize().padding(padding).padding(16.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (draft.warnings.isNotEmpty()) {
                AppCard(color = MaterialTheme.colorScheme.errorContainer) {
                    Text(tr("Preverite in popravite podatke, nato shranite."), style = MaterialTheme.typography.titleSmall)
                    draft.warnings.forEach { w ->
                        Row(verticalAlignment = Alignment.Top) {
                            Icon(Icons.Default.Warning, null, modifier = Modifier.size(16.dp).padding(top = 2.dp))
                            Text(" $w", style = MaterialTheme.typography.bodySmall)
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
            FormSection(tr("Polica"), ShieldIcon) {
                TextInput(tr("Zavarovalnica"), p.insurer, { v -> vm.updateInsuranceDraft { it.copy(insurer = v) } })
                TextInput(tr("Produkt"), p.product, { v -> vm.updateInsuranceDraft { it.copy(product = v) } })
                TextInput(tr("Številka police"), p.policyNumber, { v -> vm.updateInsuranceDraft { it.copy(policyNumber = v) } })
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DateField(tr("Velja od"), p.validFrom, { d -> vm.updateInsuranceDraft { it.copy(validFrom = d) } }, Modifier.weight(1f))
                    DateField(tr("Velja do"), p.validTo, { d -> vm.updateInsuranceDraft { it.copy(validTo = d) } }, Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AmountField(tr("Premija"), p.premium, { a -> vm.updateInsuranceDraft { it.copy(premium = a) } }, Modifier.weight(1f))
                    TextInput(tr("Bonus / malus"), p.bonus, { v -> vm.updateInsuranceDraft { it.copy(bonus = v) } }, Modifier.weight(1f))
                }
                TextInput(tr("Registrska številka"), p.plate, { v -> vm.updateInsuranceDraft { it.copy(plate = v) } })
                TextInput(tr("VIN"), p.vin, { v -> vm.updateInsuranceDraft { it.copy(vin = v) } })
            }
            FormSection(tr("Telefonske številke"), Icons.Default.Phone) {
                TextInput(tr("Asistenca"), p.assistancePhone, { v -> vm.updateInsuranceDraft { it.copy(assistancePhone = v) } })
                TextInput(tr("Prijava škode"), p.claimsPhone, { v -> vm.updateInsuranceDraft { it.copy(claimsPhone = v) } })
            }
            FormSection(tr("Kritja"), ShieldIcon, hint = tr("Označite, kar vključuje vaša polica, in vpišite franšizo, kot je na polici.")) {
                Cover.entries.forEach { cover ->
                    val current = p.cover(cover)
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = current != null, onCheckedChange = { on ->
                                vm.updateInsuranceDraft { pol ->
                                    pol.copy(covers = if (on) pol.covers + PolicyCover(cover) else pol.covers.filterNot { it.cover == cover })
                                }
                            })
                            Column(Modifier.weight(1f)) {
                                Text(cover.label, style = MaterialTheme.typography.bodyLarge)
                                Text(cover.info, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        if (current != null) {
                            fun update(change: (PolicyCover) -> PolicyCover) = vm.updateInsuranceDraft { pol ->
                                pol.copy(covers = pol.covers.map { if (it.cover == cover) change(it) else it })
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(start = 48.dp)) {
                                TextInput(tr("Franšiza"), current.deductible, { v -> update { it.copy(deductible = v) } }, Modifier.weight(1f))
                                TextInput(tr("Vsota"), current.sumInsured, { v -> update { it.copy(sumInsured = v) } }, Modifier.weight(1f))
                            }
                            if (current.notes.isNotBlank() || current.name.isNotBlank()) {
                                TextInput(tr("Opomba"), current.notes, { v -> update { it.copy(notes = v) } }, Modifier.padding(start = 48.dp, top = 6.dp))
                            }
                        }
                    }
                }
            }
            FormSection(tr("Izključitve in obveznosti"), Icons.Default.Warning, hint = tr("Ena vrstica = ena točka, npr. \"ključi v vozilu niso kriti\".")) {
                var exclusions by remember(p.id) { mutableStateOf(p.exclusions.joinToString("\n")) }
                TextInput(
                    tr("Izključitve"), exclusions,
                    { v ->
                        exclusions = v
                        vm.updateInsuranceDraft { it.copy(exclusions = v.lines().map(String::trim).filter(String::isNotEmpty)) }
                    },
                    singleLine = false,
                )
                TextInput(tr("Opombe"), p.notes, { v -> vm.updateInsuranceDraft { it.copy(notes = v) } }, singleLine = false)
            }
        }
    }
}
