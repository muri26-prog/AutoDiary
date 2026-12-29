package com.muri.carlog.ui

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.muri.carlog.core.DecoderText
import com.muri.carlog.core.VehicleInfo
import com.muri.carlog.core.VinDecoder
import kotlinx.coroutines.delay
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import com.muri.carlog.core.tr

/**
 * A web VIN decoder in an in-app browser. The page stays visible (cookie banners, captchas), the
 * app types the VIN into the page's search field and submits it, then reads the text of the result
 * page as the user would copy it, and takes the data over once the page shows this car.
 */
@SuppressLint("SetJavaScriptEnabled")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WebDecoderScreen(vm: AppViewModel, screen: Screen.WebDecoder, rawVin: String) {
    val vin = remember(rawVin) { VinDecoder.normalize(rawVin) }
    var webView by remember { mutableStateOf<WebView?>(null) }
    var loading by remember { mutableStateOf(true) }
    var pageCount by remember { mutableIntStateOf(0) }
    var found by remember { mutableStateOf<VehicleInfo?>(null) }
    var status by remember { mutableStateOf(tr("Odpiram stran …")) }
    var autoFillTries by remember { mutableIntStateOf(0) }
    var taken by remember { mutableStateOf(false) }

    fun take(info: VehicleInfo) {
        if (taken) return
        taken = true
        vm.takeWebDecoderResult(info.copy(specsSource = screen.name), screen.name)
    }

    fun fillVin(view: WebView) {
        autoFillTries++
        view.evaluateJavascript(fillScript(vin)) { result ->
            status = when (unquote(result)) {
                "submitted" -> tr("VIN vpisan, čakam na rezultat …")
                "filled" -> tr("VIN vpisan. Če se rezultat ne prikaže, tapnite gumb za iskanje na strani.")
                else -> tr("Polja za VIN nisem našel. Prilepite VIN na strani (že je kopiran).")
            }
        }
    }

    // Reads the page every 2 s: results of many decoders appear without a new page load.
    LaunchedEffect(webView, pageCount) {
        val view = webView ?: return@LaunchedEffect
        repeat(20) {
            delay(2_000)
            if (taken) return@LaunchedEffect
            view.evaluateJavascript(TEXT_SCRIPT) { result ->
                val text = unquote(result)
                val info = DecoderText.parse(text)
                if (info.specs.isEmpty()) return@evaluateJavascript
                found = info
                val sameCar = info.vin.isBlank() || info.vin == vin || text.replace(" ", "").contains(vin)
                // Take it over on its own when the page clearly shows this car's data.
                if (sameCar && DecoderText.basicFields(info) >= 3 && text.replace(" ", "").contains(vin)) take(info)
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose { webView?.destroy() }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(screen.name) },
                navigationIcon = { IconButton(onClick = { vm.back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, tr("Nazaj")) } },
                actions = { TextButton(onClick = { webView?.let(::fillVin) }) { Text(tr("Vpiši VIN")) } },
            )
        },
        bottomBar = {
            Surface(tonalElevation = 3.dp) {
                Column(Modifier.fillMaxWidth().padding(12.dp)) {
                    val info = found
                    Text(
                        if (info != null) tr("Na strani je {0} podatkov ({1} osnovnih). {2}", info.specs.size, DecoderText.basicFields(info), status) else status,
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(vin, style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
                        Button(enabled = info != null, onClick = { info?.let(::take) }) { Text(tr("Prevzemi podatke")) }
                    }
                }
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { context ->
                    WebView(context).apply {
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.allowFileAccess = false
                        settings.allowContentAccess = false
                        webViewClient = object : WebViewClient() {
                            override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
                                loading = true
                            }

                            override fun onPageFinished(view: WebView, url: String?) {
                                loading = false
                                pageCount++
                                // Type the VIN once on the first page; the user can repeat it with "Vpiši VIN".
                                if (autoFillTries == 0) view.postDelayed({ fillVin(view) }, 1_200)
                            }

                            // Only web pages stay in the app; other links (app stores, mail) are not followed.
                            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
                                request.url.scheme != "https" && request.url.scheme != "http"
                        }
                        loadUrl(screen.url)
                        webView = this
                    }
                },
            )
        }
    }
}

private const val TEXT_SCRIPT = "(function(){return document.body ? document.body.innerText : '';})()"

/** Finds the VIN field (by name, id, placeholder or label, else the only text field), types the VIN and submits. */
private fun fillScript(vin: String): String = """
    (function(vin){
      var inputs = Array.prototype.slice.call(document.querySelectorAll('input'))
        .filter(function(i){ var t=(i.type||'text').toLowerCase(); return (t=='text'||t=='search') && i.offsetParent !== null; });
      var hint = function(i){ return ((i.name||'')+' '+(i.id||'')+' '+(i.placeholder||'')+' '+(i.getAttribute('aria-label')||'')).toLowerCase(); };
      var el = inputs.filter(function(i){ return /vin|nadwozia|chassis|fin\b/.test(hint(i)); })[0] || (inputs.length==1 ? inputs[0] : null);
      if (!el) return 'noinput';
      var setter = Object.getOwnPropertyDescriptor(HTMLInputElement.prototype, 'value').set;
      setter.call(el, vin);
      el.dispatchEvent(new Event('input', {bubbles:true}));
      el.dispatchEvent(new Event('change', {bubbles:true}));
      var form = el.form;
      var btn = (form && form.querySelector('button[type=submit],input[type=submit],button:not([type=button])')) ||
                (form && form.querySelector('button'));
      if (btn) { btn.click(); return 'submitted'; }
      if (form) { if (form.requestSubmit) form.requestSubmit(); else form.submit(); return 'submitted'; }
      el.dispatchEvent(new KeyboardEvent('keydown', {key:'Enter', keyCode:13, bubbles:true}));
      return 'filled';
    })('$vin')
""".trimIndent()

/** evaluateJavascript returns a JSON value: a quoted string for our scripts. */
private fun unquote(result: String?): String =
    runCatching { (Json.parseToJsonElement(result ?: "\"\"") as? JsonPrimitive)?.content }.getOrNull().orEmpty()
