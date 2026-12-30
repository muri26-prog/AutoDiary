package com.muri.carlog

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import coil3.ImageLoader
import coil3.compose.setSingletonImageLoaderFactory
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import okhttp3.OkHttpClient
import com.muri.carlog.notify.ReminderWorker
import com.muri.carlog.obd.ObdConnectionService
import com.muri.carlog.ui.AppTheme
import com.muri.carlog.ui.AppViewModel
import com.muri.carlog.ui.InsuranceEditScreen
import com.muri.carlog.ui.InsuranceScanScreen
import com.muri.carlog.ui.InsuranceScreen
import com.muri.carlog.ui.IntervalsScreen
import com.muri.carlog.ui.ObdScreen
import com.muri.carlog.ui.RecordDetailScreen
import com.muri.carlog.ui.RecordEditScreen
import com.muri.carlog.ui.RegistrationScanScreen
import com.muri.carlog.ui.ScanScreen
import com.muri.carlog.ui.Screen
import com.muri.carlog.ui.SettingsScreen
import com.muri.carlog.ui.VehicleDetailScreen
import com.muri.carlog.ui.VehicleEditScreen
import com.muri.carlog.ui.VehicleListScreen
import com.muri.carlog.ui.WebDecoderScreen

private const val IMAGE_AGENT = "AvtoDnevnik/1.0 (Android app; car maintenance log)"

class MainActivity : ComponentActivity() {
    private val viewModel: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        ReminderWorker.createChannel(this)
        ReminderWorker.schedule(this)
        if (savedInstanceState == null) openFromNotification(intent)
        setContent {
            // Wikimedia refuses pictures to clients that do not say who they are (the default "okhttp/…").
            setSingletonImageLoaderFactory { context ->
                ImageLoader.Builder(context)
                    .components {
                        add(OkHttpNetworkFetcherFactory(callFactory = {
                            OkHttpClient.Builder()
                                .addInterceptor { chain -> chain.proceed(chain.request().newBuilder().header("User-Agent", IMAGE_AGENT).build()) }
                                .build()
                        }))
                    }
                    .build()
            }
            AppTheme(colors = viewModel.colors) {
                val vm = viewModel
                BackHandler(enabled = vm.screen != Screen.Vehicles) { vm.back() }
                // Texts are read in the current language while composing: a new language composes everything again.
                key(vm.lang) {
                when (val screen = vm.screen) {
                    Screen.Vehicles -> VehicleListScreen(vm)
                    is Screen.VehicleEdit -> {
                        val draft = vm.vehicleDraft
                        if (draft != null) VehicleEditScreen(vm, draft) else LaunchedEffect(Unit) { vm.back() }
                    }
                    is Screen.VehicleDetail -> {
                        val vehicle = vm.vehicle(screen.vehicleId)
                        if (vehicle != null) VehicleDetailScreen(vm, vehicle) else LaunchedEffect(Unit) { vm.back() }
                    }
                    is Screen.Scan -> {
                        val vehicle = vm.vehicle(screen.vehicleId)
                        if (vehicle != null) ScanScreen(vm, vehicle) else LaunchedEffect(Unit) { vm.back() }
                    }
                    is Screen.RecordEdit -> {
                        val draft = vm.recordDraft
                        if (draft != null) RecordEditScreen(vm, draft) else LaunchedEffect(Unit) { vm.back() }
                    }
                    is Screen.RecordDetail -> {
                        val record = vm.record(screen.recordId)
                        if (record != null) RecordDetailScreen(vm, record) else LaunchedEffect(Unit) { vm.back() }
                    }
                    is Screen.Intervals -> {
                        val vehicle = vm.vehicle(screen.vehicleId)
                        if (vehicle != null) IntervalsScreen(vm, vehicle) else LaunchedEffect(Unit) { vm.back() }
                    }
                    Screen.Settings -> SettingsScreen(vm)
                    is Screen.Obd -> {
                        val vehicle = vm.vehicle(screen.vehicleId)
                        if (vehicle != null) ObdScreen(vm, vehicle) else LaunchedEffect(Unit) { vm.back() }
                    }
                    is Screen.Insurance -> {
                        val vehicle = vm.vehicle(screen.vehicleId)
                        if (vehicle != null) InsuranceScreen(vm, vehicle) else LaunchedEffect(Unit) { vm.back() }
                    }
                    is Screen.InsuranceScan -> {
                        val vehicle = vm.vehicle(screen.vehicleId)
                        if (vehicle != null) InsuranceScanScreen(vm, vehicle) else LaunchedEffect(Unit) { vm.back() }
                    }
                    is Screen.InsuranceEdit -> {
                        val draft = vm.insuranceDraft
                        if (draft != null) InsuranceEditScreen(vm, screen.vehicleId, draft) else LaunchedEffect(Unit) { vm.back() }
                    }
                    is Screen.RegistrationScan -> {
                        val vehicle = vm.vehicle(screen.vehicleId)
                        if (vehicle != null) RegistrationScanScreen(vm, vehicle) else LaunchedEffect(Unit) { vm.back() }
                    }
                    is Screen.WebDecoder -> {
                        val draft = vm.vehicleDraft
                        if (draft != null) WebDecoderScreen(vm, screen, draft.vehicle.vin) else LaunchedEffect(Unit) { vm.back() }
                    }
                }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        viewModel.obd.setAppVisible(true)
    }

    /** Minimized: the OBD connection stays, the dashboard pauses until the app is back. */
    override fun onStop() {
        viewModel.obd.setAppVisible(false)
        super.onStop()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openFromNotification(intent)
    }

    /** A tap on a reminder notification opens that vehicle. */
    private fun openFromNotification(intent: Intent?) {
        // The ongoing OBD notification opens the OBD screen of the connected vehicle.
        intent?.getStringExtra(ObdConnectionService.EXTRA_OBD_VEHICLE)?.takeIf { it.isNotBlank() }?.let { id ->
            val now = viewModel.screen
            if (viewModel.vehicle(id) != null && !(now is Screen.Obd && now.vehicleId == id)) viewModel.openObd(id)
            return
        }
        val id = intent?.getStringExtra(ReminderWorker.EXTRA_VEHICLE) ?: return
        if (viewModel.vehicle(id) != null) viewModel.open(Screen.VehicleDetail(id))
    }
}
