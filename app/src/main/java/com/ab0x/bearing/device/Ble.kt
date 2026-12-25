package com.ab0x.bearing.device

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.le.*
import android.content.Context
import android.os.Handler
import android.os.SystemClock

/**
 * Bluetooth without pairing: each phone shouts tiny locked announcements and listens for the other's.
 * Phones with the long-range radio mode send a second, slower and tougher announcement that reaches several times further.
 */
@SuppressLint("MissingPermission")
class Ble(private val c: Context, private val h: Handler, private val relay: () -> Boolean, private val onSmall: (ByteArray, Int?) -> Boolean, private val onFull: (ByteArray, Int?) -> Boolean) {
    private var a: BluetoothAdapter? = null; private var near: AdvertisingSet? = null; private var far: AdvertisingSet? = null
    private var nearCb: AdvertisingSetCallback? = null; private var farCb: AdvertisingSetCallback? = null; private var scanCb: ScanCallback? = null
    var note = "Off"; private set
    var longRange = false; private set
    private var room = 0; private var on = false
    private val passing = ArrayDeque<ByteArray>(); private val seen = LinkedHashMap<Int, Long>(); private var lastPass = 0L

    fun start() {
        if (on) return; val ad = (c.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter
        if (ad == null) { note = "This phone has no Bluetooth"; return }; if (!ad.isEnabled) { note = "Bluetooth is switched off"; return }; if (Access.radio.any { !c.has(it) }) { note = "Needs the nearby devices permission"; return }
        val s = ad.bluetoothLeScanner; val v = ad.bluetoothLeAdvertiser; if (s == null) { note = "Bluetooth is not ready"; return }
        a = ad; on = true; val ext = ad.isLeExtendedAdvertisingSupported; longRange = ext && ad.isLeCodedPhySupported
        note = if (longRange) "Listening, long range on" else "Listening"
        scanCb = object : ScanCallback() {
            override fun onScanResult(t: Int, r: ScanResult) { h.post { runCatching { heard(r) } } }
            override fun onScanFailed(e: Int) { h.post { note = if (e == 6) "Android paused scanning for 30 seconds" else "Scan refused (code $e)"; on = false } }
        }
        val set = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).setMatchMode(ScanSettings.MATCH_MODE_AGGRESSIVE)
        if (ext) set.setLegacy(false).setPhy(ScanSettings.PHY_LE_ALL_SUPPORTED)
        s.startScan(listOf(ScanFilter.Builder().setManufacturerData(MAKER, byteArrayOf(0), byteArrayOf(0)).build()), set.build(), scanCb)
        if (v == null) { note = "This phone can hear but not be heard"; return }
        nearCb = object : AdvertisingSetCallback() { override fun onAdvertisingSetStarted(x: AdvertisingSet?, tx: Int, st: Int) { h.post { near = x; if (st != ADVERTISE_SUCCESS) note = "Announcing refused (code $st)" } } }
        v.startAdvertisingSet(AdvertisingSetParameters.Builder().setLegacyMode(true).setConnectable(false).setScannable(false).setInterval(160).setTxPowerLevel(AdvertisingSetParameters.TX_POWER_HIGH).build(), data(ByteArray(27)), null, null, null, nearCb)
        if (ext) { room = ad.leMaximumAdvertisingDataLength.coerceAtMost(245) - 4
            farCb = object : AdvertisingSetCallback() { override fun onAdvertisingSetStarted(x: AdvertisingSet?, tx: Int, st: Int) { h.post { far = x; if (st != ADVERTISE_SUCCESS) longRange = false } } }
            val phy = if (longRange) BluetoothDevice.PHY_LE_CODED else BluetoothDevice.PHY_LE_1M
            runCatching { v.startAdvertisingSet(AdvertisingSetParameters.Builder().setLegacyMode(false).setConnectable(false).setScannable(false).setInterval(480).setPrimaryPhy(phy).setSecondaryPhy(phy).setTxPowerLevel(AdvertisingSetParameters.TX_POWER_HIGH).build(), data(ByteArray(1)), null, null, null, farCb) } }
    }
    fun stop() { on = false; val s = a; runCatching { scanCb?.let { s?.bluetoothLeScanner?.stopScan(it) } }; runCatching { nearCb?.let { s?.bluetoothLeAdvertiser?.stopAdvertisingSet(it) } }; runCatching { farCb?.let { s?.bluetoothLeAdvertiser?.stopAdvertisingSet(it) } }; near = null; far = null; passing.clear(); note = "Off" }
    /** Call now and then: starts again after Bluetooth was switched off and on. */
    fun nudge() { if (on && a?.isEnabled != true) stop(); if (!on) start() }

    private fun data(b: ByteArray) = AdvertiseData.Builder().setIncludeDeviceName(false).setIncludeTxPowerLevel(false).addManufacturerData(MAKER, b).build()
    fun shout(small: ByteArray) { runCatching { near?.setAdvertisingData(data(small)) } }
    /** The long announcement has room to spare, so it also carries other pairs' locked messages one step further. */
    fun shoutFar(full: ByteArray) {
        val f = far ?: return; if (full.size + 1 > room) return; var b = byteArrayOf(full.size.toByte()) + full
        while (b.size + SEALED <= room && passing.isNotEmpty()) b += passing.removeFirst()
        runCatching { f.setAdvertisingData(data(b)) }
    }
    val roomy get() = far != null

    private fun heard(r: ScanResult) {
        val b = r.scanRecord?.getManufacturerSpecificData(MAKER) ?: return
        if (b.size == SEALED) { if (!onSmall(b, r.rssi) && r.rssi < -62) pass(b); return }
        if (b.isEmpty()) return; val n = b[0].toInt() and 255; if (n < 20 || b.size < n + 1) return
        onFull(b.copyOfRange(1, n + 1), r.rssi)
        var i = n + 1; while (i + SEALED <= b.size) { val x = b.copyOfRange(i, i + SEALED); if (!onSmall(x, null)) pass(x); i += SEALED }
    }
    /** Helps a stranger's message along. It cannot be read here; each one is repeated once at most. */
    private fun pass(b: ByteArray) {
        if (!relay() || far == null) return; val now = SystemClock.elapsedRealtime(); val k = b.contentHashCode(); if (seen.containsKey(k)) return
        seen[k] = now; while (seen.size > 400) seen.remove(seen.keys.first()); if (now - lastPass < 250) return; lastPass = now; passing.addLast(b); while (passing.size > 3) passing.removeFirst()
    }
    companion object { const val MAKER = 0xFFFF; const val SEALED = 27 }
}
