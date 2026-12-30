package com.muri.carlog.ui

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.muri.carlog.core.DemoObdTransport
import com.muri.carlog.core.DtcDatabase
import com.muri.carlog.core.ObdAdapter
import com.muri.carlog.core.ObdAdapters
import com.muri.carlog.core.ObdAnalysis
import com.muri.carlog.core.ObdConnection
import com.muri.carlog.core.ObdException
import com.muri.carlog.core.ObdFinding
import com.muri.carlog.core.ObdPid
import com.muri.carlog.core.ObdReport
import com.muri.carlog.core.ObdSession
import com.muri.carlog.core.Vehicle
import com.muri.carlog.core.WifiObd
import com.muri.carlog.obd.ObdBluetooth
import com.muri.carlog.obd.ObdConnectionService
import com.muri.carlog.storage.Store
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import com.muri.carlog.core.tr

/** What the OBD screen shows. */
data class ObdState(
    val vehicleId: String? = null,
    /** Progress text while connecting or reading; null when idle. */
    val busy: String? = null,
    val connected: Boolean = false,
    val demo: Boolean = false,
    /** The reading on screen: the one just made, or one picked from the history. */
    val report: ObdReport? = null,
    val findings: List<ObdFinding> = emptyList(),
    /** Live values the car has. */
    val available: List<ObdPid> = emptyList(),
    val live: Map<Int, Double> = emptyMap(),
    val min: Map<Int, Double> = emptyMap(),
    val max: Map<Int, Double> = emptyMap(),
    val liveOn: Boolean = false,
    /** Dashboard refreshes per second. */
    val rate: Double = 0.0,
    /** Finished dashboard rounds since live reading started. */
    val rounds: Int = 0,
    /** The car answered nothing in the last round; with its last reply ("NO DATA" …). */
    val silent: Boolean = false,
    val lastProblem: String = "",
    val error: String? = null,
)

/**
 * Connection to the OBD adapter chosen in Settings: one reading saved to the history, then live
 * values for the dashboard while the screen is open. Never writes to the car.
 */
