package com.ab0x.bearing.device

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.net.wifi.aware.*
import android.net.wifi.rtt.*
import android.os.Build
import android.os.Handler

/** Wi-Fi with no router: phones find each other directly, pass messages, and time how long a radio wave takes to cross and come back. */
@SuppressLint("MissingPermission")
class Aware(private val c: Context, private val h: Handler, private val hello: () -> ByteArray, private val mine: (ByteArray) -> Boolean, private val onData: (ByteArray) -> Unit, private val onRange: (Double, Double, Int) -> Unit) {
    private val m = c.getSystemService(WifiAwareManager::class.java); private val rtt = c.getSystemService(WifiRttManager::class.java)
    private var s: WifiAwareSession? = null; private var sub: SubscribeDiscoverySession? = null; private var peer: PeerHandle? = null; private var on = false; private var busy = false; private var misses = 0; private var ids = 0
    val able = c.packageManager.hasSystemFeature(PackageManager.FEATURE_WIFI_AWARE); private val times = c.packageManager.hasSystemFeature(PackageManager.FEATURE_WIFI_RTT)
    var note = "Off"; private set
    val linked get() = peer != null

    fun nudge() { if (!on) return
        if (!able || m == null) { note = "This phone cannot link by Wi-Fi alone"; return }
        if (!c.has(Manifest.permission.ACCESS_FINE_LOCATION) || (Build.VERSION.SDK_INT >= 33 && !c.has(Manifest.permission.NEARBY_WIFI_DEVICES))) { note = "Needs permission"; return }
        if (!m.isAvailable) { drop(); note = "Turn Wi-Fi on, and the hotspot off"; return }
        if (s != null || busy) return; busy = true; note = "Starting"
        runCatching { m.attach(object : AttachCallback() {
            override fun onAttachFailed() { busy = false; note = "Android would not start it" }
            override fun onAttached(x: WifiAwareSession) { busy = false; if (!on) { x.close(); return }; s = x; note = "Looking"
                val hear = object : DiscoverySessionCallback() {
                    override fun onSubscribeStarted(q: SubscribeDiscoverySession) { sub = q }
                    override fun onServiceDiscovered(p: PeerHandle, info: ByteArray?, f: MutableList<ByteArray>?) { if (info != null && mine(info)) { peer = p; misses = 0; note = "Linked" } }
                    override fun onMessageReceived(p: PeerHandle, b: ByteArray) { onData(b) }
                    override fun onSessionTerminated() { drop() }
                }
                runCatching {
                    x.publish(PublishConfig.Builder().setServiceName(NAME).setServiceSpecificInfo(hello()).setRangingEnabled(times).build(), hear, h)
                    x.subscribe(SubscribeConfig.Builder().setServiceName(NAME).build(), hear, h)
                }.onFailure { note = "Refused by Android" } }
        }, h) }.onFailure { busy = false; note = "Refused by Android" }
    }
    fun start() { on = true; nudge() }
    private fun drop() { runCatching { s?.close() }; s = null; sub = null; peer = null }
    fun stop() { on = false; busy = false; drop(); note = "Off" }

    fun send(b: ByteArray) { val p = peer ?: return; if (b.size <= 255) runCatching { sub?.sendMessage(p, ids++, b) } }
    fun range() {
        val p = peer ?: return; if (!times || rtt == null || !rtt.isAvailable) { note = "Linked, but this phone cannot time it"; return }
        rtt.startRanging(RangingRequest.Builder().addWifiAwarePeer(p).build(), { h.post(it) }, object : RangingResultCallback() {
            override fun onRangingFailure(code: Int) = miss()
            override fun onRangingResults(l: MutableList<RangingResult>) { val r = l.firstOrNull { it.status == RangingResult.STATUS_SUCCESS }; if (r == null) miss() else { misses = 0; note = "Timing"; onRange(r.distanceMm / 1000.0, r.distanceStdDevMm / 1000.0, r.rssi) } }
        })
    }
    private fun miss() { note = "Linked, no timing yet"; if (++misses > 25) { misses = 0; drop() } }
    private companion object { const val NAME = "bearing-find" }
}
