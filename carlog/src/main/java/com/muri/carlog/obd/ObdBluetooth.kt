package com.muri.carlog.obd

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothGattService
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothSocket
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import androidx.core.content.ContextCompat
import com.muri.carlog.core.ObdAdapter
import com.muri.carlog.core.ObdAdapters
import com.muri.carlog.core.ObdException
import com.muri.carlog.core.ObdTransport
import com.muri.carlog.core.StreamObdTransport
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID
import javax.net.SocketFactory
import com.muri.carlog.core.tr

/** A Bluetooth device the user can pick as OBD adapter. */
data class ObdDevice(val address: String, val name: String, val ble: Boolean, val bonded: Boolean)

/**
 * Bluetooth Classic (RFCOMM serial port) and Bluetooth LE (GATT) connections to OBD adapters.
 * All calls need the Bluetooth permissions from [permissions]; the UI asks for them first.
 */
class ObdBluetooth(private val context: Context) {
    private val manager: BluetoothManager? = context.getSystemService(BluetoothManager::class.java)
    val adapter: BluetoothAdapter? get() = manager?.adapter

    val available: Boolean get() = adapter != null
    val enabled: Boolean get() = runCatching { adapter?.isEnabled == true }.getOrDefault(false)

    fun hasPermissions(): Boolean = permissions().all {
        ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
    }

    /** Paired devices, OBD-looking names first. */
    @SuppressLint("MissingPermission")
    fun bonded(): List<ObdDevice> {
        if (!hasPermissions()) return emptyList()
        val devices = runCatching { adapter?.bondedDevices.orEmpty() }.getOrDefault(emptySet())
        return devices.map { d ->
            val name = runCatching { d.name }.getOrNull().orEmpty()
            ObdDevice(d.address, name.ifBlank { d.address }, ble = d.type == BluetoothDevice.DEVICE_TYPE_LE, bonded = true)
        }.sortedWith(compareByDescending<ObdDevice> { ObdAdapters.looksLikeObd(it.name) }.thenBy { it.name.lowercase() })
    }

    /** Looks for Bluetooth LE adapters nearby for [durationMs]; Classic adapters are paired in the phone's settings. */
    @SuppressLint("MissingPermission")
    suspend fun scanBle(durationMs: Long = 10_000, onFound: (ObdDevice) -> Unit) {
        if (!hasPermissions()) throw ObdException(tr("Aplikacija nima dovoljenja za Bluetooth."))
        val scanner = adapter?.bluetoothLeScanner ?: throw ObdException(tr("Bluetooth je izklopljen."))
        val callback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                val name = result.scanRecord?.deviceName ?: runCatching { result.device.name }.getOrNull()
                if (!name.isNullOrBlank()) onFound(ObdDevice(result.device.address, name, ble = true, bonded = false))
            }
        }
        scanner.startScan(callback)
        try {
            delay(durationMs)
        } finally {
            runCatching { scanner.stopScan(callback) }
        }
    }

    /** Opens the chosen device. [ble] says which kind of connection the device uses. */
    suspend fun open(address: String, ble: Boolean, hint: ObdAdapter?): ObdTransport {
        if (!hasPermissions()) throw ObdException(tr("Aplikacija nima dovoljenja za Bluetooth."))
        if (!enabled) throw ObdException(tr("Bluetooth je izklopljen. Vklopite ga in poskusite znova."))
        val device = runCatching { adapter!!.getRemoteDevice(address) }.getOrNull()
            ?: throw ObdException(tr("Naprava {0} ni veljavna. Izberite vmesnik znova v nastavitvah.", address))
        return if (ble) BleObdTransport.open(context, device, hint) else openClassic(device)
    }

    @SuppressLint("MissingPermission")
    private suspend fun openClassic(device: BluetoothDevice): ObdTransport = withContext(Dispatchers.IO) {
        runCatching { adapter?.cancelDiscovery() }
        // Cheap clones often only accept one of these ways.
        val attempts: List<() -> BluetoothSocket> = listOf(
            { device.createRfcommSocketToServiceRecord(SPP) },
            { device.createInsecureRfcommSocketToServiceRecord(SPP) },
            { device.javaClass.getMethod("createRfcommSocket", Integer.TYPE).invoke(device, 1) as BluetoothSocket },
        )
        for (make in attempts) {
            val socket = runCatching { make() }.getOrNull() ?: continue
            try {
                socket.connect()
                return@withContext StreamObdTransport(socket.inputStream, socket.outputStream) { socket.close() }
            } catch (e: Exception) {
                runCatching { socket.close() }
            }
        }
        throw ObdException(
            tr("Povezava z vmesnikom ni uspela. Preverite, da je vmesnik v vtičnici OBD, da je kontakt vklopljen in da vmesnika ne uporablja druga aplikacija (npr. Carly)."),
        )
    }

    companion object {
        /** Serial Port Profile: what ELM327 Bluetooth adapters offer. */
        val SPP: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")

        fun permissions(): Array<String> = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            arrayOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_SCAN)
        } else {
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
        }

        /**
         * A Wi-Fi adapter's network has no internet, so Android may send traffic over mobile data
         * instead. Sockets from this factory go over Wi-Fi.
         */
        fun wifiSocketFactory(context: Context): SocketFactory {
            val cm = context.getSystemService(ConnectivityManager::class.java) ?: return SocketFactory.getDefault()
            @Suppress("DEPRECATION")
            val wifi = runCatching {
                cm.allNetworks.firstOrNull { cm.getNetworkCapabilities(it)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true }
            }.getOrNull()
            return wifi?.socketFactory ?: SocketFactory.getDefault()
        }
    }
}

