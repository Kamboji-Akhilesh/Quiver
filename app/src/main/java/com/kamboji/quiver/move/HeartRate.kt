package com.kamboji.quiver.move

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.ParcelUuid
import java.util.UUID

/**
 * A heart-rate strap or watch over Bluetooth, through the standard Heart Rate
 * service every chest strap (Polar, Garmin HRM, Wahoo…) and many watches in
 * "broadcast heart rate" mode speak. Nothing leaves the phone.
 */
class HeartRate(private val context: Context, private val address: String, private val onBpm: (Int) -> Unit) {

    private var gatt: BluetoothGatt? = null

    private val callback = object : BluetoothGattCallback() {
        @SuppressLint("MissingPermission")
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            if (newState == BluetoothProfile.STATE_CONNECTED) g.discoverServices()
        }

        @SuppressLint("MissingPermission")
        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            val c = g.getService(SERVICE)?.getCharacteristic(MEASUREMENT) ?: return
            g.setCharacteristicNotification(c, true)
            val d = c.getDescriptor(CCCD) ?: return
            if (Build.VERSION.SDK_INT >= 33) g.writeDescriptor(d, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)
            else @Suppress("DEPRECATION") { d.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE; g.writeDescriptor(d) }
        }

        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray) {
            parse(value)?.let(onBpm)
        }

        @Deprecated("Before Android 13")
        @Suppress("DEPRECATION")
        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic) {
            if (Build.VERSION.SDK_INT < 33) parse(c.value ?: return)?.let(onBpm)
        }
    }

    /** Connects, and keeps reconnecting by itself if the sensor drops out. */
    @SuppressLint("MissingPermission")
    fun connect() {
        if (!allowed(context)) return
        val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter ?: return
        if (!adapter.isEnabled) return
        gatt = runCatching { adapter.getRemoteDevice(address).connectGatt(context, true, callback, BluetoothDevice.TRANSPORT_LE) }.getOrNull()
    }

    @SuppressLint("MissingPermission")
    fun close() {
        runCatching { gatt?.disconnect(); gatt?.close() }
        gatt = null
    }

    companion object {
        val SERVICE: UUID = UUID.fromString("0000180d-0000-1000-8000-00805f9b34fb")
        private val MEASUREMENT = UUID.fromString("00002a37-0000-1000-8000-00805f9b34fb")
        private val CCCD = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")

        /** Beats per minute from a Heart Rate Measurement: flag bit 0 picks 8- or 16-bit. */
        fun parse(v: ByteArray): Int? {
            if (v.size < 2) return null
            val bpm = if (v[0].toInt() and 1 == 0) v[1].toInt() and 0xFF
            else if (v.size >= 3) (v[1].toInt() and 0xFF) or ((v[2].toInt() and 0xFF) shl 8) else return null
            return bpm.takeIf { it in 25..250 }
        }

        /** What scanning and connecting need on this Android version. */
        val permissions: Array<String> =
            if (Build.VERSION.SDK_INT >= 31) arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
            else arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)

        fun allowed(context: Context): Boolean = permissions.all { context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

        /** Looks for heart-rate sensors nearby, reporting each (name, address) once; returns a stop function. */
        @SuppressLint("MissingPermission")
        fun scan(context: Context, onFound: (String, String) -> Unit): () -> Unit {
            val scanner = context.getSystemService(BluetoothManager::class.java)?.adapter?.takeIf { it.isEnabled }?.bluetoothLeScanner
                ?: return {}
            val seen = mutableSetOf<String>()
            val cb = object : ScanCallback() {
                override fun onScanResult(type: Int, r: ScanResult) {
                    if (seen.add(r.device.address)) onFound(r.scanRecord?.deviceName ?: r.device.name ?: r.device.address, r.device.address)
                }
            }
            val filter = ScanFilter.Builder().setServiceUuid(ParcelUuid(SERVICE)).build()
            runCatching { scanner.startScan(listOf(filter), ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(), cb) }
            return { runCatching { scanner.stopScan(cb) } }
        }

        fun bluetoothOn(context: Context): Boolean = context.getSystemService(BluetoothManager::class.java)?.adapter?.isEnabled == true
    }
}
