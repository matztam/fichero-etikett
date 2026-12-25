package local.etikett

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import java.util.UUID
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

class PrinterException(message: String) : Exception(message)

/** Blocking BLE client. Call everything except [close] from one worker thread. */
@SuppressLint("MissingPermission") // MainActivity asks before the first call
@Suppress("DEPRECATION") // the pre-33 GATT calls work on every supported version
class Printer(private val context: Context) {
    private sealed interface Event
    private data class Finished(val step: String, val ok: Boolean) : Event
    private data object Disconnected : Event

    private val events = LinkedBlockingQueue<Event>()
    private val replies = LinkedBlockingQueue<ByteArray>()
    @Volatile private var gatt: BluetoothGatt? = null
    @Volatile private var connected = false
    private var mtu = 23

    private val callback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, state: Int) {
            if (g !== gatt && gatt != null) return
            if (state == BluetoothProfile.STATE_CONNECTED) {
                connected = true
                events += Finished("connect", status == BluetoothGatt.GATT_SUCCESS)
            } else if (state == BluetoothProfile.STATE_DISCONNECTED) {
                connected = false
                events += Disconnected
            }
        }
        override fun onMtuChanged(g: BluetoothGatt, value: Int, status: Int) {
            if (status == BluetoothGatt.GATT_SUCCESS) mtu = value
            events += Finished("mtu", true) // a refused MTU only means smaller chunks
        }
        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            events += Finished("services", status == BluetoothGatt.GATT_SUCCESS)
        }
        override fun onDescriptorWrite(g: BluetoothGatt, d: BluetoothGattDescriptor, status: Int) {
            events += Finished("notify", status == BluetoothGatt.GATT_SUCCESS)
        }
        override fun onCharacteristicWrite(g: BluetoothGatt, c: BluetoothGattCharacteristic, status: Int) {
            events += Finished("write", status == BluetoothGatt.GATT_SUCCESS)
        }
        @Deprecated("Deprecated in Java")
        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic) {
            replies += c.value.copyOf()
        }
    }

    fun print(raster: ByteArray, copies: Int, progress: (String) -> Unit) {
        try {
            if (!connected) {
                progress("Drucker wird gesucht …")
                val device = find()
                progress("Verbinden …")
                connect(device)
            }
            checkStatus()
            command(Protocol.DENSITY_MEDIUM)
            Thread.sleep(100)
            for (copy in 1..copies) {
                progress(if (copies > 1) "Druckt $copy von $copies …" else "Druckt …")
                command(Protocol.PAPER_GAP)
                write(Protocol.WAKE); Thread.sleep(50)
                write(Protocol.ENABLE); Thread.sleep(50)
                write(raster); Thread.sleep(500)
                write(Protocol.NEXT_LABEL); Thread.sleep(300)
                replies.clear()
                write(Protocol.STOP)
                awaitDone()
            }
        } catch (e: Exception) {
            close() // start the next attempt from a clean connection
            throw e
        }
    }

    fun close() {
        connected = false
        gatt?.let { it.disconnect(); it.close() }
        gatt = null
        events += Disconnected // wakes a waiting worker
    }

    private fun find(): BluetoothDevice {
        val scanner = context.getSystemService(BluetoothManager::class.java).adapter?.bluetoothLeScanner
            ?: throw PrinterException("Bluetooth ist ausgeschaltet.")
        val found = LinkedBlockingQueue<Any>()
        val scan = object : ScanCallback() {
            override fun onScanResult(type: Int, result: ScanResult) {
                val name = result.scanRecord?.deviceName ?: result.device.name ?: return
                if (name.startsWith("FICHERO", true) || name.startsWith("D11s", true)) found += result.device
            }
            override fun onScanFailed(code: Int) { found += code }
        }
        val settings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()
        scanner.startScan(null, settings, scan)
        val result = try {
            found.poll(12, TimeUnit.SECONDS)
        } finally {
            runCatching { scanner.stopScan(scan) } // throws if Bluetooth was turned off meanwhile
        }
        return when (result) {
            is BluetoothDevice -> result
            null -> throw PrinterException("Drucker nicht gefunden. Ist er eingeschaltet und die Fichero-App geschlossen?")
            else -> throw PrinterException("Bluetooth-Suche fehlgeschlagen (Fehler $result).")
        }
    }

    private fun connect(device: BluetoothDevice) {
        gatt?.close()
        gatt = null
        mtu = 23
        events.clear()
        val g = device.connectGatt(context, false, callback, BluetoothDevice.TRANSPORT_LE)
            ?: throw PrinterException("Verbindung fehlgeschlagen.")
        gatt = g
        await("connect", 15)
        if (g.requestMtu(247)) await("mtu", 5)
        begin(g.discoverServices()); await("services", 10)
        val notify = characteristic(NOTIFY)
        begin(g.setCharacteristicNotification(notify, true))
        val cccd = notify.getDescriptor(CCCD) ?: throw PrinterException("Dieser Drucker wird nicht unterstützt.")
        cccd.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
        begin(g.writeDescriptor(cccd)); await("notify", 5)
    }

    private fun characteristic(id: UUID) = gatt?.getService(SERVICE)?.getCharacteristic(id)
        ?: throw PrinterException("Dieser Drucker wird nicht unterstützt.")

    private fun write(data: ByteArray) {
        val c = characteristic(WRITE)
        c.writeType = BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
        val chunk = minOf(200, mtu - 3)
        for (start in data.indices step chunk) {
            c.value = data.copyOfRange(start, minOf(start + chunk, data.size))
            begin(gatt?.writeCharacteristic(c) == true)
            await("write", 5)
            if (data.size > chunk) Thread.sleep(20) // the printer has no flow control
        }
    }

    /** Sends a setting and gives the printer time to acknowledge; the "OK" is not essential. */
    private fun command(data: ByteArray) {
        replies.clear()
        write(data)
        replies.poll(1, TimeUnit.SECONDS)
        Thread.sleep(50)
    }

    private fun checkStatus() {
        replies.clear()
        write(Protocol.STATUS)
        val reply = replies.poll(3, TimeUnit.SECONDS)?.takeIf { it.isNotEmpty() }
            ?: throw PrinterException("Der Drucker antwortet nicht. Bitte aus- und wieder einschalten.")
        (Protocol.errorReply(reply) ?: Protocol.problem(reply.last().toInt()))
            ?.let { throw PrinterException(it) }
    }

    private fun awaitDone() {
        val end = System.nanoTime() + TimeUnit.SECONDS.toNanos(30)
        while (System.nanoTime() < end) {
            if (!connected) throw PrinterException("Verbindung zum Drucker verloren.")
            val reply = replies.poll(500, TimeUnit.MILLISECONDS) ?: continue
            if (Protocol.isDone(reply)) return
            Protocol.errorReply(reply)?.let { throw PrinterException(it) }
        }
        throw PrinterException("Der Drucker hat den Druck nicht bestätigt.")
    }

    private fun begin(started: Boolean) {
        if (!started) throw PrinterException("Verbindung zum Drucker verloren.")
    }

    private fun await(step: String, seconds: Long) {
        val end = System.nanoTime() + TimeUnit.SECONDS.toNanos(seconds)
        while (true) {
            when (val e = events.poll(end - System.nanoTime(), TimeUnit.NANOSECONDS)) {
                null -> throw PrinterException("Der Drucker antwortet nicht.")
                is Disconnected -> throw PrinterException("Verbindung zum Drucker verloren.")
                is Finished -> if (e.step == step) {
                    if (!e.ok) throw PrinterException("Verbindung fehlgeschlagen.")
                    return
                }
            }
        }
    }

    private companion object {
        val SERVICE: UUID = UUID.fromString("000018f0-0000-1000-8000-00805f9b34fb")
        val WRITE: UUID = UUID.fromString("00002af1-0000-1000-8000-00805f9b34fb")
        val NOTIFY: UUID = UUID.fromString("00002af0-0000-1000-8000-00805f9b34fb")
        val CCCD: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
    }
}
