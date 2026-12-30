package com.muri.carlog.ui

import com.muri.carlog.core.Lang
import androidx.compose.ui.semantics.Role
import androidx.compose.material3.RadioButton
import androidx.compose.foundation.selection.selectable
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.muri.carlog.notify.ReminderWorker
import java.time.LocalDate
import com.muri.carlog.core.tr

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(vm: AppViewModel) {
    val context = LocalContext.current
    var key by remember { mutableStateOf(vm.apiKey) }
    var model by remember { mutableStateOf(vm.model) }
    var provider by remember { mutableStateOf(vm.provider) }
    var openKey by remember { mutableStateOf(vm.openAiKey) }
    var openModel by remember { mutableStateOf(vm.openAiModel) }
    var soonDays by remember { mutableStateOf<Int?>(vm.store.soonDays) }
    var soonKm by remember { mutableStateOf<Int?>(vm.store.soonKm) }
    var pendingImport by remember { mutableStateOf<String?>(null) }

    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openOutputStream(uri)!!.use { it.write(vm.exportJson().toByteArray()) }
            }.onSuccess { vm.message = tr("Varnostna kopija shranjena.") }
                .onFailure { vm.error = tr("Izvoz ni uspel: {0}", it.message) }
        }
    }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching { context.contentResolver.openInputStream(uri)!!.use { it.readBytes().decodeToString() } }
                .onSuccess { pendingImport = it }
                .onFailure { vm.error = tr("Datoteke ni mogoče prebrati: {0}", it.message) }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(tr("Nastavitve")) },
                navigationIcon = { IconButton(onClick = { vm.back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, tr("Nazaj")) } },
            )
        },
        bottomBar = {
            SaveBar(tr("Shrani nastavitve"), {
                vm.saveSettings(provider, key, model, openKey, openModel, (soonDays ?: 30).coerceIn(1, 365), (soonKm ?: 1500).coerceIn(100, 50_000))
            })
        },
    ) { padding ->
        AppDialogs(vm)
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            LanguageSection(vm)
            ColorsSection(vm)

            FormSection(
                tr("Umetna inteligenca (neobvezno)"), Icons.Default.Star,
                hint = tr("AI prebere prometno dovoljenje, VIN, servisne naloge in račune ter poišče servisne intervale proizvajalca. Brez ključa aplikacija deluje z branjem na telefonu, spletnim preverjanjem VIN in splošnimi intervali."),
            ) {
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    SegmentedButton(
                        selected = provider == "claude", onClick = { provider = "claude" },
                        shape = SegmentedButtonDefaults.itemShape(0, 2),
                    ) { Text("Claude") }
                    SegmentedButton(
                        selected = provider == "openai", onClick = { provider = "openai" },
                        shape = SegmentedButtonDefaults.itemShape(1, 2),
                    ) { Text("ChatGPT") }
                }
                if (provider == "openai") {
                    KeyField(tr("OpenAI API ključ"), "sk-…", openKey) { openKey = it }
                    TextInput(tr("Model"), openModel, { openModel = it })
                    Hint(
                        tr("Ključ ustvarite na platform.openai.com (API keys). API se plača ločeno od naročnine ChatGPT Plus: na računu potrebujete dobroimetje (Billing). Model mora podpirati slike; če OpenAI model umakne, tu vpišite novejšega."),
                    )
                } else {
                    KeyField(tr("Anthropic API ključ"), "sk-ant-…", key) { key = it }
                    TextInput(tr("Model"), model, { model = it })
                    Hint(
                        tr("Ključ ustvarite na platform.claude.com (API keys). API se plača ločeno od naročnine Claude.ai: na računu potrebujete dobroimetje (Billing). Za nižje stroške vpišite model claude-haiku-5-5."),
                    )
                }
                Surface(color = MaterialTheme.colorScheme.surfaceContainerHighest, shape = MaterialTheme.shapes.small) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.Top) {
                        Icon(Icons.Default.Lock, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.width(10.dp))
                        Hint(
                            tr("Stroški gredo na vaš račun pri izbranem ponudniku: branje dokumenta stane nekaj centov, raziskava intervalov (s spletnim iskanjem) nekoliko več. Pri ponudniku nastavite mesečno omejitev porabe. Ključ je shranjen samo v zasebnem prostoru te aplikacije na tem telefonu."),
                        )
                    }
                }
            }

            ObdSettingsSection(vm)

            FormSection(tr("Opomniki"), Icons.Default.Notifications, hint = tr("Kdaj naj opomnik preide v \"Kmalu\" in pošlje obvestilo.")) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NumberField(tr("Opozori dni prej"), soonDays, { soonDays = it }, Modifier.weight(1f), suffix = tr("dni"))
                    NumberField(tr("Opozori km prej"), soonKm, { soonKm = it }, Modifier.weight(1f), suffix = "km")
                }
                OutlinedButton(onClick = {
                    val ok = ReminderWorker.postNotification(context, "test", tr("Avto Dnevnik"), listOf(tr("Preizkus obvestila")))
                    if (!ok) vm.error = tr("Obvestila niso dovoljena. Vklopite jih v nastavitvah telefona za Avto Dnevnik.")
                }, modifier = Modifier.fillMaxWidth()) { Text(tr("Preizkusi obvestilo")) }
            }

            FormSection(
                tr("Varnostna kopija"), Icons.Default.Share,
                hint = tr("Vsi podatki so samo na tem telefonu. Izvoz shrani vozila in zgodovino v datoteko JSON (brez skeniranih slik). Shranite jo npr. na Google Drive ali OneDrive."),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(onClick = { exporter.launch("avto-dnevnik-${LocalDate.now()}.json") }, modifier = Modifier.weight(1f)) { Text(tr("Izvozi")) }
                    OutlinedButton(
                        onClick = { importer.launch(arrayOf("application/json", "text/*", "application/octet-stream")) },
                        modifier = Modifier.weight(1f),
                    ) { Text(tr("Uvozi")) }
                }
            }

            FormSection(tr("O aplikaciji"), Icons.Default.Info) {
                Hint(tr("Avto Dnevnik je brezplačen in odprtokoden. Podatki o vozilih prihajajo iz javnih baz (NHTSA, EU Safety Gate, Wikipedia)."))
                val uri = androidx.compose.ui.platform.LocalUriHandler.current
                TextButton(onClick = { runCatching { uri.openUri("https://muri26-prog.github.io/AutoDiary/" + if (vm.lang == Lang.SL) "" else "${vm.lang.code}/") } }) { Text(tr("Spletna stran in posodobitve")) }
            }
            Spacer(Modifier.size(8.dp))
        }
    }

    pendingImport?.let { text ->
        AlertDialog(
            onDismissRequest = { pendingImport = null },
            title = { Text(tr("Uvozim varnostno kopijo?")) },
            text = { Text(tr("Uvoz zamenja VSE trenutne podatke v aplikaciji s podatki iz datoteke. Skenirane slike obstoječih zapisov ostanejo le, če so v kopiji isti zapisi.")) },
            confirmButton = { TextButton(onClick = { pendingImport = null; vm.importJson(text) }) { Text(tr("Zamenjaj podatke")) } },
            dismissButton = { TextButton(onClick = { pendingImport = null }) { Text(tr("Prekliči")) } },
        )
    }
}