class ObdController(
    private val context: Context,
    private val store: Store,
    private val scope: CoroutineScope,
    private val vehicle: (String) -> Vehicle?,
    private val estimatedKm: (String) -> Int?,
    private val save: (ObdReport) -> Unit,
    /** Saved readings of a car, newest first, to compare with. */
    private val history: (String) -> List<ObdReport> = { emptyList() },
) {
    var state by mutableStateOf(ObdState())
        internal set

    val bluetooth by lazy { ObdBluetooth(context) }

    private var session: ObdSession? = null
    private var lastLog = ""

    /** Commands and replies of the current or last connection, to send for help. */
    fun logText(): String = session?.logText() ?: lastLog
    private var job: Job? = null
    private var liveJob: Job? = null
    private var keepAliveJob: Job? = null

    /** The OBD screen shows the dashboard; the app is on screen (not minimized). */
    private var dashboardOpen = false
    private var appVisible = true

    init {
        // "Prekini" in the notification, or the app swiped away.
        ObdConnectionService.onDisconnect = { disconnect() }
    }

    // --- Settings ---------------------------------------------------------------------

    var adapterId by mutableStateOf(store.obdAdapterId)
        private set
    var deviceName by mutableStateOf(store.obdDeviceName)
        private set
    var deviceAddress by mutableStateOf(store.obdDeviceAddress)
        private set
    var deviceBle by mutableStateOf(store.obdDeviceBle)
        private set
    var wifiAddress by mutableStateOf(store.obdWifiAddress)
        private set

    val adapter: ObdAdapter? get() = ObdAdapters.byId(adapterId)

    /** How the chosen adapter is reached: its only way, or the one its paired device uses. */
    val connection: ObdConnection?
        get() {
            val a = adapter ?: return null
            return when {
                a.connections.size == 1 -> a.connections.first()
                deviceAddress.isBlank() -> a.connections.first()
                deviceBle -> ObdConnection.BLE
                else -> ObdConnection.CLASSIC
            }
        }

    val needsDevice: Boolean get() = connection == ObdConnection.BLE || connection == ObdConnection.CLASSIC

    /** "Carly · Carly-1234" for the connect button; null when nothing is chosen. */
    val label: String?
        get() {
            val a = adapter ?: return null
            return if (needsDevice && deviceName.isNotBlank()) "${a.name} · $deviceName" else a.name
        }

    fun chooseAdapter(id: String) {
        val changed = id != adapterId
        store.obdAdapterId = id
        adapterId = id
        val a = ObdAdapters.byId(id)
        // A device paired for another kind of connection does not fit the new model.
        if (changed && a != null && deviceAddress.isNotBlank()) {
            val fits = (deviceBle && ObdConnection.BLE in a.connections) || (!deviceBle && ObdConnection.CLASSIC in a.connections)
            if (!fits) chooseDevice(null)
        }
    }

    fun chooseDevice(device: com.muri.carlog.obd.ObdDevice?) {
        val a = adapter
        // A paired "dual" device is listed as Classic; the adapter model decides when it has only one way.
        val ble = when {
            device == null -> false
            a != null && ObdConnection.CLASSIC !in a.connections -> true
            a != null && ObdConnection.BLE !in a.connections -> false
            else -> device.ble
        }
        store.obdDeviceAddress = device?.address.orEmpty()
        store.obdDeviceName = device?.name.orEmpty()
        store.obdDeviceBle = ble
        deviceAddress = store.obdDeviceAddress
        deviceName = store.obdDeviceName
        deviceBle = store.obdDeviceBle
    }

    fun setWifi(address: String) {
        store.obdWifiAddress = address
        wifiAddress = store.obdWifiAddress
    }

    // --- Reading ----------------------------------------------------------------------

    /**
     * Opens the screen for a vehicle with its latest saved reading. A connection to the same
     * vehicle stays as it is; another vehicle ends it.
     */
    fun prepare(vehicleId: String, latest: ObdReport?) {
        val active = state.connected || job?.isActive == true
        if (active && state.vehicleId == vehicleId) return
        disconnect()
        state = ObdState(vehicleId = vehicleId, report = latest, findings = latest?.let { findings(it, emptyMap()) }.orEmpty())
    }

    fun show(report: ObdReport) {
        state = state.copy(report = report, findings = findings(report, if (state.report?.id == report.id) state.live else emptyMap()))
    }

    fun clearError() {
        state = state.copy(error = null)
    }

    fun connect(vehicleId: String) {
        val a = adapter
        if (a == null) {
            state = state.copy(error = tr("Najprej v nastavitvah izberite vmesnik OBD."))
            return
        }
        disconnect()
        val demo = connection == ObdConnection.DEMO
        state = state.copy(vehicleId = vehicleId, busy = tr("Povezujem z vmesnikom …"), demo = demo, error = null, live = emptyMap(), min = emptyMap(), max = emptyMap())
        job = scope.launch {
            try {
                // The code descriptions are a 1 MB file: load them away from the screen thread.
                withContext(Dispatchers.Default) { DtcDatabase.size }
                val transport = when (connection) {
                    ObdConnection.DEMO -> DemoObdTransport()
                    ObdConnection.WIFI -> {
                        val (host, port) = WifiObd.parse(wifiAddress)
                        WifiObd.open(host, port, ObdBluetooth.wifiSocketFactory(context))
                    }
                    else -> {
                        if (deviceAddress.isBlank()) throw ObdException(tr("Najprej v nastavitvah izberite napravo Bluetooth (vmesnik)."))
                        bluetooth.open(deviceAddress, deviceBle, a)
                    }
                }
                val s = ObdSession(transport)
                session = s
                s.start { state = state.copy(busy = it) }
                val report = s.report(vehicleId, LocalDate.now()) { state = state.copy(busy = it) }
                if (!demo) save(report)
                state = state.copy(
                    busy = null, connected = true, report = report, available = s.available,
                    live = s.latest.toMap(), findings = findings(report, s.latest),
                )
                // Stays connected in the background until "Prekini" or until the app is closed.
                if (!demo) {
                    val name = vehicle(vehicleId)?.title.orEmpty()
                    ObdConnectionService.start(context, listOf(name, a.name).filter { it.isNotBlank() }.joinToString(" · "), vehicleId)
                }
                update()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                closeSession()
                state = state.copy(busy = null, connected = false, liveOn = false, error = e.message ?: tr("Branje ni uspelo ({0}).", e.javaClass.simpleName))
            }
        }
    }

    /** The OBD screen opens or closes the dashboard (Live tab). */
    fun setLive(on: Boolean) {
        dashboardOpen = on
        update()
    }

    /** The app goes to the background or comes back: the dashboard pauses meanwhile, the connection stays. */
    fun setAppVisible(visible: Boolean) {
        appVisible = visible
        update()
    }

    /**
     * Live values while the dashboard is on screen; otherwise, while connected, only a light
     * keep-alive so the adapter link stays up. Never both at once: one command at a time.
     */
    private fun update() {
        val s = session
        val connected = s != null && state.connected && state.busy == null
        val wantLive = connected && dashboardOpen && appVisible
        if (wantLive) {
            if (liveJob?.isActive == true) return
            stopKeepAlive()
            startLive(s!!)
        } else {
            if (liveJob != null) {
                liveJob?.cancel()
                liveJob = null
            }
            if (state.liveOn) state = state.copy(liveOn = false, rate = 0.0)
            if (connected && keepAliveJob?.isActive != true) startKeepAlive(s!!)
        }
    }

    private fun stopKeepAlive() {
        keepAliveJob?.cancel()
        keepAliveJob = null
    }

    private fun startKeepAlive(s: ObdSession) {
        keepAliveJob = scope.launch {
            while (isActive) {
                delay(20_000)
                try {
                    s.keepAlive()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    connectionLost(e)
                    break
                }
            }
        }
    }

    private fun connectionLost(e: Exception) {
        closeSession()
        state = state.copy(connected = false, liveOn = false, error = tr("Povezava je prekinjena: {0}", e.message))
    }

    private fun startLive(s: ObdSession) {
        state = state.copy(liveOn = true, rounds = 0, rate = 0.0, silent = false)
        liveJob = scope.launch {
            var rounds = 0
            val started = System.nanoTime()
            while (isActive) {
                val values = try {
                    // Values appear as they come, not only at the end of a round.
                    s.liveRound { partial -> state = withValues(state, partial) }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    connectionLost(e)
                    break
                }
                rounds++
                val seconds = (System.nanoTime() - started) / 1e9
                val report = state.report
                state = withValues(state, values).copy(
                    rate = if (seconds > 0) rounds / seconds else 0.0, rounds = rounds,
                    silent = s.silentRounds > 0, lastProblem = s.lastProblem,
                    findings = if (report != null && rounds % 5 == 1) findings(report, values) else state.findings,
                )
                delay(50)
            }
        }
    }

    private fun withValues(st: ObdState, values: Map<Int, Double>): ObdState {
        val min = st.min.toMutableMap()
        val max = st.max.toMutableMap()
        values.forEach { (k, v) ->
            min[k] = minOf(min[k] ?: v, v)
            max[k] = maxOf(max[k] ?: v, v)
        }
        return st.copy(live = values, min = min, max = max)
    }

    fun disconnect() {
        job?.cancel()
        liveJob?.cancel()
        job = null
        liveJob = null
        stopKeepAlive()
        closeSession()
        if (state.connected || state.busy != null || state.liveOn) state = state.copy(connected = false, busy = null, liveOn = false)
    }

    private fun closeSession() {
        session?.let { lastLog = it.logText() }
        runCatching { session?.close() }
        session = null
        ObdConnectionService.stop(context)
    }

    /** Writes the findings again, e.g. in a new language. */
    fun refreshFindings() {
        val report = state.report ?: return
        state = state.copy(findings = findings(report, state.live))
    }

    private fun findings(report: ObdReport, live: Map<Int, Double>): List<ObdFinding> =
        ObdAnalysis.findings(report, vehicle(report.vehicleId), estimatedKm(report.vehicleId), live, history(report.vehicleId))
}
