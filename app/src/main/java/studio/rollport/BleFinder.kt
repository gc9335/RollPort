package studio.rollport

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.content.Context
import android.location.LocationManager
import android.os.Build
import android.os.ParcelUuid
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.util.Collections
import java.util.UUID

/** Short-lived, read-only GATT probe. No camera pairing or characteristic writes. */
@SuppressLint("MissingPermission")
internal class BleFinder(private val context: Context) {
    private val nikon = UUID.fromString("0000de00-3dd4-4255-8d62-6dc7b9bd5561")
    private val devices = Collections.synchronizedMap(linkedMapOf<String, BluetoothDevice>())

    val permissions: Array<String>
        get() = if (Build.VERSION.SDK_INT >= 31) arrayOf(
            Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT
        ) else arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)

    suspend fun scan(found: (List<String>) -> Unit) {
        devices.clear()
        val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter
            ?: throw IOException("手机不支持蓝牙")
        requireTransfer(adapter.isEnabled, "请先打开手机蓝牙")
        if (Build.VERSION.SDK_INT < 31) {
            requireTransfer(context.getSystemService(LocationManager::class.java).isLocationEnabled,
                "此版本 Android 需要打开定位才能扫描蓝牙")
        }
        val scanner = adapter.bluetoothLeScanner ?: throw IOException("蓝牙扫描暂不可用")
        val failure = CompletableDeferred<Int>()
        val listener = object : ScanCallback() {
            override fun onScanFailed(errorCode: Int) { failure.complete(errorCode) }
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                val record = result.scanRecord ?: return
                val name = record.deviceName ?: result.device.name.orEmpty()
                val matches = record.serviceUuids?.contains(ParcelUuid(nikon)) == true ||
                    record.getManufacturerSpecificData(0x0399) != null ||
                    name.startsWith("Nikon", true) || ZBody.recognize(name) != null
                if (!matches || devices.containsValue(result.device)) return
                val label = name.ifBlank { "Nikon" }.take(36) + " · " + (devices.size + 1)
                devices[label] = result.device
                found(devices.keys.toList())
            }
        }
        try {
            scanner.startScan(listener)
            val error = withTimeoutOrNull(9_000) { failure.await() }
            if (error != null) throw IOException("蓝牙扫描失败 ($error)，稍后再试")
        } finally {
            runCatching { scanner.stopScan(listener) }
        }
    }

    suspend fun check(name: String) {
        val device = devices[name] ?: throw IOException("请重新扫描相机")
        val confirmed = CompletableDeferred<Boolean>()
        val events = object : BluetoothGattCallback() {
            override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
                if (status != BluetoothGatt.GATT_SUCCESS || newState == BluetoothProfile.STATE_DISCONNECTED) {
                    confirmed.complete(false)
                } else if (newState == BluetoothProfile.STATE_CONNECTED) {
                    if (!runCatching { gatt.discoverServices() }.getOrDefault(false)) confirmed.complete(false)
                }
            }
            override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
                confirmed.complete(status == BluetoothGatt.GATT_SUCCESS && gatt.getService(nikon) != null)
            }
        }
        val connection = device.connectGatt(context, false, events, BluetoothDevice.TRANSPORT_LE)
            ?: throw IOException("无法连接机身，请在相机上开启蓝牙配对")
        try {
            requireTransfer(withTimeoutOrNull(10_000) { confirmed.await() } == true,
                "未能确认尼康蓝牙服务，请打开配对页面或直接使用 Wi-Fi")
        } finally {
            runCatching { connection.disconnect() }
            connection.close()
        }
    }
}