/**
 * Bluetooth LE adapters (Carly, Vgate iCar Pro BLE, OBDLink CX, Veepeak BLE, …): the ELM327 text
 * goes through one characteristic that notifies and one that is written.
 */
@SuppressLint("MissingPermission")
private class BleObdTransport(private val device: BluetoothDevice, private val hint: ObdAdapter?) : ObdTransport {
    private val chunks = Channel<ByteArray>(Channel.UNLIMITED)
    private val writes = Channel<Int>(Channel.CONFLATED)
    private val ready = CompletableDeferred<Unit>()
    private var gatt: BluetoothGatt? = null
    private var writeChar: BluetoothGattCharacteristic? = null

    private val callback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            when (newState) {
                BluetoothProfile.STATE_CONNECTED -> if (!g.discoverServices()) fail(tr("Iskanje storitev vmesnika ni uspelo."))
                BluetoothProfile.STATE_DISCONNECTED -> {
                    fail(tr("Vmesnik je prekinil povezavo."))
                    chunks.close()
                }
            }
        }

        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            if (status != BluetoothGatt.GATT_SUCCESS) return fail(tr("Iskanje storitev vmesnika ni uspelo ({0}).", status))
            val (notify, write) = pick(g.services, hint)
                ?: return fail(tr("Naprava nima podatkovnega kanala, ki ga uporabljajo vmesniki OBD. Ali je izbrana prava naprava?"))
            writeChar = write
            g.setCharacteristicNotification(notify, true)
            val cccd = notify.getDescriptor(CCCD) ?: run { ready.complete(Unit); return }
            val value = if (notify.properties and BluetoothGattCharacteristic.PROPERTY_NOTIFY != 0) {
                BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
            } else {
                BluetoothGattDescriptor.ENABLE_INDICATION_VALUE
            }
            val started = if (Build.VERSION.SDK_INT >= 33) {
                g.writeDescriptor(cccd, value) == BluetoothGatt.GATT_SUCCESS
            } else {
                @Suppress("DEPRECATION")
                run { cccd.value = value; g.writeDescriptor(cccd) }
            }
            if (!started) ready.complete(Unit)
        }

        override fun onDescriptorWrite(g: BluetoothGatt, descriptor: BluetoothGattDescriptor, status: Int) {
            ready.complete(Unit)
        }

        @Deprecated("Android 12 and older")
        override fun onCharacteristicChanged(g: BluetoothGatt, characteristic: BluetoothGattCharacteristic) {
            @Suppress("DEPRECATION")
            characteristic.value?.let { chunks.trySend(it.copyOf()) }
        }

        override fun onCharacteristicChanged(g: BluetoothGatt, characteristic: BluetoothGattCharacteristic, value: ByteArray) {
            chunks.trySend(value.copyOf())
        }

        override fun onCharacteristicWrite(g: BluetoothGatt, characteristic: BluetoothGattCharacteristic, status: Int) {
            writes.trySend(status)
        }
    }

    private fun fail(message: String) {
        if (!ready.isCompleted) ready.completeExceptionally(ObdException(message))
    }

    override suspend fun send(bytes: ByteArray) {
        val g = gatt ?: throw ObdException(tr("Povezava z vmesnikom je prekinjena."))
        val c = writeChar ?: throw ObdException(tr("Povezava z vmesnikom je prekinjena."))
        val type = if (c.properties and BluetoothGattCharacteristic.PROPERTY_WRITE != 0) {
            BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
        } else {
            BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
        }
        // BLE packets carry 20 bytes unless a bigger size is agreed; ELM327 commands are shorter anyway.
        for (part in bytes.toList().chunked(20).map { it.toByteArray() }) {
            while (writes.tryReceive().isSuccess) { /* drop old confirmations */ }
            val started = if (Build.VERSION.SDK_INT >= 33) {
                g.writeCharacteristic(c, part, type) == BluetoothGatt.GATT_SUCCESS
            } else {
                @Suppress("DEPRECATION")
                run { c.writeType = type; c.value = part; g.writeCharacteristic(c) }
            }
            if (!started) throw ObdException(tr("Pošiljanje vmesniku ni uspelo."))
            withTimeoutOrNull(if (type == BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT) 2_000L else 300L) { writes.receive() }
        }
    }

    override suspend fun receive(timeoutMs: Long): ByteArray? {
        if (timeoutMs <= 0) return chunks.tryReceive().getOrNull()
        return withTimeoutOrNull(timeoutMs) { chunks.receiveCatching().getOrNull() }
    }

    override fun close() {
        runCatching { gatt?.disconnect() }
        runCatching { gatt?.close() }
        gatt = null
    }

    companion object {
        private val CCCD: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")

        /** Standard services that are never the data channel (GAP, GATT, device info, battery). */
        private val STANDARD = setOf("1800", "1801", "180a", "180f")

        /** Data channels of common adapters: service, notify, write. */
        private val KNOWN = listOf(
            Triple("0000fff0-0000-1000-8000-00805f9b34fb", "0000fff1-0000-1000-8000-00805f9b34fb", "0000fff2-0000-1000-8000-00805f9b34fb"),
            Triple("0000ffe0-0000-1000-8000-00805f9b34fb", "0000ffe1-0000-1000-8000-00805f9b34fb", "0000ffe1-0000-1000-8000-00805f9b34fb"),
            Triple("000018f0-0000-1000-8000-00805f9b34fb", "00002af0-0000-1000-8000-00805f9b34fb", "00002af1-0000-1000-8000-00805f9b34fb"),
            Triple("e7810a71-73ae-499d-8c15-faa9aef0c3f2", "bef8d6c9-9c21-4c9e-b632-bd58c1009f9f", "bef8d6c9-9c21-4c9e-b632-bd58c1009f9f"),
        )

        private fun BluetoothGattCharacteristic.canNotify() =
            properties and (BluetoothGattCharacteristic.PROPERTY_NOTIFY or BluetoothGattCharacteristic.PROPERTY_INDICATE) != 0

        private fun BluetoothGattCharacteristic.canWrite() =
            properties and (BluetoothGattCharacteristic.PROPERTY_WRITE or BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) != 0

        /** Finds the notify and write characteristics: the adapter's own UUIDs, known ones, then any service that has both. */
        fun pick(services: List<BluetoothGattService>, hint: ObdAdapter?): Pair<BluetoothGattCharacteristic, BluetoothGattCharacteristic>? {
            val wanted = buildList {
                if (hint?.bleService != null && hint.bleNotify != null && hint.bleWrite != null) add(Triple(hint.bleService!!, hint.bleNotify!!, hint.bleWrite!!))
                addAll(KNOWN)
            }
            for ((s, n, w) in wanted) {
                val service = services.firstOrNull { it.uuid.toString().equals(s, true) } ?: continue
                val notify = service.characteristics.firstOrNull { it.uuid.toString().equals(n, true) && it.canNotify() } ?: continue
                val write = service.characteristics.firstOrNull { it.uuid.toString().equals(w, true) && it.canWrite() } ?: continue
                return notify to write
            }
            for (service in services) {
                val short = service.uuid.toString().substring(4, 8).lowercase()
                if (service.uuid.toString().endsWith("-0000-1000-8000-00805f9b34fb") && short in STANDARD) continue
                val notify = service.characteristics.firstOrNull { it.canNotify() } ?: continue
                val write = service.characteristics.firstOrNull { it.canWrite() && it.uuid == notify.uuid }
                    ?: service.characteristics.firstOrNull { it.canWrite() } ?: continue
                return notify to write
            }
            return null
        }

        suspend fun open(context: Context, device: BluetoothDevice, hint: ObdAdapter?): ObdTransport {
            val transport = BleObdTransport(device, hint)
            val gatt = withContext(Dispatchers.Main) {
                device.connectGatt(context, false, transport.callback, BluetoothDevice.TRANSPORT_LE)
            } ?: throw ObdException(tr("Povezava Bluetooth LE ni uspela."))
            transport.gatt = gatt
            val connected = try {
                withTimeoutOrNull(15_000) { transport.ready.await(); true }
            } catch (e: ObdException) {
                transport.close()
                throw e
            }
            if (connected == null) {
                transport.close()
                throw ObdException(tr("Vmesnik se ni odzval. Je priključen v avto in vklopljen kontakt?"))
            }
            return transport
        }
    }
}