@Composable
private fun Hint(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun KeyField(label: String, placeholder: String, value: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value, onValueChange = onChange,
        label = { Text(label) },
        placeholder = { Text(placeholder) },
        singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        shape = MaterialTheme.shapes.small,
        modifier = Modifier.fillMaxWidth(),
    )
}


/** Colour theme of the app; applied at once. */
@Composable
private fun ColorsSection(vm: AppViewModel) {
    FormSection(tr("Barve"), Icons.Default.Settings) {
        val options = listOf(
            AppColors.GREEN to tr("Zelena"),
            AppColors.WHITE to tr("Bela"),
            AppColors.GREY to tr("Siva"),
        )
        options.forEach { (value, label) ->
            Row(
                Modifier.fillMaxWidth().selectable(selected = vm.colors == value, role = Role.RadioButton) { vm.chooseColors(value) }
                    .padding(vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(selected = vm.colors == value, onClick = null)
                Spacer(Modifier.width(12.dp))
                Text(label, style = MaterialTheme.typography.bodyLarge)
            }
        }
        Text(
            tr("Svetle ali temne, kot je nastavljeno v telefonu."),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Language of the app; applied at once, like the OBD settings. */
@Composable
private fun LanguageSection(vm: AppViewModel) {
    FormSection(tr("Jezik") + if (vm.lang != Lang.EN) " · Language" else "", GlobeIcon) {
        val options = listOf("" to tr("Kot telefon")) + Lang.entries.map { it.code to it.label }
        options.forEach { (code, label) ->
            Row(
                Modifier.fillMaxWidth().selectable(selected = vm.languageSetting == code, role = Role.RadioButton) { vm.setLanguage(code) }
                    .padding(vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(selected = vm.languageSetting == code, onClick = null)
                Spacer(Modifier.width(12.dp))
                Text(label, style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
}
